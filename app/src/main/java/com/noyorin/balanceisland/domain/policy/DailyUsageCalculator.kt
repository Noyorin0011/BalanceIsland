package com.noyorin.balanceisland.domain.policy

import java.time.LocalDate

data class DailyUsageState(
    val date: LocalDate,
    val openingBalance: Double,
    val lastBalance: Double,
    val observedTopUps: Double,
    val usedToday: Double,
    val peakBalance: Double = maxOf(openingBalance + observedTopUps, lastBalance).coerceAtLeast(0.0)
)

object DailyUsageCalculator {
    fun advance(
        previous: DailyUsageState?,
        currentBalance: Double,
        today: LocalDate
    ): DailyUsageState {
        if (previous == null) {
            return DailyUsageState(
                date = today,
                openingBalance = currentBalance,
                lastBalance = currentBalance,
                observedTopUps = 0.0,
                usedToday = 0.0,
                peakBalance = currentBalance.coerceAtLeast(0.0)
            )
        }
        val sameDay = previous.date == today
        val mayCarryAcrossMidnight = previous.date == today.minusDays(1)
        val openingBalance = when {
            sameDay -> previous.openingBalance
            mayCarryAcrossMidnight -> previous.lastBalance
            else -> currentBalance
        }
        val topUpsBefore = if (sameDay) previous.observedTopUps else 0.0
        val observedTopUp = if (sameDay || mayCarryAcrossMidnight) {
            (currentBalance - previous.lastBalance).coerceAtLeast(0.0)
        } else {
            0.0
        }
        val observedTopUps = topUpsBefore + observedTopUp
        val usedToday = (openingBalance + observedTopUps - currentBalance).coerceAtLeast(0.0)
        val peakBalance = maxOf(previous.peakBalance, currentBalance).coerceAtLeast(0.0)
        return DailyUsageState(
            date = today,
            openingBalance = openingBalance,
            lastBalance = currentBalance,
            observedTopUps = observedTopUps,
            usedToday = usedToday,
            peakBalance = peakBalance
        )
    }
}
