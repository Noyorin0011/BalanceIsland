package com.noyorin.balanceisland.domain.overlay

import android.content.Context
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.domain.plan.PlanCountdownCalculator
import com.noyorin.balanceisland.domain.plan.PlanWindowClassifier
import com.noyorin.balanceisland.domain.plan.PlanWindowKind
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import java.util.Locale
import kotlin.math.ceil

object DisplayTextFormatter {
    fun primary(
        context: Context,
        snapshot: BalanceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val strings = AppLanguagePreferences.wrap(context)
        return formatPrimary(strings, snapshot, snapshot.detail, nowMillis)
    }

    fun secondary(
        context: Context,
        snapshot: BalanceSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val strings = AppLanguagePreferences.wrap(context)
        return formatSecondary(strings, snapshot, snapshot.detail, nowMillis)
    }

    fun compact(
        context: Context,
        snapshot: BalanceSnapshot,
        showToday: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        contentWidthDp: Int = OverlayDisplayConfig().contentWidthDp,
        overflowMode: OverlayTextOverflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
        hasAccountQualifier: Boolean = false
    ): String {
        val strings = AppLanguagePreferences.wrap(context)
        val effectiveDetail = unwrapCompactDetail(snapshot)
        if (effectiveDetail is SnapshotDetail.PlanQuota) {
            return formatPlanOverlay(
                plan = effectiveDetail,
                contentWidthDp = contentWidthDp,
                overflowMode = overflowMode,
                hasAccountQualifier = hasAccountQualifier,
                nowMillis = nowMillis
            ) ?: strings.getString(R.string.plan_no_data)
        }
        val todayUsed = snapshot.todayUsedAmount
        val balance = snapshot.balanceAmount
        if (!showToday || todayUsed == null || balance == null) {
            return formatPrimary(strings, snapshot, snapshot.detail, nowMillis)
        }
        val formatRes = if (snapshot.todayUsageIsEstimated) {
            R.string.status_today_estimated
        } else {
            R.string.status_today_balance
        }
        return strings.getString(
            formatRes,
            currencyAmount(snapshot.currencyCode, todayUsed),
            currencyAmount(snapshot.currencyCode, balance)
        )
    }

    fun formatPlanWindowLabel(strings: Context, kind: PlanWindowKind): String = strings.getString(
        when (kind) {
            PlanWindowKind.FIVE_HOUR -> R.string.plan_overlay_label_five_hour
            PlanWindowKind.WEEKLY -> R.string.plan_overlay_label_weekly
            PlanWindowKind.UNKNOWN -> R.string.plan_overlay_label_generic
        }
    )

    fun formatCountdown(strings: Context, resetAtSeconds: Long, nowMillis: Long): String {
        val countdown = PlanCountdownCalculator.countdown(resetAtSeconds, nowMillis)
        return when {
            countdown.days > 0 -> strings.getString(
                R.string.plan_overlay_countdown_days,
                countdown.days,
                countdown.hours
            )
            countdown.hours > 0 -> strings.getString(
                R.string.plan_overlay_countdown_hours,
                countdown.hours,
                countdown.minutes
            )
            else -> strings.getString(R.string.plan_overlay_countdown_minutes, countdown.minutes)
        }
    }

    fun currencyAmount(currencyCode: String, value: Double): String =
        currencySymbol(currencyCode) + money(value)

    fun currencySymbol(currencyCode: String): String = when (currencyCode.uppercase(Locale.ROOT)) {
        "CNY", "RMB" -> "¥"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> "$"
    }

