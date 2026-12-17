package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine

internal object OverlayTickPolicy {
    const val ROTATE_INTERVAL_MS = 5_000L
    const val COUNTDOWN_INTERVAL_MS = 30_000L
    const val HIDE_CHECK_INTERVAL_MS = 30_000L

    fun nextDisplayTickIntervalMillis(
        visibleSnapshots: List<BalanceSnapshot>,
        config: OverlayDisplayConfig,
        overlayVisible: Boolean,
        screenInteractive: Boolean
    ): Long? {
        if (!screenInteractive || !overlayVisible || visibleSnapshots.isEmpty()) {
            return null
        }
        if (visibleSnapshots.size > 1) {
            return ROTATE_INTERVAL_MS
        }
        val single = visibleSnapshots[0]
        if (config.contentMode == BalanceContentMode.AUTO_ROTATE &&
            single.todayUsedAmount != null &&
            single.balanceAmount != null
        ) {
            return ROTATE_INTERVAL_MS
        }
        if (config.codexOverlayStyle == CodexOverlayStyle.GAUGE_ICON &&
            OverlayDisplayEngine.isPlanQuotaSnapshot(single)
        ) {
            return null
        }
        return when (val detail = single.detail) {
            is SnapshotDetail.PlanQuota -> {
                if (
                    DisplayTextFormatter.planOverlayShowsCountdown(
                        plan = detail,
                        contentWidthDp = config.contentWidthDp,
                        overflowMode = config.textOverflowMode,
                        hasAccountQualifier = false
                    )
                ) {
                    COUNTDOWN_INTERVAL_MS
                } else {
                    null
                }
            }
            is SnapshotDetail.RateLimited -> COUNTDOWN_INTERVAL_MS
            else -> null
        }
    }

    fun shouldRunAutoHideCheck(
        config: OverlayDisplayConfig,
        overlayVisible: Boolean,
        screenInteractive: Boolean
    ): Boolean = screenInteractive && config.autoHideEnabled && overlayVisible

    fun shouldAnimateMarquee(
        hasActiveSnapshot: Boolean,
        textOverflows: Boolean,
        overlayVisible: Boolean,
        screenInteractive: Boolean
    ): Boolean = screenInteractive && overlayVisible && hasActiveSnapshot && textOverflows
}
