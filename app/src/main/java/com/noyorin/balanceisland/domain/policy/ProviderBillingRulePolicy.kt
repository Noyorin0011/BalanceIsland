package com.noyorin.balanceisland.domain.policy

import com.noyorin.balanceisland.data.Provider
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

enum class BillingPeriodPhase {
    PEAK,
    OFF_PEAK
}

data class BillingPeriodStatus(
    val phase: BillingPeriodPhase,
    val remainingMillis: Long
)

/**
 * Evaluates time-based peak / off-peak billing windows for providers with published schedules
 * and formats live countdowns.
 */
object ProviderBillingRulePolicy {
    private const val PEAK_START_UTC_MILLIS = 30L * 60_000L // 00:30 UTC (08:30 UTC+8)
    private const val OFF_PEAK_START_UTC_MILLIS = (16L * 60L + 30L) * 60_000L // 16:30 UTC (00:30 UTC+8)
    private const val DAY_MILLIS = 86_400_000L

    fun evaluate(provider: Provider, nowEpochMillis: Long): BillingPeriodStatus? {
        if (provider != Provider.DEEPSEEK) return null
        val localTime = Instant.ofEpochMilli(nowEpochMillis).atZone(ZoneOffset.UTC).toLocalTime()
        val millisOfDay = localTime.toNanoOfDay() / 1_000_000L
        return if (millisOfDay in PEAK_START_UTC_MILLIS until OFF_PEAK_START_UTC_MILLIS) {
            BillingPeriodStatus(
                phase = BillingPeriodPhase.PEAK,
                remainingMillis = OFF_PEAK_START_UTC_MILLIS - millisOfDay
            )
        } else {
            val remaining = if (millisOfDay < PEAK_START_UTC_MILLIS) {
                PEAK_START_UTC_MILLIS - millisOfDay
            } else {
                DAY_MILLIS - millisOfDay + PEAK_START_UTC_MILLIS
            }
            BillingPeriodStatus(
                phase = BillingPeriodPhase.OFF_PEAK,
                remainingMillis = remaining
            )
        }
    }

    fun formatCountdown(remainingMillis: Long): String {
        val totalSeconds = remainingMillis.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}
