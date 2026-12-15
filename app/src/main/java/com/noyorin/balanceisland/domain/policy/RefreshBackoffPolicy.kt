package com.noyorin.balanceisland.domain.policy

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.pow

data class RefreshScheduleState(
    val lastAttemptAtMillis: Long = 0L,
    val nextScheduledAtMillis: Long = 0L,
    val rateLimitUntilMillis: Long = 0L,
    val backoffLevel: Int = 0
)

object RefreshBackoffPolicy {
    const val MIN_FORCE_SPACING_MS = 30_000L
    const val MIN_RATE_LIMIT_BACKOFF_MS = 60_000L
    const val MAX_RATE_LIMIT_BACKOFF_MS = 24L * 60L * 60_000L
    const val MAX_BACKOFF_LEVEL = 7

    fun shouldAttempt(
        state: RefreshScheduleState,
        force: Boolean,
        nowMillis: Long
    ): Boolean {
        if (state.rateLimitUntilMillis > nowMillis) return false
        if (force) return nowMillis - state.lastAttemptAtMillis >= MIN_FORCE_SPACING_MS
        return nowMillis >= state.nextScheduledAtMillis
    }

    fun isRateLimited(state: RefreshScheduleState, nowMillis: Long): Boolean =
        state.rateLimitUntilMillis > nowMillis

    fun onSuccess(
        state: RefreshScheduleState,
        intervalMinutes: Int,
        nowMillis: Long
    ): RefreshScheduleState = state.copy(
        nextScheduledAtMillis = nowMillis + intervalMinutes * 60_000L,
        rateLimitUntilMillis = 0L,
        backoffLevel = 0
    )

    fun onFailure(
        state: RefreshScheduleState,
        intervalMinutes: Int,
        nowMillis: Long
    ): RefreshScheduleState = state.copy(
        nextScheduledAtMillis = nowMillis + intervalMinutes * 60_000L
    )

    fun onRateLimit(
        state: RefreshScheduleState,
        intervalMinutes: Int,
        retryAfterMillis: Long?,
        nowMillis: Long
    ): RefreshScheduleState {
        val nextLevel = (state.backoffLevel + 1).coerceAtMost(MAX_BACKOFF_LEVEL)
        val exponentialDelay = (
            intervalMinutes * 60_000L * 2.0.pow(nextLevel.toDouble())
            ).toLong()
        val delay = maxOf(
            MIN_RATE_LIMIT_BACKOFF_MS,
            retryAfterMillis ?: 0L,
            exponentialDelay
        ).coerceAtMost(MAX_RATE_LIMIT_BACKOFF_MS)
        val retryAt = nowMillis + delay
        return state.copy(
            backoffLevel = nextLevel,
            rateLimitUntilMillis = retryAt,
            nextScheduledAtMillis = retryAt
        )
    }

    fun parseRetryAfterMillis(headerValue: String, nowMillis: Long): Long? {
        headerValue.trim().toLongOrNull()?.let { return it.coerceAtLeast(1L) * 1_000L }
        return runCatching {
            val retryAt = ZonedDateTime.parse(headerValue.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli()
            (retryAt - nowMillis).coerceAtLeast(1_000L)
        }.getOrNull()
    }
}
