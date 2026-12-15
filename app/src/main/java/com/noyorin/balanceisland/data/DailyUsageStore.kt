package com.noyorin.balanceisland.data

import android.content.Context
import androidx.core.content.edit
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.domain.policy.DailyUsageCalculator
import com.noyorin.balanceisland.domain.policy.DailyUsageState
import org.json.JSONObject
import java.time.LocalDate

/**
 * Estimates daily spend for providers that expose balance but no usage-report API.
 * The day's earliest known balance is persisted across process death; observed top-ups are offset.
 */
class DailyUsageStore(
    context: Context,
    private val clock: AppClock = SystemAppClock
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun record(credentialId: String, currentBalance: Double): Double =
        recordState(credentialId, currentBalance).usedToday

    fun recordState(credentialId: String, currentBalance: Double): DailyUsageState {
        val today = clock.currentLocalDate()
        val key = keyFor(credentialId)
        val previous = prefs.getString(key, null)?.let { raw ->
            runCatching { decodeState(JSONObject(raw)) }.getOrNull()
        }
        val next = DailyUsageCalculator.advance(
            previous = previous,
            currentBalance = currentBalance,
            today = today
        )
        prefs.edit {
            putString(
                key,
                JSONObject()
                    .put("date", next.date.toString())
                    .put("openingBalance", next.openingBalance)
                    .put("lastBalance", next.lastBalance)
                    .put("observedTopUps", next.observedTopUps)
                    .put("usedToday", next.usedToday)
                    .put("peakBalance", next.peakBalance)
                    .toString()
            )
        }
        return next
    }

    fun peekPeakBalance(credentialId: String): Double? {
        val raw = prefs.getString(keyFor(credentialId), null) ?: return null
        return runCatching { decodeState(JSONObject(raw))?.peakBalance }.getOrNull()
    }

    fun remove(credentialId: String) {
        prefs.edit { remove(keyFor(credentialId)) }
    }

    private fun decodeState(json: JSONObject): DailyUsageState? {
        val date = json.optString("date")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return null
        val lastBalance = if (json.has("lastBalance") && !json.isNull("lastBalance")) {
            json.optDouble("lastBalance").takeIf(Double::isFinite)
        } else {
            null
        } ?: return null
        val usedToday = json.optDouble("usedToday", 0.0).takeIf(Double::isFinite) ?: 0.0
        val openingBalance = json.optDouble("openingBalance", Double.NaN)
            .takeUnless(Double::isNaN)
            ?: (lastBalance + usedToday)
        val observedTopUps = json.optDouble("observedTopUps", 0.0).takeIf(Double::isFinite) ?: 0.0
        val peakBalance = if (json.has("peakBalance") && !json.isNull("peakBalance")) {
            json.optDouble("peakBalance").takeIf(Double::isFinite)?.coerceAtLeast(0.0)
        } else {
            null
        } ?: maxOf(openingBalance + observedTopUps, lastBalance).coerceAtLeast(0.0)
        return DailyUsageState(
            date = date,
            openingBalance = openingBalance,
            lastBalance = lastBalance,
            observedTopUps = observedTopUps,
            usedToday = usedToday,
            peakBalance = peakBalance
        )
    }

    private fun keyFor(credentialId: String) = "daily_$credentialId"

    companion object {
        private const val PREFS_NAME = "daily_usage_tracking"
    }
}
