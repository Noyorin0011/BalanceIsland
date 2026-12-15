package com.noyorin.balanceisland.providers.impl

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.domain.plan.PlanResetDetector
import com.noyorin.balanceisland.providers.ProviderAdapter
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.ProviderRegistry
import com.noyorin.balanceisland.providers.custom.CustomJsonConfig
import com.noyorin.balanceisland.providers.optDoubleOrNull
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/** Adapter for user-hosted read-only JSON feeds representing either plan quotas or balances. */
class CustomJsonAdapter(
    private val http: ProviderHttpClient,
    private val previousSnapshotProvider: (ApiCredential) -> BalanceSnapshot? = { null },
    private val clock: AppClock = SystemAppClock
) : ProviderAdapter {
    override val provider = Provider.CUSTOM_JSON
    override val recommendedRefreshIntervalMinutes = 2
    override val tracksLocalDailyUsage = false
    override val iconSpec = ProviderRegistry.iconSpec(Provider.CUSTOM_JSON)

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val config = CustomJsonConfig.fromJson(credential.apiKey)
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.PARSE,
                message = "Invalid custom JSON source configuration"
            )
        val headers = buildMap {
            put("User-Agent", USER_AGENT)
            if (!config.authHeaderName.isNullOrBlank() && !config.authHeaderValue.isNullOrBlank()) {
                put(config.authHeaderName, config.authHeaderValue)
            }
        }
        val json = http.getJson(config.url, headers)
        val nowMs = clock.nowEpochMillis()
        val explicitStatus = parseStatus(json.optString("status"))

        if (isPlanPayload(json)) {
            val detail = parsePlanQuota(json, nowMs)
            val minRemaining = listOfNotNull(
                detail.primary?.remainingPercent,
                detail.secondary?.remainingPercent
            ).minOrNull()
            val status = explicitStatus ?: when {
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
                    provider = Provider.CUSTOM_JSON,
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

        val balanceAmount = json.optDoubleOrNull("balance")
            ?: json.optDoubleOrNull("remaining")
            ?: json.optDoubleOrNull("available")
            ?: json.optDoubleOrNull("amount")
        if (balanceAmount != null) {
            val currency = json.optString("currency").ifBlank { "USD" }.uppercase(Locale.US)
            val todayUsed = json.optDoubleOrNull("today_used") ?: json.optDoubleOrNull("todayUsed")
            val subtitle = json.optString("note").ifBlank { json.optString("subtitle") }
                .trim()
                .takeIf { it.isNotBlank() }
                ?.take(MAX_SUBTITLE_LENGTH)
            return ProviderFetchOutcome(
                BalanceSnapshot(
                    provider = Provider.CUSTOM_JSON,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = SnapshotDetail.Balance(subtitle = subtitle),
                    balanceAmount = balanceAmount,
                    currencyCode = currency,
                    isManualBalance = false,
                    status = explicitStatus ?: SnapshotStatus.OK,
                    updatedAtEpochMillis = nowMs,
                    todayUsedAmount = todayUsed,
                    todayUsageIsEstimated = false
                )
            )
        }

        val limit = json.optDoubleOrNull("limit")
        val spent = json.optDoubleOrNull("spent")
        if (limit != null && limit > 0.0 && spent != null) {
            val currency = json.optString("currency").ifBlank { "USD" }.uppercase(Locale.US)
            val remaining = (limit - spent).coerceAtLeast(0.0)
            return ProviderFetchOutcome(
                BalanceSnapshot(
                    provider = Provider.CUSTOM_JSON,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = SnapshotDetail.Budget(spent = spent, limit = limit),
                    balanceAmount = remaining,
                    currencyCode = currency,
                    isManualBalance = false,
                    status = explicitStatus ?: SnapshotStatus.OK,
                    updatedAtEpochMillis = nowMs
                )
            )
        }

        throw ProviderApiException(
            errorKind = SnapshotErrorKind.MISSING_RECOGNIZABLE_BALANCE,
            message = "Unrecognized JSON payload"
        )
    }

    private fun isPlanPayload(json: JSONObject): Boolean {
        val type = json.optString("type").lowercase(Locale.US)
        if (type in setOf("plan", "quota", "plan_quota")) return true
        val windows = json.optJSONArray("windows")
        if (windows != null && windows.length() > 0) return true
        return json.has("primary") ||
            json.has("secondary") ||
            json.has("rate_limit") ||
            json.has("remaining_percent") ||
            json.has("remainingPercent") ||
            json.has("used_percent") ||
            json.has("usedPercent")
    }

    private fun parsePlanQuota(json: JSONObject, nowMs: Long): SnapshotDetail.PlanQuota {
        val planType = json.optString("plan_type").ifBlank { json.optString("plan") }.trim()
        val windowsArray = json.optJSONArray("windows")
        if (windowsArray != null && windowsArray.length() > 0) {
            val parsed = (0 until windowsArray.length())
                .mapNotNull { windowsArray.optJSONObject(it)?.toCustomQuotaWindow(nowMs) }
            if (parsed.isNotEmpty()) {
                return SnapshotDetail.PlanQuota(
                    planType = planType,
                    primary = parsed.getOrNull(0),
                    secondary = parsed.getOrNull(1)
                )
            }
        }
        val rateLimit = json.optJSONObject("rate_limit")
        if (rateLimit != null) {
            val primary = rateLimit.optJSONObject("primary_window")?.toCustomQuotaWindow(nowMs)
            val secondary = rateLimit.optJSONObject("secondary_window")?.toCustomQuotaWindow(nowMs)
            if (primary != null || secondary != null) {
                return SnapshotDetail.PlanQuota(planType = planType, primary = primary, secondary = secondary)
            }
        }
        val primary = json.optJSONObject("primary")?.toCustomQuotaWindow(nowMs)
            ?: json.toCustomQuotaWindow(nowMs)
        val secondary = json.optJSONObject("secondary")?.toCustomQuotaWindow(nowMs)
        if (primary == null && secondary == null) {
            throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_RECOGNIZABLE_BALANCE,
                message = "No recognizable quota windows in JSON payload"
            )
        }
        return SnapshotDetail.PlanQuota(
            planType = planType,
            primary = primary,
            secondary = secondary
        )
    }

    private fun JSONObject.toCustomQuotaWindow(nowMs: Long): QuotaWindow? {
        val remainingRaw = optDoubleOrNull("remaining_percent")
            ?: optDoubleOrNull("remainingPercent")
            ?: (optDoubleOrNull("used_percent") ?: optDoubleOrNull("usedPercent"))?.let { 100.0 - it }
            ?: return null
        val remaining = remainingRaw.roundToInt().coerceIn(0, 100)
        val resetAt = parseResetAtSeconds(this, "reset_at")
            ?: parseResetAtSeconds(this, "resetAt")
            ?: (optLongOrNull("reset_after_seconds") ?: optLongOrNull("resetAfterSeconds"))?.let {
                (nowMs / 1_000L) + it.coerceAtLeast(0L)
            }
        val windowSec = optLongOrNull("window_seconds")
            ?: optLongOrNull("windowSeconds")
            ?: optLongOrNull("limit_window_seconds")
            ?: optLongOrNull("limitWindowSeconds")
        val label = optString("label").ifBlank { optString("name") }
            .trim()
            .takeIf { it.isNotBlank() }
            ?.take(MAX_WINDOW_LABEL_LENGTH)
        return QuotaWindow(
            remainingPercent = remaining,
            resetAtEpochSeconds = resetAt,
            windowSeconds = windowSec,
            customLabel = label
        )
    }

    private fun parseResetAtSeconds(json: JSONObject, key: String): Long? {
        if (!json.has(key) || json.isNull(key)) return null
        return when (val raw = json.opt(key)) {
            is Number -> normalizeEpochSeconds(raw.toLong())
            is String -> {
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) null
                else trimmed.toLongOrNull()?.let(::normalizeEpochSeconds)
                    ?: runCatching { Instant.parse(trimmed).epochSecond }.getOrNull()
            }
            else -> null
        }
    }

    private fun normalizeEpochSeconds(value: Long): Long? {
        if (value <= 0L) return null
        return if (value > MILLIS_THRESHOLD) value / 1_000L else value
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return when (val raw = opt(key)) {
            is Number -> raw.toLong().takeIf { it > 0L }
            is String -> raw.trim().toLongOrNull()?.takeIf { it > 0L }
            else -> null
        }
    }

    private fun parseStatus(raw: String): SnapshotStatus? = when (raw.trim().lowercase(Locale.US)) {
        "ok" -> SnapshotStatus.OK
        "warning", "warn" -> SnapshotStatus.WARNING
        "critical", "crit" -> SnapshotStatus.CRITICAL
        else -> null
    }

    private fun unwrapPlanQuota(detail: SnapshotDetail): SnapshotDetail.PlanQuota? = when (detail) {
        is SnapshotDetail.PlanQuota -> detail
        is SnapshotDetail.RateLimited -> detail.previousDetail?.let(::unwrapPlanQuota)
        else -> null
    }

    companion object {
        private const val USER_AGENT = "BalanceIsland/1.0"
        private const val MILLIS_THRESHOLD = 10_000_000_000L
        private const val MAX_WINDOW_LABEL_LENGTH = 16
        private const val MAX_SUBTITLE_LENGTH = 64
    }
}
