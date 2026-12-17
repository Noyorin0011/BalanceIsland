package com.noyorin.balanceisland.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noyorin.balanceisland.BalanceIslandApplication
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.ApiKeySanitizer
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.display.AppAppearanceConfig
import com.noyorin.balanceisland.display.AppDesignStyle
import com.noyorin.balanceisland.display.AppThemeColorPreset
import com.noyorin.balanceisland.display.AppThemeMode
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.ProviderDisplayMode
import com.noyorin.balanceisland.display.ScreenOffRefreshMode
import com.noyorin.balanceisland.display.StatusBarPositionPreset
import com.noyorin.balanceisland.display.StatusBarTextColor
import com.noyorin.balanceisland.display.StatusBarVisualStyle
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.localization.AppLanguage
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.providers.custom.CustomJsonConfig
import com.noyorin.balanceisland.providers.custom.CustomJsonParseResult
import com.noyorin.balanceisland.providers.custom.CustomJsonValidationError
import com.noyorin.balanceisland.providers.openai.CallbackPageStrings
import com.noyorin.balanceisland.providers.openai.OAuthLoginState
import com.noyorin.balanceisland.service.ServiceRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class MainUiState(
    val credentials: List<CredentialSummary> = emptyList(),
    val snapshots: List<BalanceSnapshot> = emptyList(),
    val accountSettings: Map<String, AccountBalanceSettings> = emptyMap(),
    val displayConfig: OverlayDisplayConfig = OverlayDisplayConfig(),
    val appearanceConfig: AppAppearanceConfig = AppAppearanceConfig(),
    val runtimeState: ServiceRuntimeState = ServiceRuntimeState(),
    val oauthLoginState: OAuthLoginState = OAuthLoginState.Idle,
    val currentLanguage: AppLanguage = AppLanguage.SYSTEM,
    val refreshing: Boolean = false,
    val message: String? = null,
    val keyCheckError: String? = null,
    val credentialSaveEvent: Int = 0
)

