package com.noyorin.balanceisland.domain.plan

import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import org.junit.Assert.assertEquals
import org.junit.Test

class PlanUsagePolicyTest {
    @Test
    fun classifiesFiveHourAndWeeklyWindowsWithTolerance() {
        assertEquals(PlanWindowKind.FIVE_HOUR, PlanWindowClassifier.classify(4L * 3600L))
        assertEquals(PlanWindowKind.FIVE_HOUR, PlanWindowClassifier.classify(5L * 3600L))
        assertEquals(PlanWindowKind.FIVE_HOUR, PlanWindowClassifier.classify(6L * 3600L))

        assertEquals(PlanWindowKind.WEEKLY, PlanWindowClassifier.classify(6L * 86400L))
        assertEquals(PlanWindowKind.WEEKLY, PlanWindowClassifier.classify(7L * 86400L))
        assertEquals(PlanWindowKind.WEEKLY, PlanWindowClassifier.classify(8L * 86400L))

        assertEquals(PlanWindowKind.UNKNOWN, PlanWindowClassifier.classify(null))
        assertEquals(PlanWindowKind.UNKNOWN, PlanWindowClassifier.classify(3600L))
        assertEquals(PlanWindowKind.UNKNOWN, PlanWindowClassifier.classify(86400L))
    }

    @Test
    fun resetCountdownRoundsUpToTheNextMinute() {
        val nowMillis = 1_000_000L
        val resetAtSeconds = nowMillis / 1_000L + (2L * 86400L) + (3L * 3600L) + 61L
        assertEquals(
            ResetCountdown(days = 2L, hours = 3L, minutes = 2L),
            PlanCountdownCalculator.countdown(resetAtSeconds, nowMillis)
        )
    }

    @Test
    fun resetDetectorOnlyReportsConfirmedNewCycle() {
        val previous = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(8, resetAtEpochSeconds = 10_000L, windowSeconds = 7L * 86400L),
            secondary = null
        )
        val current = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(
                100,
                resetAtEpochSeconds = 10_000L + 7L * 86400L,
                windowSeconds = 7L * 86400L
            ),
            secondary = null
        )

        assertEquals(
            listOf(
                PlanResetEvent(
                    kind = PlanWindowKind.WEEKLY,
                    remainingPercent = 100,
                    resetAtSeconds = current.primary!!.resetAtEpochSeconds!!
                )
            ),
            PlanResetDetector.detect(previous, current, currentUpdatedAtMillis = 10_100_000L)
        )
    }

    @Test
    fun resetDetectorIgnoresInitialReadsFutureReschedulesAndClockJitter() {
        val current = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(100, resetAtEpochSeconds = 20_000L, windowSeconds = 7L * 86400L),
            secondary = null
        )
        assertEquals(emptyList<PlanResetEvent>(), PlanResetDetector.detect(null, current, 10_000_000L))

        val futurePrevious = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(50, resetAtEpochSeconds = 15_000L, windowSeconds = 7L * 86400L),
            secondary = null
        )
        assertEquals(emptyList<PlanResetEvent>(), PlanResetDetector.detect(futurePrevious, current, 10_000_000L))

        val duePrevious = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(50, resetAtEpochSeconds = 9_900L, windowSeconds = 7L * 86400L),
            secondary = null
        )
        val jittered = SnapshotDetail.PlanQuota(
            planType = "plus",
            primary = QuotaWindow(50, resetAtEpochSeconds = 10_200L, windowSeconds = 7L * 86400L),
            secondary = null
        )
        assertEquals(emptyList<PlanResetEvent>(), PlanResetDetector.detect(duePrevious, jittered, 10_000_000L))
    }
}
