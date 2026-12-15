package com.noyorin.balanceisland.providers.impl

import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.providers.ProviderAdapter
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.ProviderIconSpec

class KeyCheckAdapter(
    override val provider: Provider,
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val baseUrlOverride: String? = null
) : ProviderAdapter {
    override val recommendedRefreshIntervalMinutes = 15
    override val tracksLocalDailyUsage = false
    override val iconSpec: ProviderIconSpec = when (provider) {
        Provider.MIMO -> ProviderIconSpec(R.drawable.ic_provider_mimo)
        Provider.ANTHROPIC -> ProviderIconSpec(R.drawable.ic_provider_anthropic)
        Provider.GEMINI -> ProviderIconSpec(R.drawable.ic_provider_gemini)
        Provider.XAI -> ProviderIconSpec(
            drawableRes = R.drawable.ic_provider_xai,
            badgeBackgroundArgb = 0xFF14161B.toInt()
        )
        else -> throw IllegalArgumentException("Unsupported key-check provider: $provider")
    }

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        when (provider) {
            Provider.MIMO -> {
                if (credential.apiKey.startsWith(MIMO_TOKEN_PLAN_KEY_PREFIX)) {
                    throw ProviderApiException(
                        errorKind = SnapshotErrorKind.MIMO_TOKEN_PLAN_UNSUPPORTED,
                        message = "MiMo tp- key unsupported"
                    )
                }
                val base = (baseUrlOverride ?: "https://api.xiaomimimo.com").trimEnd('/')
                http.getJson("$base/v1/models", mapOf("api-key" to credential.apiKey))
            }
            Provider.ANTHROPIC -> {
                val base = (baseUrlOverride ?: "https://api.anthropic.com").trimEnd('/')
                http.getJson(
                    url = "$base/v1/models",
                    headers = mapOf(
                        "x-api-key" to credential.apiKey,
                        "anthropic-version" to "2023-06-01"
                    )
                )
            }
            Provider.GEMINI -> {
                val base = (baseUrlOverride ?: "https://generativelanguage.googleapis.com").trimEnd('/')
                http.getJson(
                    url = "$base/v1beta/models",
                    headers = mapOf("x-goog-api-key" to credential.apiKey)
                )
            }
            Provider.XAI -> {
                val base = (baseUrlOverride ?: "https://api.x.ai").trimEnd('/')
                http.getJson("$base/v1/models", credential.apiKey)
            }
            else -> error("Unsupported key-check provider: $provider")
        }

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = provider,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.KeyValid,
                balanceAmount = null,
                currencyCode = provider.defaultCurrency,
                isManualBalance = false,
                status = SnapshotStatus.OK,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }

    companion object {
        private const val MIMO_TOKEN_PLAN_KEY_PREFIX = "tp-"
    }
}
