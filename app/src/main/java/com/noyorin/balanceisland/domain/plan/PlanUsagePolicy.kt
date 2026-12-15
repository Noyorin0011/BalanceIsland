package com.noyorin.balanceisland.domain.plan

import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail

enum class PlanWindowKind {
    FIVE_HOUR,
    WEEKLY,
    UNKNOWN
}

data class PlanResetEvent(
    val kind: PlanWindowKind,
    val remainingPercent: Int?,
    val resetAtSeconds: Long
)

data class ResetCountdown(
    val days: Long,
    val hours: Long,
    val minutes: Long
)

object PlanWindowClassifier {
    private const val FOUR_HOURS_SECONDS = 4L * 60L * 60L
    private const val SIX_HOURS_SECONDS = 6L * 60L * 60L
    private const val SIX_DAYS_SECONDS = 6L * 24L * 60L * 60L
    private const val EIGHT_DAYS_SECONDS = 8L * 24L * 60L * 60L

    fun classify(windowSeconds: Long?): PlanWindowKind {
        if (windowSeconds == null) return PlanWindowKind.UNKNOWN
        return when (windowSeconds) {
            in FOUR_HOURS_SECONDS..SIX_HOURS_SECONDS -> PlanWindowKind.FIVE_HOUR
            in SIX_DAYS_SECONDS..EIGHT_DAYS_SECONDS -> PlanWindowKind.WEEKLY
            else -> PlanWindowKind.UNKNOWN
        }
    }
}

object PlanResetDetector {
    private const val DUE_TIME_GRACE_SECONDS = 60L
    private const val MIN_RESET_ADVANCE_SECONDS = 15L * 60L

    fun detect(
        previous: SnapshotDetail.PlanQuota?,
        current: SnapshotDetail.PlanQuota,
        currentUpdatedAtMillis: Long
    ): List<PlanResetEvent> {
        if (previous == null) return emptyList()
        return buildList {
            detectWindow(previous.primary, current.primary, currentUpdatedAtMillis)?.let(::add)
            detectWindow(previous.secondary, current.secondary, currentUpdatedAtMillis)?.let(::add)
        }
    }

    private fun detectWindow(
        previous: QuotaWindow?,
        current: QuotaWindow?,
        currentUpdatedAtMillis: Long
    ): PlanResetEvent? {
        val previousReset = previous?.resetAtEpochSeconds ?: return null
        val currentReset = current?.resetAtEpochSeconds ?: return null
        val readAtSeconds = currentUpdatedAtMillis / 1_000L
        if (previousReset > readAtSeconds + DUE_TIME_GRACE_SECONDS) return null
        if (currentReset - previousReset < MIN_RESET_ADVANCE_SECONDS) return null
        return PlanResetEvent(
            kind = PlanWindowClassifier.classify(current.windowSeconds),
            remainingPercent = current.remainingPercent,
            resetAtSeconds = currentReset
        )
    }
}

object PlanCountdownCalculator {
    private const val MINUTES_PER_HOUR = 60L
    private const val MINUTES_PER_DAY = 24L * MINUTES_PER_HOUR

    fun countdown(resetAtSeconds: Long, nowMillis: Long): ResetCountdown {
        val remainingMinutes = (
            (resetAtSeconds - nowMillis / 1_000L).coerceAtLeast(0L) + 59L
            ) / 60L
        return ResetCountdown(
            days = remainingMinutes / MINUTES_PER_DAY,
            hours = remainingMinutes % MINUTES_PER_DAY / MINUTES_PER_HOUR,
            minutes = remainingMinutes % MINUTES_PER_HOUR
        )
    }
}
