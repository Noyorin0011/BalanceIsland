package com.noyorin.balanceisland.worker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.noyorin.balanceisland.BalanceIslandApplication
import com.noyorin.balanceisland.service.RefreshPowerPolicy

class BalanceRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as BalanceIslandApplication
        val config = app.container.displayPreferences.currentConfig()
        val isInteractive = app.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let(cm::getNetworkCapabilities)
        val isUnmeteredOrWifi = caps != null && (
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            )
        if (
            !RefreshPowerPolicy.shouldRunAutoRefresh(
                force = false,
                screenInteractive = isInteractive,
                screenOffMode = config.screenOffRefreshMode,
                wifiOnly = config.wifiOnlyAutoRefresh,
                isUnmeteredOrWifi = isUnmeteredOrWifi
            )
        ) {
            return Result.success()
        }
        app.container.balanceRepository.refreshAll()
        return Result.success()
    }
}
