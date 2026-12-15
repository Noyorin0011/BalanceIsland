package com.noyorin.balanceisland.domain.policy

import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.AnomalyMode
import com.noyorin.balanceisland.data.BalanceAlertState
import kotlin.math.abs

enum class AlertReasonKind {
    BELOW_WARNING_LINE,
    NEAR_WARNING_LINE,
    DROPPED_BY_STEP
}

data class AlertReason(
    val kind: AlertReasonKind,
    val value: Double? = null
)

data class AnomalyChange(
    val previousAmount: Double,
    val delta: Double
)

data class BalanceAlertEvaluation(
    val nextState: BalanceAlertState,
    val reasons: List<AlertReason>,
    val anomaly: AnomalyChange?
)

object BalanceAlertPolicy {
    const val NEAR_LINE_MULTIPLIER = 1.5
    const val LEVEL_NORMAL = 0
    const val LEVEL_NEAR = 1
    const val LEVEL_CRITICAL = 2

    fun levelFor(amount: Double, warningLine: Double): Int = when {
        amount <= warningLine -> LEVEL_CRITICAL
        amount <= warningLine * NEAR_LINE_MULTIPLIER -> LEVEL_NEAR
        else -> LEVEL_NORMAL
    }

    fun evaluate(
        amount: Double,
        settings: AccountBalanceSettings,
        previous: BalanceAlertState?,
        nowMillis: Long
    ): BalanceAlertEvaluation {
        val level = levelFor(amount, settings.warningLine)
        val reasons = buildList {
            if (level > (previous?.lastLevel ?: LEVEL_NORMAL)) {
                if (level == LEVEL_CRITICAL) {
                    add(AlertReason(AlertReasonKind.BELOW_WARNING_LINE, settings.warningLine))
                } else {
                    add(AlertReason(AlertReasonKind.NEAR_WARNING_LINE))
                }
            }
            val reference = previous?.lastNotifiedAmount
            if (reference != null && amount <= reference - settings.dropStep) {
                add(AlertReason(AlertReasonKind.DROPPED_BY_STEP, reference - amount))
            }
        }

        val reference = previous?.lastNotifiedAmount
        val anomaly = detectAnomaly(settings, previous, amount, nowMillis)
        val shouldResetReference = reference == null || amount > reference
        val shouldNotify = reasons.isNotEmpty()
        val nextState = BalanceAlertState(
            lastNotifiedAmount = if (shouldNotify || shouldResetReference) amount else reference,
            lastLevel = level,
            lastSeenAmount = amount,
            lastAnomalyAtEpochMillis = if (anomaly != null) nowMillis else previous?.lastAnomalyAtEpochMillis
        )
        return BalanceAlertEvaluation(
            nextState = nextState,
            reasons = reasons,
            anomaly = anomaly
        )
    }

    private fun detectAnomaly(
        settings: AccountBalanceSettings,
        previous: BalanceAlertState?,
        amount: Double,
        nowMillis: Long
    ): AnomalyChange? {
        if (!settings.anomalyEnabled) return null
        val lastSeen = previous?.lastSeenAmount ?: return null
        val delta = amount - lastSeen
        if (delta == 0.0) return null
        val overAbsolute = abs(delta) >= settings.anomalyThreshold
        val overPercent = if (lastSeen > 0.0) {
            abs(delta) >= lastSeen * settings.anomalyPercentThreshold / 100.0
        } else {
            overAbsolute
        }
        val exceedsThreshold = when (settings.anomalyMode) {
            AnomalyMode.ABSOLUTE -> overAbsolute
            AnomalyMode.PERCENT -> overPercent
            AnomalyMode.BOTH -> overAbsolute || overPercent
        }
        if (!exceedsThreshold) return null
        val cooldownMs = settings.anomalyCooldownMinutes * 60_000L
        val inCooldown = previous.lastAnomalyAtEpochMillis?.let {
            val elapsed = nowMillis - it
            elapsed in 0 until cooldownMs
        } ?: false
        return if (inCooldown) null else AnomalyChange(previousAmount = lastSeen, delta = delta)
    }
}
