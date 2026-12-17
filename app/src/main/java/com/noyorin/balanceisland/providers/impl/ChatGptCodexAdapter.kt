package com.noyorin.balanceisland.providers.impl

import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.CredentialVault
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.domain.plan.PlanResetDetector
import com.noyorin.balanceisland.providers.ProviderAdapter
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.ProviderIconSpec
import com.noyorin.balanceisland.providers.openai.OAuthException
import com.noyorin.balanceisland.providers.openai.OAuthTokenBundle
import com.noyorin.balanceisland.providers.openai.OpenAiOAuthClient
import org.json.JSONObject
import kotlin.math.roundToInt

class ChatGptCodexAdapter(
    private val http: ProviderHttpClient,
    private val oauthClient: OpenAiOAuthClient,
    private val credentialVault: CredentialVault,
    private val previousSnapshotProvider: (ApiCredential) -> BalanceSnapshot? = { null },
    private val clock: AppClock = SystemAppClock,
    private val whamBaseUrl: String = "https://chatgpt.com"
) : ProviderAdapter {
    override val provider = Provider.CHATGPT_CODEX
    override val recommendedRefreshIntervalMinutes = 5
    override val tracksLocalDailyUsage = false
    override val iconSpec = ProviderIconSpec(
        drawableRes = R.drawable.ic_provider_openai,
        badgeBackgroundArgb = 0xFF14161B.toInt()
    )

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val initialBundle = OAuthTokenBundle.fromJson(credential.apiKey)
            ?: return authExpiredOutcome(credential, "Invalid OAuth token state")

        var activeBundle = initialBundle
        if (activeBundle.isExpiringSoon(clock.nowEpochMillis())) {
            try {
                activeBundle = oauthClient.refreshTokens(activeBundle)
                credentialVault.updateCredentialSecret(credential.id, activeBundle.toJson())
            } catch (ex: OAuthException) {
                if (ex.isPermanentReauth) {
                    return authExpiredOutcome(credential, ex.message)
                }
                throw ex
            }
        }

        val json = try {
            fetchUsageJson(activeBundle)
        } catch (ex: ProviderApiException) {
            if (ex.statusCode == 401) {
                val refreshed = try {
                    oauthClient.refreshTokens(activeBundle).also {
                        credentialVault.updateCredentialSecret(credential.id, it.toJson())
                    }
                } catch (oauthEx: OAuthException) {
                    if (oauthEx.isPermanentReauth) {
                        return authExpiredOutcome(credential, oauthEx.message)
                    }
                    throw oauthEx
                }
                activeBundle = refreshed
                try {
                    fetchUsageJson(refreshed)
                } catch (retryEx: ProviderApiException) {
                    if (retryEx.statusCode == 401) {
                        return authExpiredOutcome(credential, retryEx.message)
                    }
                    throw retryEx
                }
            } else {
                throw ex
            }
        }

        val nowMs = clock.nowEpochMillis()
        val detail = parseQuota(
            json = json,
            fallbackPlanType = activeBundle.planType,
            accountHandle = resolveAccountHandle(activeBundle, json),
            nowMs = nowMs
        )
        val minRemaining = listOfNotNull(
            detail.primary?.remainingPercent,
            detail.secondary?.remainingPercent
        ).minOrNull()
        val status = when {
            minRemaining != null && minRemaining <= 5 -> SnapshotStatus.CRITICAL
            minRemaining != null && minRemaining <= 15 -> SnapshotStatus.WARNING
            else -> SnapshotStatus.OK
        }

        val previousPlan = previousSnapshotProvider(credential)?.detail?.let(::unwrapPlanQuota)
        val resetEvents = PlanResetDetector.detect(
            previous = previousPlan,
            current = detail,
            currentUpdatedAtMillis = nowMs
        )

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.CHATGPT_CODEX,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = detail,
                balanceAmount = null,
                currencyCode = "",
                isManualBalance = false,
                status = status,
                updatedAtEpochMillis = nowMs
            ),
            planResetEvents = resetEvents
        )
    }

    private fun fetchUsageJson(bundle: OAuthTokenBundle): JSONObject {
        val headers = buildMap {
            put("Authorization", "Bearer ${bundle.accessToken}")
            put("User-Agent", USER_AGENT)
            bundle.accountId?.takeIf { it.isNotBlank() }?.let { put("ChatGPT-Account-Id", it) }
        }
        return http.getJson("${whamBaseUrl.trimEnd('/')}/backend-api/wham/usage", headers)
    }

    private fun parseQuota(
        json: JSONObject,
        fallbackPlanType: String?,
        accountHandle: String?,
        nowMs: Long
    ): SnapshotDetail.PlanQuota {
        val rateLimit = json.optJSONObject("rate_limit") ?: json
        val planType = json.optString("plan_type").ifBlank { fallbackPlanType.orEmpty() }
        return SnapshotDetail.PlanQuota(
            planType = planType,
            primary = rateLimit.optJSONObject("primary_window")?.toQuotaWindow(nowMs),
            secondary = rateLimit.optJSONObject("secondary_window")?.toQuotaWindow(nowMs),
            accountHandle = accountHandle
        )
    }

    private fun resolveAccountHandle(bundle: OAuthTokenBundle, json: JSONObject): String? {
        bundle.resolvedDisplayName()?.let { return it }
        val userObj = json.optJSONObject("user")
        for (key in HANDLE_NAME_KEYS) {
            val candidate = json.optNonEmailString(key) ?: userObj?.optNonEmailString(key)
            if (candidate != null) return candidate
        }
        val email = bundle.resolvedEmail()
            ?: json.optNonBlankString("email")
            ?: userObj?.optNonBlankString("email")
            ?: return null
        val prefix = email.substringBefore('@').ifBlank { email }.trim()
        return OverlayDisplayEngine.truncateCodePoints(prefix, MAX_EMAIL_HANDLE_CHARS)
            .takeIf { it.isNotBlank() }
    }

    private fun JSONObject.optNonBlankString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotBlank() }
    }

    private fun JSONObject.optNonEmailString(key: String): String? =
        optNonBlankString(key)?.takeIf { !it.contains('@') }

    private fun JSONObject.toQuotaWindow(nowMs: Long): QuotaWindow? {
        if (!has("used_percent")) return null
        val remaining = (100f - optDouble("used_percent").toFloat()).roundToInt().coerceIn(0, 100)
        val resetAt = when {
            has("reset_at") -> optLong("reset_at").takeIf { it > 0L }
            has("reset_after_seconds") ->
                (nowMs / 1_000L) + optLong("reset_after_seconds").coerceAtLeast(0L)
            else -> null
        }
        val windowSec = optLong("limit_window_seconds").takeIf { it > 0L }
        return QuotaWindow(
            remainingPercent = remaining,
            resetAtEpochSeconds = resetAt,
            windowSeconds = windowSec
        )
    }

    private fun unwrapPlanQuota(detail: SnapshotDetail): SnapshotDetail.PlanQuota? = when (detail) {
        is SnapshotDetail.PlanQuota -> detail
        is SnapshotDetail.RateLimited -> detail.previousDetail?.let(::unwrapPlanQuota)
        else -> null
    }

    private fun authExpiredOutcome(credential: ApiCredential, reason: String?): ProviderFetchOutcome =
        ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.CHATGPT_CODEX,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.AuthExpired(reason),
                balanceAmount = null,
                currencyCode = "",
                isManualBalance = false,
                status = SnapshotStatus.ERROR,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        )

    companion object {
        private const val USER_AGENT = "BalanceIsland/1.0"
        private const val MAX_EMAIL_HANDLE_CHARS = 4
        private val HANDLE_NAME_KEYS = listOf("name", "username", "nickname")
    }
}
