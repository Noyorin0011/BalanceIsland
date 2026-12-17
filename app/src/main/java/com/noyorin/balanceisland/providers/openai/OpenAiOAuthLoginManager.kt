package com.noyorin.balanceisland.providers.openai

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.AccountSettingsStore
import com.noyorin.balanceisland.data.BalanceRepository
import com.noyorin.balanceisland.data.CredentialVault
import com.noyorin.balanceisland.data.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class OAuthLoginErrorKind {
    NETWORK,
    PORT_UNAVAILABLE,
    TIMED_OUT,
    CANCELLED,
    OAUTH_REJECTED,
    TOKEN_EXCHANGE_FAILED
}

sealed interface OAuthLoginState {
    data object Idle : OAuthLoginState
    data class BrowserPending(val authorizeUrl: String) : OAuthLoginState
    data class DeviceCodePending(
        val verificationUrl: String,
        val userCode: String
    ) : OAuthLoginState

    data object Exchanging : OAuthLoginState
    data class Succeeded(
        val credentialId: String,
        val accountLabel: String
    ) : OAuthLoginState

    data class Failed(
        val kind: OAuthLoginErrorKind,
        val detail: String? = null
    ) : OAuthLoginState
}

data class CallbackPageStrings(
    val successTitle: String,
    val successBody: String,
    val returnButtonLabel: String,
    val errorTitle: String
)

