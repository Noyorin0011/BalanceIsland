package com.noyorin.balanceisland.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.noyorin.balanceisland.BalanceIslandApplication

class BalanceRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as BalanceIslandApplication
        app.container.balanceRepository.refreshAll()
        return Result.success()
    }
}
