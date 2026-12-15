package com.noyorin.balanceisland.core.clock

import android.os.SystemClock
import java.time.LocalDate

interface AppClock {
    fun nowEpochMillis(): Long
    fun elapsedRealtimeMillis(): Long
    fun currentLocalDate(): LocalDate
}

object SystemAppClock : AppClock {
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
    override fun currentLocalDate(): LocalDate = LocalDate.now()
}
