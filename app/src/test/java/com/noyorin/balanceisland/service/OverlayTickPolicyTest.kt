package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayTickPolicyTest {
    private val staticBalance = BalanceSnapshot(
        provider = Provider.DEEPSEEK,
        credentialId = "ds1",
        accountLabel = "Main",
        keySuffix = "1111",
        detail = SnapshotDetail.Balance(),
        balanceAmount = 42.0,
        currencyCode = "CNY",
        isManualBalance = false,
        status = SnapshotStatus.OK,
        updatedAtEpochMillis = 1_000L
    )

    private val balanceWithToday = staticBalance.copy(
        todayUsedAmount = 3.5,
        todayUsageIsEstimated = true
    )

    private val planQuotaWithReset = BalanceSnapshot(
        provider = Provider.CHATGPT_CODEX,
        credentialId = "cx1",
        accountLabel = "Codex",
        keySuffix = "9999",
        detail = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(80, 2_000L, 18_000L),
            secondary = null
        ),
        balanceAmount = null,
        currencyCode = "",
        isManualBalance = false,
        status = SnapshotStatus.OK,
        updatedAtEpochMillis = 1_000L
    )

    private val planQuotaWithoutReset = planQuotaWithReset.copy(
        detail = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(80, null, 18_000L),
            secondary = null
        )
    )

    private val rateLimited = staticBalance.copy(
        detail = SnapshotDetail.RateLimited(
            retryAtEpochMillis = 120_000L,
            previousDetail = SnapshotDetail.Balance()
        ),
        status = SnapshotStatus.WARNING
    )

    @Test
    fun nextDisplayTickIntervalReturnsNullWhenScreenOffHiddenOrEmpty() {
        val multi = listOf(staticBalance, planQuotaWithReset)
        val config = OverlayDisplayConfig()
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = multi,
                config = config,
                overlayVisible = true,
                screenInteractive = false
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = multi,
                config = config,
                overlayVisible = false,
                screenInteractive = true
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = emptyList(),
                config = config,
                overlayVisible = true,
                screenInteractive = true
            )
        )
    }

    @Test
    fun nextDisplayTickIntervalSelectsCadenceByContent() {
        val baseConfig = OverlayDisplayConfig(contentMode = BalanceContentMode.BALANCE_ONLY)

        assertEquals(
            OverlayTickPolicy.ROTATE_INTERVAL_MS,
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(staticBalance, planQuotaWithReset),
                config = baseConfig,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertEquals(
            OverlayTickPolicy.ROTATE_INTERVAL_MS,
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(balanceWithToday),
                config = baseConfig.copy(contentMode = BalanceContentMode.AUTO_ROTATE),
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertEquals(
            OverlayTickPolicy.COUNTDOWN_INTERVAL_MS,
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(planQuotaWithReset),
                config = baseConfig,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(planQuotaWithoutReset),
                config = baseConfig,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertEquals(
            OverlayTickPolicy.COUNTDOWN_INTERVAL_MS,
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(rateLimited),
                config = baseConfig,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(staticBalance),
                config = baseConfig,
                overlayVisible = true,
                screenInteractive = true
            )
        )

        val dualNormalPlan = planQuotaWithReset.copy(
            detail = SnapshotDetail.PlanQuota(
                planType = "plus",
                primary = QuotaWindow(85, 12_000L, 18_000L),
                secondary = QuotaWindow(92, 400_000L, 604_800L)
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(dualNormalPlan),
                config = baseConfig.copy(
                    contentWidthDp = 72,
                    textOverflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE
                ),
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertEquals(
            OverlayTickPolicy.COUNTDOWN_INTERVAL_MS,
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(dualNormalPlan),
                config = baseConfig.copy(
                    contentWidthDp = 72,
                    textOverflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE
                ),
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertNull(
            OverlayTickPolicy.nextDisplayTickIntervalMillis(
                visibleSnapshots = listOf(dualNormalPlan),
                config = baseConfig.copy(
                    contentWidthDp = 220,
                    codexOverlayStyle = CodexOverlayStyle.GAUGE_ICON
                ),
                overlayVisible = true,
                screenInteractive = true
            )
        )
    }

    @Test
    fun autoHideCheckAndMarqueeRequireInteractiveVisibleState() {
        val enabledConfig = OverlayDisplayConfig(autoHideEnabled = true)
        assertTrue(OverlayTickPolicy.shouldRunAutoHideCheck(enabledConfig, overlayVisible = true, screenInteractive = true))
        assertFalse(OverlayTickPolicy.shouldRunAutoHideCheck(enabledConfig, overlayVisible = false, screenInteractive = true))
        assertFalse(OverlayTickPolicy.shouldRunAutoHideCheck(enabledConfig, overlayVisible = true, screenInteractive = false))
        assertFalse(
            OverlayTickPolicy.shouldRunAutoHideCheck(
                enabledConfig.copy(autoHideEnabled = false),
                overlayVisible = true,
                screenInteractive = true
            )
        )

        assertTrue(
            OverlayTickPolicy.shouldAnimateMarquee(
                hasActiveSnapshot = true,
                textOverflows = true,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertFalse(
            OverlayTickPolicy.shouldAnimateMarquee(
                hasActiveSnapshot = false,
                textOverflows = true,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertFalse(
            OverlayTickPolicy.shouldAnimateMarquee(
                hasActiveSnapshot = true,
                textOverflows = false,
                overlayVisible = true,
                screenInteractive = true
            )
        )
        assertFalse(
            OverlayTickPolicy.shouldAnimateMarquee(
                hasActiveSnapshot = true,
                textOverflows = true,
                overlayVisible = false,
                screenInteractive = true
            )
        )
        assertFalse(
            OverlayTickPolicy.shouldAnimateMarquee(
                hasActiveSnapshot = true,
                textOverflows = true,
                overlayVisible = true,
                screenInteractive = false
            )
        )
    }
}
