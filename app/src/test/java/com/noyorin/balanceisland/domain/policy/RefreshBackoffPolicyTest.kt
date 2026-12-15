package com.noyorin.balanceisland.domain.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshBackoffPolicyTest {
    @Test
    fun enforcesForceSpacingAndScheduledIntervals() {
        val initial = RefreshScheduleState(lastAttemptAtMillis = 100_000L, nextScheduledAtMillis = 200_000L)
        assertFalse(RefreshBackoffPolicy.shouldAttempt(initial, force = true, nowMillis = 110_000L))
        assertTrue(RefreshBackoffPolicy.shouldAttempt(initial, force = true, nowMillis = 130_000L))
        assertFalse(RefreshBackoffPolicy.shouldAttempt(initial, force = false, nowMillis = 199_999L))
        assertTrue(RefreshBackoffPolicy.shouldAttempt(initial, force = false, nowMillis = 200_000L))
    }

    @Test
    fun rateLimitUsesRetryAfterAndExponentialBackoffCappedAt24Hours() {
        val now = 1_000_000L
        val first = RefreshBackoffPolicy.onRateLimit(
            state = RefreshScheduleState(),
            intervalMinutes = 5,
            retryAfterMillis = null,
            nowMillis = now
        )
        // level 1 -> 5m * 2 = 10m
        assertEquals(now + 10 * 60_000L, first.rateLimitUntilMillis)
        assertTrue(RefreshBackoffPolicy.isRateLimited(first, now + 60_000L))
        assertFalse(RefreshBackoffPolicy.shouldAttempt(first, force = true, nowMillis = now + 60_000L))

        val withHeader = RefreshBackoffPolicy.onRateLimit(
            state = first,
            intervalMinutes = 5,
            retryAfterMillis = 2 * 60 * 60_000L,
            nowMillis = now
        )
        assertEquals(now + 2 * 60 * 60_000L, withHeader.rateLimitUntilMillis)

        var capped = withHeader
        repeat(10) {
            capped = RefreshBackoffPolicy.onRateLimit(capped, intervalMinutes = 60, retryAfterMillis = null, nowMillis = now)
        }
        assertEquals(now + RefreshBackoffPolicy.MAX_RATE_LIMIT_BACKOFF_MS, capped.rateLimitUntilMillis)

        val cleared = RefreshBackoffPolicy.onSuccess(capped, intervalMinutes = 5, nowMillis = now)
        assertEquals(0L, cleared.rateLimitUntilMillis)
        assertEquals(0, cleared.backoffLevel)
    }

    @Test
    fun parsesNumericAndHttpDateRetryAfter() {
        assertEquals(45_000L, RefreshBackoffPolicy.parseRetryAfterMillis("45", 0L))
        assertEquals(
            120_000L,
            RefreshBackoffPolicy.parseRetryAfterMillis("Wed, 21 Oct 2015 07:28:00 GMT", 1445412360000L)
        )
    }
}
