package com.noyorin.balanceisland.domain.policy

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DailyUsageCalculatorTest {
    private val day1 = LocalDate.of(2026, 12, 14)
    private val day2 = LocalDate.of(2026, 12, 15)
    private val day4 = LocalDate.of(2026, 12, 17)

    @Test
    fun tracksSameDaySpendAndMiddayTopUps() {
        val s1 = DailyUsageCalculator.advance(previous = null, currentBalance = 100.0, today = day1)
        assertEquals(0.0, s1.usedToday, 0.001)

        val s2 = DailyUsageCalculator.advance(previous = s1, currentBalance = 85.0, today = day1)
        assertEquals(15.0, s2.usedToday, 0.001)

        // Top-up of +50 -> balance rises to 135, used today remains 15
        val s3 = DailyUsageCalculator.advance(previous = s2, currentBalance = 135.0, today = day1)
        assertEquals(15.0, s3.usedToday, 0.001)
        assertEquals(50.0, s3.observedTopUps, 0.001)

        // Further spend of 5 -> usedToday becomes 20
        val s4 = DailyUsageCalculator.advance(previous = s3, currentBalance = 130.0, today = day1)
        assertEquals(20.0, s4.usedToday, 0.001)
    }

    @Test
    fun carriesAcrossMidnightFromPreviousDayAndResetsAfterGap() {
        val endOfDay1 = DailyUsageState(
            date = day1,
            openingBalance = 100.0,
            lastBalance = 80.0,
            observedTopUps = 0.0,
            usedToday = 20.0
        )
        val firstOfDay2 = DailyUsageCalculator.advance(endOfDay1, currentBalance = 74.0, today = day2)
        assertEquals(80.0, firstOfDay2.openingBalance, 0.001)
        assertEquals(6.0, firstOfDay2.usedToday, 0.001)

        val afterMultiDayGap = DailyUsageCalculator.advance(endOfDay1, currentBalance = 40.0, today = day4)
        assertEquals(40.0, afterMultiDayGap.openingBalance, 0.001)
        assertEquals(0.0, afterMultiDayGap.usedToday, 0.001)
    }

    @Test
    fun maintainsHighWaterMarkPeakBalanceAcrossSpendTopUpsAndDays() {
        val s1 = DailyUsageCalculator.advance(previous = null, currentBalance = 20.09, today = day1)
        assertEquals(20.09, s1.peakBalance, 0.001)

        // Spending reduces current balance but keeps the high-water mark ceiling fixed
        val s2 = DailyUsageCalculator.advance(previous = s1, currentBalance = 20.03, today = day1)
        assertEquals(20.09, s2.peakBalance, 0.001)

        // Crossing midnight keeps the historical high-water mark
        val s3 = DailyUsageCalculator.advance(previous = s2, currentBalance = 18.50, today = day2)
        assertEquals(20.09, s3.peakBalance, 0.001)

        // Crossing a multi-day gap still preserves the previous peak if current balance is lower
        val s4 = DailyUsageCalculator.advance(previous = s3, currentBalance = 15.00, today = day4)
        assertEquals(20.09, s4.peakBalance, 0.001)

        // Top-up raising balance above the old peak updates the high-water mark ceiling
        val s5 = DailyUsageCalculator.advance(previous = s4, currentBalance = 50.00, today = day4)
        assertEquals(50.00, s5.peakBalance, 0.001)
    }
}