    fun money(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun formatPrimary(
        strings: Context,
        snapshot: BalanceSnapshot,
        detail: SnapshotDetail,
        nowMillis: Long
    ): String = when (detail) {
        SnapshotDetail.Waiting -> strings.getString(R.string.snapshot_waiting)
        is SnapshotDetail.Balance -> snapshot.balanceAmount?.let {
            currencyAmount(snapshot.currencyCode, it)
        } ?: strings.getString(R.string.snapshot_waiting)
        is SnapshotDetail.Budget -> {
            val remaining = snapshot.balanceAmount ?: (detail.limit - detail.spent).coerceAtLeast(0.0)
            strings.getString(R.string.snapshot_available, currencyAmount(snapshot.currencyCode, remaining))
        }
        is SnapshotDetail.MonthSpend -> strings.getString(
            R.string.snapshot_month_spend,
            currencyAmount(snapshot.currencyCode, detail.spent)
        )
        SnapshotDetail.KeyValid -> strings.getString(R.string.snapshot_key_valid)
        is SnapshotDetail.PlanQuota -> formatPlanVerbose(strings, detail, nowMillis)
            ?: strings.getString(R.string.plan_no_data)
        is SnapshotDetail.RateLimited -> {
            val base = detail.previousDetail
            if (base != null && snapshot.updatedAtEpochMillis > 0L) {
                formatPrimary(strings, snapshot, base, nowMillis)
            } else {
                strings.getString(R.string.snapshot_query_deferred)
            }
        }
        is SnapshotDetail.AuthExpired -> strings.getString(R.string.oauth_auth_expired_title)
        is SnapshotDetail.Error -> strings.getString(R.string.snapshot_query_failed)
        is SnapshotDetail.ManualOverride -> {
            val amount = snapshot.balanceAmount ?: 0.0
            currencyAmount(snapshot.currencyCode, amount)
        }
        is SnapshotDetail.LegacyText -> detail.primaryText
    }

    private fun formatSecondary(
        strings: Context,
        snapshot: BalanceSnapshot,
        detail: SnapshotDetail,
        nowMillis: Long
    ): String = when (detail) {
        SnapshotDetail.Waiting -> strings.getString(R.string.snapshot_tap_refresh)
        is SnapshotDetail.Balance -> when {
            detail.toppedUp != null && detail.granted != null -> strings.getString(
                R.string.snapshot_topup_grant,
                currencyAmount(snapshot.currencyCode, detail.toppedUp),
                currencyAmount(snapshot.currencyCode, detail.granted)
            )
            detail.purchased != null && detail.used != null -> strings.getString(
                R.string.snapshot_purchased_used,
                currencyAmount(snapshot.currencyCode, detail.purchased),
                currencyAmount(snapshot.currencyCode, detail.used)
            )
            detail.cash != null && detail.voucher != null -> strings.getString(
                R.string.snapshot_cash_voucher,
                currencyAmount(snapshot.currencyCode, detail.cash),
                currencyAmount(snapshot.currencyCode, detail.voucher)
            )
            detail.toppedUp != null || detail.granted != null -> buildString {
                if (detail.toppedUp != null) {
                    append(strings.getString(R.string.snapshot_topup, currencyAmount(snapshot.currencyCode, detail.toppedUp)))
                }
                if (detail.granted != null) {
                    if (isNotEmpty()) append(" · ")
                    append(strings.getString(R.string.snapshot_grant, currencyAmount(snapshot.currencyCode, detail.granted)))
                }
                if (isEmpty()) append(strings.getString(R.string.snapshot_official_total))
            }
            !detail.subtitle.isNullOrBlank() -> detail.subtitle
            else -> strings.getString(R.string.snapshot_official_total)
        }
        is SnapshotDetail.Budget -> strings.getString(
            R.string.snapshot_month_used_limit,
            currencyAmount(snapshot.currencyCode, detail.spent),
            currencyAmount(snapshot.currencyCode, detail.limit)
        )
        is SnapshotDetail.MonthSpend -> strings.getString(R.string.snapshot_no_limit)
        SnapshotDetail.KeyValid -> strings.getString(R.string.snapshot_manual_required)
        is SnapshotDetail.PlanQuota -> buildString {
            if (detail.planType.isNotBlank()) {
                append(strings.getString(R.string.plan_type_value, detail.planType))
            } else {
                append(strings.getString(R.string.oauth_connected_badge))
            }
        }
        is SnapshotDetail.RateLimited -> {
            val remainingMinutes = ceil((detail.retryAtEpochMillis - nowMillis) / 60_000.0)
                .toInt()
                .coerceAtLeast(1)
            strings.getString(R.string.snapshot_rate_limited_retry, remainingMinutes)
        }
        is SnapshotDetail.AuthExpired -> strings.getString(R.string.oauth_auth_expired_hint)
        is SnapshotDetail.Error -> formatError(strings, detail)
        is SnapshotDetail.ManualOverride -> strings.getString(
            R.string.snapshot_manual_status,
            formatPrimary(strings, snapshot, detail.baseDetail, nowMillis)
        )
        is SnapshotDetail.LegacyText -> detail.secondaryText
    }

    fun formatError(strings: Context, error: SnapshotDetail.Error): String = when (error.kind) {
        SnapshotErrorKind.MISSING_BALANCE -> strings.getString(R.string.error_missing_balance)
        SnapshotErrorKind.NO_CURRENCY -> strings.getString(R.string.error_no_currency)
        SnapshotErrorKind.MISSING_USAGE -> strings.getString(R.string.error_missing_usage)
        SnapshotErrorKind.MISSING_CREDIT -> strings.getString(R.string.error_missing_credit)
        SnapshotErrorKind.MISSING_ACCOUNT -> strings.getString(R.string.error_missing_account)
        SnapshotErrorKind.MISSING_RECOGNIZABLE_BALANCE ->
            strings.getString(R.string.error_missing_recognizable_balance)
        SnapshotErrorKind.MIMO_TOKEN_PLAN_UNSUPPORTED ->
            strings.getString(R.string.error_mimo_token_plan_unsupported)
        SnapshotErrorKind.EMPTY_RESPONSE -> strings.getString(R.string.error_empty_response)
        SnapshotErrorKind.MISSING_FIELD -> strings.getString(
            R.string.error_missing_field,
            error.fieldName.orEmpty()
        )
        SnapshotErrorKind.NETWORK -> strings.getString(R.string.error_network)
        SnapshotErrorKind.HTTP -> error.rawMessage?.takeIf { it.isNotBlank() }
            ?: error.httpStatus?.let { "HTTP $it" }
            ?: strings.getString(R.string.error_api)
        SnapshotErrorKind.PARSE -> error.rawMessage?.takeIf { it.isNotBlank() }
            ?: strings.getString(R.string.error_unknown)
        SnapshotErrorKind.UNKNOWN -> error.rawMessage?.takeIf { it.isNotBlank() }
            ?: strings.getString(R.string.error_unknown)
    }

    private const val QUALIFIER_RESERVED_WIDTH_DP = 44
    private const val PLAN_FULL_WIDTH_DP = 125
    private const val PLAN_MEDIUM_WIDTH_DP = 85
    private const val PLAN_ULTRA_NARROW_SINGLE_DP = 56
    private const val PLAN_URGENT_THRESHOLD_PERCENT = 15

    fun formatCompactCountdown(
        resetAtSeconds: Long,
        windowSeconds: Long?,
        nowMillis: Long
    ): String {
        val countdown = PlanCountdownCalculator.countdown(resetAtSeconds, nowMillis)
        return when (PlanWindowClassifier.classify(windowSeconds)) {
            PlanWindowKind.FIVE_HOUR -> String.format(
                Locale.US,
                "%d:%02d",
                countdown.days * 24L + countdown.hours,
                countdown.minutes
            )
            PlanWindowKind.WEEKLY -> {
                val hours = if (countdown.days == 0L && countdown.hours == 0L && countdown.minutes > 0L) {
                    1L
                } else {
                    countdown.hours
                }
                String.format(Locale.US, "%d:%02d", countdown.days, hours)
            }
            PlanWindowKind.UNKNOWN -> if (countdown.days > 0L) {
                String.format(Locale.US, "%d:%02d", countdown.days, countdown.hours)
            } else {
                String.format(Locale.US, "%d:%02d", countdown.hours, countdown.minutes)
            }
        }
    }

    fun formatPlanOverlay(
        plan: SnapshotDetail.PlanQuota,
        contentWidthDp: Int,
        overflowMode: OverlayTextOverflowMode,
        hasAccountQualifier: Boolean,
        nowMillis: Long
    ): String? {
        val planLayout = resolveOverlayPlanLayout(
            plan = plan,
            contentWidthDp = contentWidthDp,
            overflowMode = overflowMode,
            hasAccountQualifier = hasAccountQualifier
        ) ?: return null

        val primaryText = formatOverlaySegment(planLayout.first, planLayout.firstWithReset, nowMillis)
        val second = planLayout.second ?: return primaryText
        val secondaryText = formatOverlaySegment(second, planLayout.secondWithReset, nowMillis)
        val separator = if (!planLayout.firstWithReset && !planLayout.secondWithReset) "·" else " · "
        return "$primaryText$separator$secondaryText"
    }

    fun planOverlayShowsCountdown(
        plan: SnapshotDetail.PlanQuota,
        contentWidthDp: Int,
        overflowMode: OverlayTextOverflowMode,
        hasAccountQualifier: Boolean
    ): Boolean {
        val planLayout = resolveOverlayPlanLayout(
            plan = plan,
            contentWidthDp = contentWidthDp,
            overflowMode = overflowMode,
            hasAccountQualifier = hasAccountQualifier
        ) ?: return false
        return (planLayout.firstWithReset && planLayout.first.resetAtEpochSeconds != null) ||
            (planLayout.secondWithReset && planLayout.second?.resetAtEpochSeconds != null)
    }

    private data class OverlayPlanLayout(
        val first: QuotaWindow,
        val firstWithReset: Boolean,
        val second: QuotaWindow?,
        val secondWithReset: Boolean
    )

    private fun resolveOverlayPlanLayout(
        plan: SnapshotDetail.PlanQuota,
        contentWidthDp: Int,
        overflowMode: OverlayTextOverflowMode,
        hasAccountQualifier: Boolean
    ): OverlayPlanLayout? {
        val windows = listOfNotNull(plan.primary, plan.secondary)
        if (windows.isEmpty()) return null

        if (overflowMode == OverlayTextOverflowMode.INFINITE_MARQUEE) {
            return if (windows.size == 1) {
                OverlayPlanLayout(windows[0], true, null, false)
            } else {
                OverlayPlanLayout(windows[0], true, windows[1], true)
            }
        }

        val availableWidthDp = (
            contentWidthDp - if (hasAccountQualifier) QUALIFIER_RESERVED_WIDTH_DP else 0
            ).coerceAtLeast(0)

        if (windows.size == 1) {
            return OverlayPlanLayout(
                first = windows[0],
                firstWithReset = availableWidthDp >= PLAN_ULTRA_NARROW_SINGLE_DP,
                second = null,
                secondWithReset = false
            )
        }

        val primary = windows[0]
        val secondary = windows[1]
        return when {
            availableWidthDp >= PLAN_FULL_WIDTH_DP -> OverlayPlanLayout(
                first = primary,
                firstWithReset = true,
                second = secondary,
                secondWithReset = true
            )
            availableWidthDp >= PLAN_MEDIUM_WIDTH_DP -> {
                val showSecondaryReset =
                    secondary.remainingPercent <= PLAN_URGENT_THRESHOLD_PERCENT &&
                        secondary.remainingPercent < primary.remainingPercent
                OverlayPlanLayout(
                    first = primary,
                    firstWithReset = !showSecondaryReset,
                    second = secondary,
                    secondWithReset = showSecondaryReset
                )
            }
            primary.remainingPercent <= PLAN_URGENT_THRESHOLD_PERCENT ||
                secondary.remainingPercent <= PLAN_URGENT_THRESHOLD_PERCENT -> {
                val urgent = if (secondary.remainingPercent < primary.remainingPercent) {
                    secondary
                } else {
                    primary
                }
                OverlayPlanLayout(
                    first = urgent,
                    firstWithReset = true,
                    second = null,
                    secondWithReset = false
                )
            }
            else -> OverlayPlanLayout(
                first = primary,
                firstWithReset = false,
                second = secondary,
                secondWithReset = false
            )
        }
    }

    private fun formatOverlaySegment(
        window: QuotaWindow,
        includeReset: Boolean,
        nowMillis: Long
    ): String {
        if (!includeReset) {
            return formatWindowPercentOnly(window)
        }
        return formatWindowFull(window, nowMillis)
    }

    private fun formatWindowFull(window: QuotaWindow, nowMillis: Long): String {
        val customPrefix = window.customLabel?.takeIf { it.isNotBlank() }?.let { "$it " }.orEmpty()
        val reset = window.resetAtEpochSeconds?.let { resetAt ->
            formatCompactCountdown(resetAt, window.windowSeconds, nowMillis)
        }
        return "$customPrefix${window.remainingPercent}%${reset?.let { "/$it" }.orEmpty()}"
    }

    private fun formatWindowPercentOnly(window: QuotaWindow): String = "${window.remainingPercent}%"

    private fun unwrapCompactDetail(snapshot: BalanceSnapshot): SnapshotDetail =
        when (val detail = snapshot.detail) {
            is SnapshotDetail.RateLimited -> {
                val previous = detail.previousDetail
                if (previous != null && snapshot.updatedAtEpochMillis > 0L) previous else detail
            }
            else -> detail
        }

    private fun formatPlanVerbose(
        strings: Context,
        plan: SnapshotDetail.PlanQuota,
        nowMillis: Long
    ): String? {
        val windows = listOfNotNull(plan.primary, plan.secondary)
        if (windows.isEmpty()) return null
        return windows.joinToString(" · ") { window ->
            formatWindowCompact(strings, window, nowMillis)
        }
    }

    private fun formatWindowCompact(
        strings: Context,
        window: QuotaWindow,
        nowMillis: Long
    ): String {
        val label = window.customLabel?.takeIf { it.isNotBlank() }
            ?: formatPlanWindowLabel(strings, PlanWindowClassifier.classify(window.windowSeconds))
        val reset = window.resetAtEpochSeconds?.let { resetAt ->
            formatCountdown(strings, resetAt, nowMillis)
        }
        return if (reset == null) {
            strings.getString(R.string.plan_overlay_usage, label, window.remainingPercent)
        } else {
            strings.getString(
                R.string.plan_overlay_usage_with_reset,
                label,
                window.remainingPercent,
                reset
            )
        }
    }
}
