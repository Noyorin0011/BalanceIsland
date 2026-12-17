package com.noyorin.balanceisland.domain.overlay

import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayTextFormatterTest {

    private val fiveHourWindowSeconds = 18_000L
    private val weeklyWindowSeconds = 604_800L

    @Test
    fun formatCompactCountdownUsesHourMinuteFor5hAndDayHourForWeekly() {
        val nowMs = 1_000_000L * 1_000L
        val nowSec = 1_000_000L

        // 5h: 3h20m -> "3:20", 45m -> "0:45", 4h05m -> "4:05"
        assertEquals(
            "3:20",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + 3 * 3600L + 20 * 60L,
                windowSeconds = fiveHourWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "0:45",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + 45 * 60L,
                windowSeconds = fiveHourWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "4:05",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + 4 * 3600L + 5 * 60L,
                windowSeconds = fiveHourWindowSeconds,
                nowMillis = nowMs
            )
        )

        // Weekly: 4d12h -> "4:12", 1d5h -> "1:05", 6h -> "0:06", 20m (<1h) -> "0:01", expired -> "0:00"
        assertEquals(
            "4:12",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + (4 * 24 + 12) * 3600L,
                windowSeconds = weeklyWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "1:05",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + (1 * 24 + 5) * 3600L,
                windowSeconds = weeklyWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "0:06",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + 6 * 3600L,
                windowSeconds = weeklyWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "0:01",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec + 20 * 60L,
                windowSeconds = weeklyWindowSeconds,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "0:00",
            DisplayTextFormatter.formatCompactCountdown(
                resetAtSeconds = nowSec,
                windowSeconds = weeklyWindowSeconds,
                nowMillis = nowMs
            )
        )
    }

    @Test
    fun formatPlanOverlayAdaptsAcrossWidthTiersAndRespectsUrgentAndInfiniteMode() {
        val nowMs = 1_000_000L * 1_000L
        val nowSec = 1_000_000L
        val normalDual = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(85, nowSec + 3 * 3600L + 20 * 60L, fiveHourWindowSeconds),
            secondary = QuotaWindow(92, nowSec + (4 * 24 + 12) * 3600L, weeklyWindowSeconds)
        )

        // Wide (>= 125dp): full compressed dual format
        assertEquals(
            "85%/3:20 · 92%/4:12",
            DisplayTextFormatter.formatPlanOverlay(
                plan = normalDual,
                contentWidthDp = 150,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false,
                nowMillis = nowMs
            )
        )
        // Medium (85..124dp): keeps primary countdown + secondary percent
        assertEquals(
            "85%/3:20 · 92%",
            DisplayTextFormatter.formatPlanOverlay(
                plan = normalDual,
                contentWidthDp = 100,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false,
                nowMillis = nowMs
            )
        )
        // Qualifier deducts 44dp: 120dp - 44dp = 76dp -> falls into narrow (< 85dp) tier!
        assertEquals(
            "85%·92%",
            DisplayTextFormatter.formatPlanOverlay(
                plan = normalDual,
                contentWidthDp = 120,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = true,
                nowMillis = nowMs
            )
        )
        assertFalse(
            DisplayTextFormatter.planOverlayShowsCountdown(
                plan = normalDual,
                contentWidthDp = 120,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = true
            )
        )

        // Urgent (<= 15%) in narrow (< 85dp) shows the urgent window with countdown
        val urgentPrimary = normalDual.copy(
            primary = QuotaWindow(0, nowSec + 1 * 3600L + 12 * 60L, fiveHourWindowSeconds)
        )
        assertEquals(
            "0%/1:12",
            DisplayTextFormatter.formatPlanOverlay(
                plan = urgentPrimary,
                contentWidthDp = 72,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false,
                nowMillis = nowMs
            )
        )
        assertTrue(
            DisplayTextFormatter.planOverlayShowsCountdown(
                plan = urgentPrimary,
                contentWidthDp = 72,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false
            )
        )

        // Urgent secondary in medium tier prioritizes secondary countdown
        val urgentSecondary = normalDual.copy(
            secondary = QuotaWindow(10, nowSec + (1 * 24 + 5) * 3600L, weeklyWindowSeconds)
        )
        assertEquals(
            "85% · 10%/1:05",
            DisplayTextFormatter.formatPlanOverlay(
                plan = urgentSecondary,
                contentWidthDp = 100,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false,
                nowMillis = nowMs
            )
        )

        // INFINITE_MARQUEE always uses full compressed dual format regardless of width
        assertEquals(
            "85%/3:20 · 92%/4:12",
            DisplayTextFormatter.formatPlanOverlay(
                plan = normalDual,
                contentWidthDp = 72,
                overflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE,
                hasAccountQualifier = true,
                nowMillis = nowMs
            )
        )
        assertTrue(
            DisplayTextFormatter.planOverlayShowsCountdown(
                plan = normalDual,
                contentWidthDp = 72,
                overflowMode = OverlayTextOverflowMode.INFINITE_MARQUEE,
                hasAccountQualifier = true
            )
        )

        // Single window checks ultra-narrow threshold (56dp)
        val singleWindow = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(80, nowSec + 2 * 3600L, fiveHourWindowSeconds),
            secondary = null
        )
        assertEquals(
            "80%",
            DisplayTextFormatter.formatPlanOverlay(
                plan = singleWindow,
                contentWidthDp = 80,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = true,
                nowMillis = nowMs
            )
        )
        assertEquals(
            "80%/2:00",
            DisplayTextFormatter.formatPlanOverlay(
                plan = singleWindow,
                contentWidthDp = 80,
                overflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
                hasAccountQualifier = false,
                nowMillis = nowMs
            )
        )
    }
}
