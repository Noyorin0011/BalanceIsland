package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OverlayChangeTrackerTest {
    private var elapsedMs = 1_000L
    private val clock = object : AppClock {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun currentLocalDate(): LocalDate = LocalDate.of(2026, 12, 14)
    }

    @Test
    fun establishesBaselineThenDetectsBalanceAndQuotaChanges() {
        val tracker = OverlayChangeTracker(clock)
        val ds = BalanceSnapshot(
            provider = Provider.DEEPSEEK,
            credentialId = "ds1",
            accountLabel = "Main",
            keySuffix = "1111",
            detail = SnapshotDetail.Balance(),
            balanceAmount = 50.0,
            currencyCode = "CNY",
            isManualBalance = false,
            status = SnapshotStatus.OK,
            updatedAtEpochMillis = 100L
        )
        val codex = BalanceSnapshot(
            provider = Provider.CHATGPT_CODEX,
            credentialId = "cx1",
            accountLabel = "Codex",
            keySuffix = "9999",
            detail = SnapshotDetail.PlanQuota("plus", QuotaWindow(90, 2000L, 18000L), null),
            balanceAmount = null,
            currencyCode = "",
            isManualBalance = false,
            status = SnapshotStatus.OK,
            updatedAtEpochMillis = 100L
        )

        // First observation establishes baseline only
        assertTrue(tracker.observe(listOf(ds, codex)).isEmpty())

        // No change -> empty
        elapsedMs = 5_000L
        assertTrue(tracker.observe(listOf(ds, codex)).isEmpty())
        assertEquals(1_000L, tracker.lastChangeElapsedMillis)

        // Both balance and plan quota drop
        elapsedMs = 10_000L
        val changes = tracker.observe(
            listOf(
                ds.copy(balanceAmount = 48.5),
                codex.copy(
                    detail = SnapshotDetail.PlanQuota("plus", QuotaWindow(82, 2000L, 18000L), null)
                )
            )
        )
        assertEquals(2, changes.size)
        assertEquals("¥50.00", changes[0].previousDisplay)
        assertEquals("¥48.50", changes[0].currentDisplay)
        assertEquals("90%", changes[1].previousDisplay)
        assertEquals("82%", changes[1].currentDisplay)
        assertEquals(10_000L, tracker.lastChangeElapsedMillis)

        // Reset baseline swallows next observation as fresh baseline
        elapsedMs = 20_000L
        tracker.resetBaseline()
        assertTrue(tracker.observe(listOf(ds)).isEmpty())
        assertEquals(20_000L, tracker.lastChangeElapsedMillis)
    }
}