class OpenAiOAuthLoginManager(
    private val oauthClient: OpenAiOAuthClient,
    private val credentialVault: CredentialVault,
    private val accountSettingsStore: AccountSettingsStore,
    private val balanceRepository: BalanceRepository,
    private val clock: AppClock = SystemAppClock
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<OAuthLoginState>(OAuthLoginState.Idle)
    val state: StateFlow<OAuthLoginState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private var activeServer: OpenAiLoopbackCallbackServer? = null

    fun startBrowserLogin(
        label: String,
        refreshIntervalMinutes: Int,
        pageStrings: CallbackPageStrings
    ) {
        cancelActiveOnly()
        activeJob = scope.launch {
            val server = try {
                OpenAiLoopbackCallbackServer()
            } catch (ex: Exception) {
                _state.value = OAuthLoginState.Failed(OAuthLoginErrorKind.PORT_UNAVAILABLE, ex.message)
                return@launch
            }
            activeServer = server
            try {
                val pkce = oauthClient.generatePkce()
                val oauthState = oauthClient.generateState()
                val authorizeUrl = oauthClient.buildAuthorizeUrl(
                    redirectUri = server.redirectUri,
                    pkce = pkce,
                    state = oauthState
                )
                _state.value = OAuthLoginState.BrowserPending(authorizeUrl)

                when (
                    val result = server.awaitCallback(
                        expectedState = oauthState,
                        successTitle = pageStrings.successTitle,
                        successBody = pageStrings.successBody,
                        returnButtonLabel = pageStrings.returnButtonLabel,
                        errorTitle = pageStrings.errorTitle
                    )
                ) {
                    is LoopbackCallbackResult.Success -> {
                        _state.value = OAuthLoginState.Exchanging
                        val bundle = oauthClient.exchangeAuthorizationCode(
                            code = result.code,
                            redirectUri = server.redirectUri,
                            codeVerifier = pkce.verifier
                        )
                        completeSaveAndRefresh(bundle, label, refreshIntervalMinutes)
                    }
                    is LoopbackCallbackResult.OAuthError -> {
                        _state.value = OAuthLoginState.Failed(
                            OAuthLoginErrorKind.OAUTH_REJECTED,
                            result.description ?: result.error
                        )
                    }
                    LoopbackCallbackResult.Cancelled -> {
                        _state.value = OAuthLoginState.Idle
                    }
                    LoopbackCallbackResult.TimedOut -> {
                        _state.value = OAuthLoginState.Failed(OAuthLoginErrorKind.TIMED_OUT)
                    }
                }
            } catch (ex: Exception) {
                if (isActive) {
                    _state.value = OAuthLoginState.Failed(
                        kind = if (ex is OAuthException) OAuthLoginErrorKind.TOKEN_EXCHANGE_FAILED
                        else OAuthLoginErrorKind.NETWORK,
                        detail = ex.message
                    )
                }
            } finally {
                server.close()
                if (activeServer === server) activeServer = null
            }
        }
    }

    fun startDeviceCodeLogin(
        label: String,
        refreshIntervalMinutes: Int
    ) {
        cancelActiveOnly()
        activeJob = scope.launch {
            try {
                val challenge = oauthClient.requestDeviceCode()
                _state.value = OAuthLoginState.DeviceCodePending(
                    verificationUrl = challenge.verificationUrl,
                    userCode = challenge.userCode
                )
                val deadline = clock.nowEpochMillis() + DEVICE_TIMEOUT_MS
                while (isActive && clock.nowEpochMillis() < deadline) {
                    delay(challenge.intervalSeconds * 1_000L)
                    if (!isActive) return@launch
                    when (
                        val poll = oauthClient.pollDeviceCodeOnce(
                            deviceAuthId = challenge.deviceAuthId,
                            userCode = challenge.userCode
                        )
                    ) {
                        is DeviceCodePollResult.Authorized -> {
                            _state.value = OAuthLoginState.Exchanging
                            val bundle = oauthClient.completeDeviceCodeExchange(
                                authorizationCode = poll.authorizationCode,
                                codeVerifier = poll.codeVerifier
                            )
                            completeSaveAndRefresh(bundle, label, refreshIntervalMinutes)
                            return@launch
                        }
                        DeviceCodePollResult.Pending -> Unit
                        is DeviceCodePollResult.Failed -> {
                            _state.value = OAuthLoginState.Failed(
                                OAuthLoginErrorKind.TOKEN_EXCHANGE_FAILED,
                                poll.message
                            )
                            return@launch
                        }
                    }
                }
                if (isActive) {
                    _state.value = OAuthLoginState.Failed(OAuthLoginErrorKind.TIMED_OUT)
                }
            } catch (ex: Exception) {
                if (isActive) {
                    _state.value = OAuthLoginState.Failed(
                        kind = if (ex is OAuthException) OAuthLoginErrorKind.TOKEN_EXCHANGE_FAILED
                        else OAuthLoginErrorKind.NETWORK,
                        detail = ex.message
                    )
                }
            }
        }
    }

    fun cancel() {
        cancelActiveOnly()
        _state.value = OAuthLoginState.Idle
    }

    fun resetState() {
        if (_state.value is OAuthLoginState.Succeeded || _state.value is OAuthLoginState.Failed) {
            _state.value = OAuthLoginState.Idle
        }
    }

    private fun cancelActiveOnly() {
        activeServer?.close()
        activeServer = null
        activeJob?.cancel()
        activeJob = null
    }

    private suspend fun completeSaveAndRefresh(
        bundle: OAuthTokenBundle,
        label: String,
        refreshIntervalMinutes: Int
    ) {
        val subjectKey = bundle.accountId
            ?: OAuthTokenBundle.maskEmail(bundle.email)
        val effectiveLabel = label.trim().ifBlank {
            bundle.resolvedDisplayName()?.take(24)
                ?: OAuthTokenBundle.maskEmail(bundle.resolvedEmail())?.take(12).orEmpty()
        }
        val saved = credentialVault.addOrUpdateOAuthCredential(
            provider = Provider.CHATGPT_CODEX,
            subjectKey = subjectKey,
            label = effectiveLabel,
            secretJson = bundle.toJson(),
            keySuffix = bundle.safeSuffix()
        )
        val previousSettings = accountSettingsStore.get(saved.id)
        accountSettingsStore.save(
            previousSettings.copy(refreshIntervalMinutes = refreshIntervalMinutes)
        )
        balanceRepository.resetSchedule(saved.id)
        balanceRepository.refreshAll(force = true, targetCredentialId = saved.id)
        _state.value = OAuthLoginState.Succeeded(
            credentialId = saved.id,
            accountLabel = saved.label.ifBlank { saved.keySuffix }
        )
    }

    companion object {
        private const val DEVICE_TIMEOUT_MS = 15L * 60_000L
    }
}
