package com.noyorin.balanceisland.domain.policy

import com.noyorin.balanceisland.data.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ProviderBillingRulePolicyTest {
    @Test
    fun evaluatesDeepSeekPeakWindowAndCountdown() {
        val peakMillis = Instant.parse("2026-12-15T15:47:00Z").toEpochMilli()
        val status = ProviderBillingRulePolicy.evaluate(Provider.DEEPSEEK, peakMillis)
        assertNotNull(status)
        assertEquals(BillingPeriodPhase.PEAK, status!!.phase)
        assertEquals("00:43:00", ProviderBillingRulePolicy.formatCountdown(status.remainingMillis))
    }

    @Test
    fun evaluatesDeepSeekOffPeakAcrossMidnightAndBeforeMorningCutoff() {
        val nightMillis = Instant.parse("2026-12-15T17:00:00Z").toEpochMilli()
        val nightStatus = ProviderBillingRulePolicy.evaluate(Provider.DEEPSEEK, nightMillis)
        assertNotNull(nightStatus)
        assertEquals(BillingPeriodPhase.OFF_PEAK, nightStatus!!.phase)
        assertEquals("07:30:00", ProviderBillingRulePolicy.formatCountdown(nightStatus.remainingMillis))

        val morningMillis = Instant.parse("2026-12-16T00:10:00Z").toEpochMilli()
        val morningStatus = ProviderBillingRulePolicy.evaluate(Provider.DEEPSEEK, morningMillis)
        assertNotNull(morningStatus)
        assertEquals(BillingPeriodPhase.OFF_PEAK, morningStatus!!.phase)
        assertEquals("00:20:00", ProviderBillingRulePolicy.formatCountdown(morningStatus.remainingMillis))
    }

    @Test
    fun returnsNullForProvidersWithoutPublishedTimeRule() {
        val nowMillis = Instant.parse("2026-12-15T15:47:00Z").toEpochMilli()
        assertNull(ProviderBillingRulePolicy.evaluate(Provider.OPENAI, nowMillis))
    }
}