private data class TransientUiState(
    val refreshing: Boolean = false,
    val message: String? = null,
    val keyCheckError: String? = null,
    val credentialSaveEvent: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as BalanceIslandApplication).container
    private val keyStore = container.keyStore
    private val repository = container.balanceRepository
    private val accountSettingsStore = container.accountSettingsStore
    private val displayPreferences = container.displayPreferences
    private val backgroundPreferences = container.backgroundPreferences
    private val runtimePreferences = container.runtimePreferences
    private val oauthManager = container.openAiOAuthLoginManager

    private val transient = MutableStateFlow(TransientUiState())
    private var savedForegroundUiState: Map<String, List<Any?>>? = null

    fun saveForegroundUiState(state: Map<String, List<Any?>>) {
        savedForegroundUiState = state.takeIf { it.isNotEmpty() }
    }

    fun savedForegroundUiState(): Map<String, List<Any?>>? = savedForegroundUiState

    val uiState: StateFlow<MainUiState> = combine(
        combine(
            keyStore.credentialsFlow,
            repository.snapshotsFlow,
            accountSettingsStore.settingsRevision,
            displayPreferences.configFlow,
            backgroundPreferences.configFlow
        ) { credentials, snapshots, _, displayConfig, appearanceConfig ->
            Quintuple(
                credentials,
                snapshots,
                credentials.associate { it.id to accountSettingsStore.get(it.id) },
                displayConfig,
                appearanceConfig
            )
        },
        combine(
            runtimePreferences.runtimeFlow,
            oauthManager.state,
            AppLanguagePreferences.languageFlow,
            transient
        ) { runtimeState, oauthState, language, ui ->
            Quadruple(runtimeState, oauthState, language, ui)
        }
    ) { left, right ->
        MainUiState(
            credentials = left.first,
            snapshots = left.second,
            accountSettings = left.third,
            displayConfig = left.fourth,
            appearanceConfig = left.fifth,
            runtimeState = right.first,
            oauthLoginState = right.second,
            currentLanguage = right.third,
            refreshing = right.fourth.refreshing,
            message = right.fourth.message,
            keyCheckError = right.fourth.keyCheckError,
            credentialSaveEvent = right.fourth.credentialSaveEvent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = run {
            val initialCredentials = keyStore.credentialsFlow.value
            MainUiState(
                credentials = initialCredentials,
                snapshots = repository.cached(),
                accountSettings = initialCredentials.associate { it.id to accountSettingsStore.get(it.id) },
                displayConfig = displayPreferences.currentConfig(),
                appearanceConfig = backgroundPreferences.currentConfig(),
                runtimeState = runtimePreferences.runtimeFlow.value,
                oauthLoginState = oauthManager.state.value,
                currentLanguage = AppLanguagePreferences.current(application)
            )
        }
    )

    fun recommendedRefreshIntervalMinutes(provider: Provider): Int =
        container.providerRegistry.recommendedRefreshIntervalMinutes(provider)

    fun addCredential(
        provider: Provider,
        label: String,
        apiKey: String,
        refreshIntervalMinutes: Int
    ) {
        val cleanedKey = ApiKeySanitizer.clean(apiKey)
        if (cleanedKey.isBlank()) {
            transient.value = transient.value.copy(message = text(R.string.message_key_empty))
            return
        }
        val saveResult = runCatching { keyStore.addCredential(provider, label, cleanedKey) }
        if (saveResult.isFailure) {
            transient.value = transient.value.copy(
                message = saveResult.exceptionOrNull()?.message ?: text(R.string.message_save_failed)
            )
            return
        }
        val savedCredential = saveResult.getOrThrow()
        val previousSettings = accountSettingsStore.get(savedCredential.id)
        accountSettingsStore.save(
            previousSettings.copy(refreshIntervalMinutes = refreshIntervalMinutes)
        )
        repository.resetSchedule(savedCredential.id)
        transient.value = transient.value.copy(
            refreshing = true,
            message = null,
            keyCheckError = null
        )
        viewModelScope.launch {
            val result = repository.refreshAll(
                force = true,
                targetCredentialId = savedCredential.id
            )
            val tested = result.firstOrNull { it.credentialId == savedCredential.id }
            if (tested?.status == SnapshotStatus.ERROR) {
                val errorDetail = DisplayTextFormatter.secondary(getApplication(), tested)
                transient.value = transient.value.copy(
                    refreshing = false,
                    message = null,
                    keyCheckError = text(R.string.api_key_test_failed, errorDetail)
                )
            } else {
                transient.value = transient.value.copy(
                    refreshing = false,
                    message = text(R.string.message_account_saved),
                    keyCheckError = null,
                    credentialSaveEvent = transient.value.credentialSaveEvent + 1
                )
            }
        }
    }

    fun startOpenAiBrowserLogin(label: String, refreshIntervalMinutes: Int) {
        oauthManager.startBrowserLogin(
            label = label,
            refreshIntervalMinutes = refreshIntervalMinutes,
            pageStrings = CallbackPageStrings(
                successTitle = text(R.string.oauth_callback_success_title),
                successBody = text(R.string.oauth_callback_success_body),
                returnButtonLabel = text(R.string.oauth_callback_return_button),
                errorTitle = text(R.string.oauth_callback_error_title)
            )
        )
    }

    fun startOpenAiDeviceCodeLogin(label: String, refreshIntervalMinutes: Int) {
        oauthManager.startDeviceCodeLogin(
            label = label,
            refreshIntervalMinutes = refreshIntervalMinutes
        )
    }

    fun cancelOpenAiOAuth() {
        oauthManager.cancel()
    }

    fun resetOpenAiOAuthState() {
        oauthManager.resetState()
    }

    fun addCustomJsonSource(
        label: String,
        rawUrl: String,
        authHeaderOrToken: String,
        refreshIntervalMinutes: Int
    ) {
        val parsed = when (val result = CustomJsonConfig.parseAndValidate(rawUrl, authHeaderOrToken)) {
            is CustomJsonParseResult.Invalid -> {
                val msg = when (result.error) {
                    CustomJsonValidationError.EMPTY_URL -> text(R.string.custom_json_error_empty_url)
                    CustomJsonValidationError.INVALID_URL -> text(R.string.custom_json_error_invalid_url)
                    CustomJsonValidationError.PUBLIC_HTTP_NOT_ALLOWED ->
                        text(R.string.custom_json_error_public_http)
                }
                transient.value = transient.value.copy(message = msg)
                return
            }
            is CustomJsonParseResult.Valid -> result
        }

        val saveResult = runCatching {
            keyStore.addOrUpdateCustomJsonCredential(
                label = label,
                configJson = parsed.config.toJson(),
                urlKey = parsed.config.url,
                hostSuffix = parsed.hostSuffix
            )
        }
        if (saveResult.isFailure) {
            transient.value = transient.value.copy(
                message = saveResult.exceptionOrNull()?.message ?: text(R.string.message_save_failed)
            )
            return
        }

        val savedCredential = saveResult.getOrThrow()
        val previousSettings = accountSettingsStore.get(savedCredential.id)
        accountSettingsStore.save(
            previousSettings.copy(refreshIntervalMinutes = refreshIntervalMinutes)
        )
        repository.resetSchedule(savedCredential.id)
        transient.value = transient.value.copy(
            refreshing = true,
            message = null,
            keyCheckError = null
        )
        viewModelScope.launch {
            val result = repository.refreshAll(
                force = true,
                targetCredentialId = savedCredential.id
            )
            val tested = result.firstOrNull { it.credentialId == savedCredential.id }
            if (tested?.status == SnapshotStatus.ERROR) {
                val errorDetail = DisplayTextFormatter.secondary(getApplication(), tested)
                transient.value = transient.value.copy(
                    refreshing = false,
                    message = null,
                    keyCheckError = text(R.string.api_key_test_failed, errorDetail)
                )
            } else {
                transient.value = transient.value.copy(
                    refreshing = false,
                    message = text(R.string.message_account_saved),
                    keyCheckError = null,
                    credentialSaveEvent = transient.value.credentialSaveEvent + 1
                )
            }
        }
    }

    fun removeCredential(id: String) {
        keyStore.removeCredential(id)
        repository.removeCached(id)
        accountSettingsStore.remove(id)
        transient.value = transient.value.copy(message = text(R.string.message_account_deleted))
    }

    fun saveAccountSettings(settings: AccountBalanceSettings) {
        val result = runCatching { accountSettingsStore.save(settings) }
        transient.value = if (result.isSuccess) {
            transient.value.copy(message = text(R.string.message_settings_saved))
        } else {
            transient.value.copy(
                message = result.exceptionOrNull()?.message ?: text(R.string.message_settings_failed)
            )
        }
    }

    fun setDisplayMode(mode: ProviderDisplayMode) = displayPreferences.setMode(mode)
    fun setProviderGroup(providers: Set<Provider>) = displayPreferences.setProviderGroup(providers)
    fun setContentMode(mode: BalanceContentMode) = displayPreferences.setContentMode(mode)
    fun setTextOverflowMode(mode: OverlayTextOverflowMode) =
        displayPreferences.setTextOverflowMode(mode)
    fun setCodexOverlayStyle(style: CodexOverlayStyle) =
        displayPreferences.setCodexOverlayStyle(style)
    fun setHideInLandscape(enabled: Boolean) = displayPreferences.setHideInLandscape(enabled)
    fun setDragRepositionEnabled(enabled: Boolean) =
        runtimePreferences.setDragRepositionEnabled(enabled)
    fun setScreenOffRefreshMode(mode: ScreenOffRefreshMode) =
        displayPreferences.setScreenOffRefreshMode(mode)
    fun setWifiOnlyAutoRefresh(enabled: Boolean) =
        displayPreferences.setWifiOnlyAutoRefresh(enabled)
    fun setPositionPreset(preset: StatusBarPositionPreset) = displayPreferences.setPosition(preset)
    fun setHorizontalOffsetDp(value: Int) = displayPreferences.setHorizontalOffsetDp(value)
    fun setVerticalOffsetDp(value: Int) = displayPreferences.setVerticalOffsetDp(value)
    fun setContentWidthDp(value: Int) = displayPreferences.setContentWidthDp(value)
    fun setVisualStyle(style: StatusBarVisualStyle) = displayPreferences.setVisualStyle(style)
    fun setTextColor(color: StatusBarTextColor) = displayPreferences.setTextColor(color)

    fun saveRefreshAndAutoHide(
        refreshIntervalMinutes: Int,
        autoHideEnabled: Boolean,
        autoHideMinutes: Int
    ) {
        displayPreferences.setRefreshIntervalMinutes(refreshIntervalMinutes)
        displayPreferences.setAutoHideMinutes(autoHideMinutes)
        displayPreferences.setAutoHideEnabled(autoHideEnabled)
        transient.value = transient.value.copy(message = text(R.string.message_settings_saved))
    }

    fun setAutoRestartEnabled(enabled: Boolean) {
        runtimePreferences.setAutoRestartEnabled(enabled)
    }

    fun setDesignStyle(style: AppDesignStyle) {
        backgroundPreferences.setDesignStyle(style)
    }

    fun setThemeMode(mode: AppThemeMode) {
        backgroundPreferences.setThemeMode(mode)
    }

    fun setThemeColorPreset(preset: AppThemeColorPreset) {
        backgroundPreferences.setColorPreset(preset)
    }

    fun setCustomAccentHue(hue: Float) {
        backgroundPreferences.setCustomAccentHue(hue)
    }

    fun setBackgroundDimAlpha(alpha: Float) {
        backgroundPreferences.setDimAlpha(alpha)
    }

    fun setGlassFrostIntensity(intensity: Float) {
        backgroundPreferences.setFrostIntensity(intensity)
    }

    fun importCustomBackground(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = backgroundPreferences.saveCustomImageFromUri(uri)
            transient.value = transient.value.copy(
                message = text(if (ok) R.string.message_background_updated else R.string.message_background_failed)
            )
        }
    }

    fun clearCustomBackground() {
        backgroundPreferences.clearCustomImage()
        transient.value = transient.value.copy(message = text(R.string.message_background_reset))
    }

    fun refresh(messageOnSuccess: String? = null) {
        if (transient.value.refreshing && messageOnSuccess == null) return
        transient.value = transient.value.copy(refreshing = true, message = null)
        viewModelScope.launch {
            repository.refreshAll(force = true)
            transient.value = transient.value.copy(
                refreshing = false,
                message = messageOnSuccess
            )
        }
    }

    fun loadCached() {
        repository.reloadFromCache()
    }

    fun showMessage(msg: String) {
        transient.value = transient.value.copy(message = msg)
    }

    fun clearMessage() {
        transient.value = transient.value.copy(message = null)
    }

    fun clearKeyCheckError() {
        transient.value = transient.value.copy(keyCheckError = null)
    }

    private fun text(id: Int, vararg args: Any): String =
        AppLanguagePreferences.wrap(getApplication()).getString(id, *args)

    private data class Quadruple<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
