package com.noyorin.balanceisland.domain.policy

import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.AnomalyMode
import com.noyorin.balanceisland.data.BalanceAlertState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BalanceAlertPolicyTest {
    @Test
    fun triggersNearCriticalAndDropAlertsAndResetsReferenceOnRecharge() {
        val settings = AccountBalanceSettings(
            credentialId = "c1",
            warningLine = 20.0,
            dropStep = 5.0
        )

        val normal = BalanceAlertPolicy.evaluate(50.0, settings, previous = null, nowMillis = 1_000L)
        assertEquals(emptyList<AlertReason>(), normal.reasons)
        assertEquals(50.0, normal.nextState.lastNotifiedAmount!!, 0.001)

        // Drop to 29 (<= 20 * 1.5 = 30) and dropped by 21 (>= 5)
        val near = BalanceAlertPolicy.evaluate(29.0, settings, normal.nextState, nowMillis = 2_000L)
        assertEquals(
            listOf(AlertReasonKind.NEAR_WARNING_LINE, AlertReasonKind.DROPPED_BY_STEP),
            near.reasons.map { it.kind }
        )

        // Drop to 18 (<= 20)
        val critical = BalanceAlertPolicy.evaluate(18.0, settings, near.nextState, nowMillis = 3_000L)
        assertEquals(
            listOf(AlertReasonKind.BELOW_WARNING_LINE, AlertReasonKind.DROPPED_BY_STEP),
            critical.reasons.map { it.kind }
        )

        // Recharge to 100 resets reference silently
        val recharged = BalanceAlertPolicy.evaluate(100.0, settings, critical.nextState, nowMillis = 4_000L)
        assertEquals(emptyList<AlertReason>(), recharged.reasons)
        assertEquals(100.0, recharged.nextState.lastNotifiedAmount!!, 0.001)
    }

    @Test
    fun anomalyDetectionRespectsModesAndCooldown() {
        val settings = AccountBalanceSettings(
            credentialId = "c1",
            anomalyEnabled = true,
            anomalyThreshold = 50.0,
            anomalyPercentThreshold = 20.0,
            anomalyMode = AnomalyMode.PERCENT,
            anomalyCooldownMinutes = 60
        )
        val previous = BalanceAlertState(
            lastNotifiedAmount = 100.0,
            lastLevel = 0,
            lastSeenAmount = 100.0,
            lastAnomalyAtEpochMillis = 1_000_000L
        )

        // Within 60 min cooldown -> suppressed even for 50% drop
        val suppressed = BalanceAlertPolicy.evaluate(50.0, settings, previous, nowMillis = 1_000_000L + 30 * 60_000L)
        assertNull(suppressed.anomaly)

        // After cooldown -> 25% spike triggers PERCENT mode
        val triggered = BalanceAlertPolicy.evaluate(
            62.5,
            settings,
            suppressed.nextState,
            nowMillis = 1_000_000L + 61 * 60_000L
        )
        assertNotNull(triggered.anomaly)
        assertEquals(12.5, triggered.anomaly!!.delta, 0.001)
    }
}
