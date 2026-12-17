package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusBarGaugePolicyTest {

    @Test
    fun resolvesDualArcForPlanQuotaWithTwoWindowsAndUnwrapsRateLimited() {
        val codex = planSnapshot(
            primary = QuotaWindow(85, 2_000L, 18_000L),
            secondary = QuotaWindow(62, 50_000L, 604_800L)
        )
        assertEquals(
            StatusBarGaugeSpec.DualArc(topPercent = 85, bottomPercent = 62),
            StatusBarGaugePolicy.resolve(listOf(balanceSnapshot(10.0), codex))
        )

        val wrapped = codex.copy(
            detail = SnapshotDetail.RateLimited(
                retryAtEpochMillis = 9_999L,
                previousDetail = codex.detail
            )
        )
        assertEquals(
            StatusBarGaugeSpec.DualArc(topPercent = 85, bottomPercent = 62),
            StatusBarGaugePolicy.resolve(listOf(wrapped))
        )
    }

    @Test
    fun resolvesSingleRingForSingleWindowBudgetAndBalance() {
        val singlePlan = planSnapshot(
            primary = QuotaWindow(40, 2_000L, 18_000L),
            secondary = null
        )
        assertEquals(
            StatusBarGaugeSpec.SingleRing(40),
            StatusBarGaugePolicy.resolve(listOf(singlePlan))
        )

        val budget = balanceSnapshot(balance = 15.0).copy(
            detail = SnapshotDetail.Budget(spent = 35.0, limit = 50.0)
        )
        assertEquals(
            StatusBarGaugeSpec.SingleRing(30),
            StatusBarGaugePolicy.resolve(listOf(budget))
        )

        val peakBalance = balanceSnapshot(balance = 25.0, peak = 100.0)
        assertEquals(
            StatusBarGaugeSpec.SingleRing(25),
            StatusBarGaugePolicy.resolve(listOf(peakBalance))
        )

        val warningFallback = balanceSnapshot(balance = 12.0, peak = null)
        assertEquals(
            StatusBarGaugeSpec.SingleRing(30),
            StatusBarGaugePolicy.resolve(listOf(warningFallback)) { id ->
                if (id == warningFallback.credentialId) {
                    AccountBalanceSettings(credentialId = id, warningLine = 20.0)
                } else {
                    null
                }
            }
        )
    }

    @Test
    fun resolvesNeutralWhenEmptyOrNoPercentageBasisExists() {
        assertEquals(StatusBarGaugeSpec.Neutral, StatusBarGaugePolicy.resolve(emptyList()))
        assertEquals(
            StatusBarGaugeSpec.Neutral,
            StatusBarGaugePolicy.resolve(listOf(balanceSnapshot(balance = 50.0, peak = null)))
        )
        assertEquals(
            StatusBarGaugeSpec.Neutral,
            StatusBarGaugePolicy.resolve(
                listOf(balanceSnapshot(balance = null).copy(detail = SnapshotDetail.KeyValid))
            )
        )
    }

    private fun planSnapshot(primary: QuotaWindow?, secondary: QuotaWindow?) = BalanceSnapshot(
        provider = Provider.CHATGPT_CODEX,
        credentialId = "codex-1",
        accountLabel = "Codex",
        keySuffix = "1111",
        detail = SnapshotDetail.PlanQuota(planType = "plus", primary = primary, secondary = secondary),
        balanceAmount = null,
        currencyCode = "",
        isManualBalance = false,
        status = SnapshotStatus.OK,
        updatedAtEpochMillis = 1_000L
    )

    private fun balanceSnapshot(balance: Double?, peak: Double? = null) = BalanceSnapshot(
        provider = Provider.DEEPSEEK,
        credentialId = "ds-1",
        accountLabel = "Main",
        keySuffix = "2222",
        detail = SnapshotDetail.Balance(),
        balanceAmount = balance,
        currencyCode = "CNY",
        isManualBalance = false,
        status = SnapshotStatus.OK,
        updatedAtEpochMillis = 1_000L,
        balancePeakAmount = peak
    )
}
