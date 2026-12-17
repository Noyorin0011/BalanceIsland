package com.noyorin.balanceisland.service

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.core.content.edit
import com.noyorin.balanceisland.quicksettings.BalanceQuickSettingsTileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ServiceRuntimeState(
    val autoRestartEnabled: Boolean = false,
    val desiredRunning: Boolean = false,
    val serviceRunning: Boolean = false,
    val dragRepositionEnabled: Boolean = false
) {
    val isOverlayActive: Boolean
        get() = serviceRunning || desiredRunning
}

/** Persists user intent separately from the service process' current state. */
class ServiceRuntimePreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    @Volatile
    private var dragRepositionEnabled: Boolean = false
    private val _runtimeFlow by lazy { MutableStateFlow(readState()) }
    val runtimeFlow: StateFlow<ServiceRuntimeState> get() = _runtimeFlow.asStateFlow()

    fun autoRestartEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_RESTART, false)

    // Synchronous commit=true is intentional so process death cannot lose restart intent.
    fun setAutoRestartEnabled(enabled: Boolean) {
        prefs.edit(commit = true) { putBoolean(KEY_AUTO_RESTART, enabled) }
        emitAndNotifyTile()
    }

    fun desiredRunning(): Boolean = prefs.getBoolean(KEY_DESIRED_RUNNING, false)

    // Synchronous commit=true is intentional so process death cannot lose user run intent.
    fun setDesiredRunning(running: Boolean) {
        prefs.edit(commit = true) { putBoolean(KEY_DESIRED_RUNNING, running) }
        emitAndNotifyTile()
    }

    fun serviceRunning(): Boolean = prefs.getBoolean(KEY_SERVICE_RUNNING, false)

    fun setServiceRunning(running: Boolean) {
        if (!running) {
            dragRepositionEnabled = false
        }
        prefs.edit { putBoolean(KEY_SERVICE_RUNNING, running) }
        emitAndNotifyTile()
    }

    fun setDragRepositionEnabled(enabled: Boolean) {
        if (dragRepositionEnabled == enabled) return
        dragRepositionEnabled = enabled
        _runtimeFlow.value = readState()
    }

    /** Clears both persisted flags when the user explicitly stops the overlay. */
    fun clearRunningState() {
        dragRepositionEnabled = false
        prefs.edit(commit = true) {
            putBoolean(KEY_DESIRED_RUNNING, false)
            putBoolean(KEY_SERVICE_RUNNING, false)
        }
        emitAndNotifyTile()
    }

    private fun readState(): ServiceRuntimeState = ServiceRuntimeState(
        autoRestartEnabled = autoRestartEnabled(),
        desiredRunning = desiredRunning(),
        serviceRunning = serviceRunning(),
        dragRepositionEnabled = dragRepositionEnabled
    )

    private fun emitAndNotifyTile() {
        _runtimeFlow.value = readState()
        runCatching {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, BalanceQuickSettingsTileService::class.java)
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "service_runtime"
        private const val KEY_AUTO_RESTART = "auto_restart_enabled"
        private const val KEY_DESIRED_RUNNING = "desired_running"
        private const val KEY_SERVICE_RUNNING = "service_running"
    }
}
