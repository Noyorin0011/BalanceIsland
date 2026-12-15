package com.noyorin.balanceisland.data

import android.content.Context
import androidx.core.content.edit
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.domain.policy.RefreshBackoffPolicy
import com.noyorin.balanceisland.domain.policy.RefreshScheduleState

/** Persists per-account refresh timing and rate-limit backoff across process restarts. */
class RefreshScheduleStore(
    context: Context,
    private val clock: AppClock = SystemAppClock
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun shouldAttempt(
        credentialId: String,
        force: Boolean,
        now: Long = clock.nowEpochMillis()
    ): Boolean = RefreshBackoffPolicy.shouldAttempt(readState(credentialId), force, now)

    fun isRateLimited(credentialId: String, now: Long = clock.nowEpochMillis()): Boolean =
        RefreshBackoffPolicy.isRateLimited(readState(credentialId), now)

    fun rateLimitUntil(credentialId: String): Long =
        prefs.getLong(rateLimitUntilKey(credentialId), 0L)

    fun markAttempt(credentialId: String, now: Long = clock.nowEpochMillis()) {
        prefs.edit { putLong(lastAttemptKey(credentialId), now) }
    }

    fun recordSuccess(
        credentialId: String,
        intervalMinutes: Int,
        now: Long = clock.nowEpochMillis()
    ) {
        val next = RefreshBackoffPolicy.onSuccess(readState(credentialId), intervalMinutes, now)
        prefs.edit {
            putLong(nextScheduledKey(credentialId), next.nextScheduledAtMillis)
            remove(rateLimitUntilKey(credentialId))
            remove(backoffLevelKey(credentialId))
        }
    }

    fun recordFailure(
        credentialId: String,
        intervalMinutes: Int,
        now: Long = clock.nowEpochMillis()
    ) {
        val next = RefreshBackoffPolicy.onFailure(readState(credentialId), intervalMinutes, now)
        prefs.edit { putLong(nextScheduledKey(credentialId), next.nextScheduledAtMillis) }
    }

    fun recordRateLimit(
        credentialId: String,
        intervalMinutes: Int,
        retryAfterMillis: Long?,
        now: Long = clock.nowEpochMillis()
    ): Long {
        val next = RefreshBackoffPolicy.onRateLimit(
            state = readState(credentialId),
            intervalMinutes = intervalMinutes,
            retryAfterMillis = retryAfterMillis,
            nowMillis = now
        )
        prefs.edit {
            putInt(backoffLevelKey(credentialId), next.backoffLevel)
            putLong(rateLimitUntilKey(credentialId), next.rateLimitUntilMillis)
            putLong(nextScheduledKey(credentialId), next.nextScheduledAtMillis)
        }
        return next.rateLimitUntilMillis
    }

    fun remove(credentialId: String) {
        prefs.edit {
            remove(lastAttemptKey(credentialId))
            remove(nextScheduledKey(credentialId))
            remove(rateLimitUntilKey(credentialId))
            remove(backoffLevelKey(credentialId))
        }
    }

    private fun readState(credentialId: String) = RefreshScheduleState(
        lastAttemptAtMillis = prefs.getLong(lastAttemptKey(credentialId), 0L),
        nextScheduledAtMillis = prefs.getLong(nextScheduledKey(credentialId), 0L),
        rateLimitUntilMillis = prefs.getLong(rateLimitUntilKey(credentialId), 0L),
        backoffLevel = prefs.getInt(backoffLevelKey(credentialId), 0)
    )

    private fun lastAttemptKey(id: String) = "last_attempt_$id"
    private fun nextScheduledKey(id: String) = "next_scheduled_$id"
    private fun rateLimitUntilKey(id: String) = "rate_limit_until_$id"
    private fun backoffLevelKey(id: String) = "backoff_level_$id"

    companion object {
        private const val PREFS_NAME = "refresh_schedule"
    }
}
