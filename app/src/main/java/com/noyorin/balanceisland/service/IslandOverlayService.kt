package com.noyorin.balanceisland.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.noyorin.balanceisland.BalanceIslandApplication
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.data.BalanceRepository
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.display.OverlayDisplayConfig
import com.noyorin.balanceisland.display.OverlayDisplayPreferences
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import com.noyorin.balanceisland.domain.overlay.OverlayRotationState
import com.noyorin.balanceisland.localization.AppLanguage
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A compact status-bar text overlay. It intentionally avoids the center cutout. */
class IslandOverlayService : Service() {
    private val container by lazy { (application as BalanceIslandApplication).container }
    private val repository: BalanceRepository get() = container.balanceRepository
    private val displayPreferences: OverlayDisplayPreferences get() = container.displayPreferences
    private val runtimePreferences: ServiceRuntimePreferences get() = container.runtimePreferences
    private val clock: AppClock get() = container.clock

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowController: OverlayWindowController
    private lateinit var notificationHelper: OverlayNotificationHelper
    private lateinit var changeTracker: OverlayChangeTracker

    private var rotationState = OverlayRotationState()
    private var refreshInProgress = false
    private var explicitStop = false
    private var refreshLoopJob: Job? = null
    private var lastConfig: OverlayDisplayConfig? = null
    private var lastLanguage: AppLanguage? = null
    private var latestSnapshots: List<BalanceSnapshot> = emptyList()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguagePreferences.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        runtimePreferences.setServiceRunning(true)
        notificationHelper = OverlayNotificationHelper(this)
        notificationHelper.createRunningChannel()
        startForeground(
            OverlayNotificationHelper.RUNNING_NOTIFICATION_ID,
            notificationHelper.buildForegroundNotification(displayPreferences.refreshIntervalMinutes())
        )

        if (!Settings.canDrawOverlays(this)) {
            runtimePreferences.setDesiredRunning(false)
            runtimePreferences.setServiceRunning(false)
            stopSelf()
            return
        }

        changeTracker = OverlayChangeTracker(clock)
        windowController = OverlayWindowController(
            context = this,
            onTap = ::showNextAccount,
            onLongPress = ::openSettings
        )
        windowController.ensureAttached(reveal = true, config = displayPreferences.currentConfig())

        observeStateFlows()
        startRotationLoop()
        startAutoHideLoop()
        refreshNow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val decision = OverlayServiceStartPolicy.decide(
            action = action,
            desiredRunning = runtimePreferences.desiredRunning()
        )
        if (action == ACTION_STOP) {
            explicitStop = true
            runtimePreferences.clearRunningState()
            cancelScheduledRestart(this)
        }
        if (decision.stopService) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (decision.ensureOverlayAttached && ::windowController.isInitialized) {
            if (decision.revealOverlay && ::changeTracker.isInitialized) {
                changeTracker.markActive()
            }
            windowController.ensureAttached(
                reveal = decision.revealOverlay,
                config = displayPreferences.currentConfig()
            )
            renderCurrent()
        }
        if (decision.refreshNow) {
            refreshNow()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        if (::windowController.isInitialized) {
            windowController.destroy()
        }
        runtimePreferences.setServiceRunning(false)
        if (!explicitStop &&
            runtimePreferences.autoRestartEnabled() &&
            runtimePreferences.desiredRunning()
        ) {
            scheduleRestart(this)
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (runtimePreferences.autoRestartEnabled() && runtimePreferences.desiredRunning()) {
            scheduleRestart(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::windowController.isInitialized) renderCurrent()
    }

    private fun observeStateFlows() {
        scope.launch {
            combine(
                repository.snapshotsFlow,
                displayPreferences.configFlow,
                AppLanguagePreferences.languageFlow
            ) { snapshots, config, language ->
                Triple(snapshots, config, language)
            }.collect { (snapshots, config, language) ->
                val configChanged = lastConfig != null && lastConfig != config
                val languageChanged = lastLanguage != null && lastLanguage != language
                lastConfig = config
                lastLanguage = language
                latestSnapshots = snapshots

                val visible = OverlayDisplayEngine.selectVisible(snapshots, config)
                if (configChanged) {
                    changeTracker.resetBaseline()
                    if (!config.autoHideEnabled) {
                        windowController.setVisible(true)
                    }
                } else {
                    val changes = changeTracker.observe(visible)
                    if (changes.isNotEmpty() && windowController.isHidden()) {
                        windowController.setVisible(true)
                        notificationHelper.notifySilentChanges(changes)
                    }
                }

                if (configChanged || languageChanged) {
                    startForeground(
                        OverlayNotificationHelper.RUNNING_NOTIFICATION_ID,
                        notificationHelper.buildForegroundNotification(config.refreshIntervalMinutes)
                    )
                    rescheduleRefreshLoop()
                }
                renderCurrent(snapshots, config, language)
            }
        }
    }

    private fun startRotationLoop() {
        scope.launch {
            while (isActive) {
                delay(ROTATE_INTERVAL_MS)
                val config = displayPreferences.currentConfig()
                val visible = OverlayDisplayEngine.selectVisible(latestSnapshots, config)
                rotationState = rotationState.advanceTick(visible, config.contentMode)
                renderCurrent(latestSnapshots, config, AppLanguagePreferences.languageFlow.value)
            }
        }
    }

    private fun startAutoHideLoop() {
        scope.launch {
            while (isActive) {
                delay(HIDE_CHECK_INTERVAL_MS)
                val config = displayPreferences.currentConfig()
                if (!config.autoHideEnabled) {
                    if (windowController.isHidden()) windowController.setVisible(true)
                } else {
                    val idleFor = clock.elapsedRealtimeMillis() - changeTracker.lastChangeElapsedMillis
                    val timeout = config.autoHideMinutes * 60_000L
                    if (!windowController.isHidden() && idleFor >= timeout) {
                        windowController.setVisible(false)
                    }
                }
            }
        }
    }

    private fun rescheduleRefreshLoop() {
        refreshLoopJob?.cancel()
        refreshLoopJob = scope.launch {
            while (isActive) {
                val delayMinutes = repository.schedulerHeartbeatMinutes(
                    displayPreferences.refreshIntervalMinutes()
                )
                delay(delayMinutes * 60_000L)
                refreshNow()
            }
        }
    }

    private fun refreshNow() {
        if (refreshInProgress) return
        refreshInProgress = true
        scope.launch {
            try {
                repository.refreshAll()
            } finally {
                refreshInProgress = false
                rescheduleRefreshLoop()
            }
        }
    }

    private fun showNextAccount() {
        val config = displayPreferences.currentConfig()
        val count = OverlayDisplayEngine.selectVisible(latestSnapshots, config).size
        rotationState = rotationState.advanceManual(count)
        renderCurrent(latestSnapshots, config, AppLanguagePreferences.languageFlow.value)
    }

    private fun renderCurrent(
        snapshots: List<BalanceSnapshot> = latestSnapshots,
        config: OverlayDisplayConfig = displayPreferences.currentConfig(),
        language: AppLanguage = AppLanguagePreferences.languageFlow.value
    ) {
        if (!::windowController.isInitialized) return
        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val model = OverlayDisplayEngine.buildRenderModel(
            snapshots = snapshots,
            config = config,
            rotation = rotationState,
            isNightMode = isNightMode
        )
        rotationState = rotationState.normalized(model.entryCount)
        windowController.render(
            model = model,
            config = config,
            language = language,
            nowMillis = clock.nowEpochMillis()
        )
    }

    private fun openSettings() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    companion object {
        private const val ROTATE_INTERVAL_MS = 5_000L
        private const val HIDE_CHECK_INTERVAL_MS = 30_000L
        const val ACTION_STOP = OverlayServiceStartPolicy.ACTION_STOP
        const val ACTION_REFRESH = OverlayServiceStartPolicy.ACTION_REFRESH
        const val ACTION_SHOW_OVERLAY = OverlayServiceStartPolicy.ACTION_SHOW_OVERLAY
        const val EXTRA_RESTORE_OVERLAY = "restore_overlay"
        private const val ACTION_RESTART = OverlayServiceStartPolicy.ACTION_RESTART
        private const val RESTART_REQUEST_CODE = 2002

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        "package:${context.packageName}".toUri()
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            }
            val runtime = (context.applicationContext as? BalanceIslandApplication)
                ?.container?.runtimePreferences
                ?: ServiceRuntimePreferences(context)
            runtime.setDesiredRunning(true)
            cancelScheduledRestart(context)
            ContextCompat.startForegroundService(
                context,
                Intent(context, IslandOverlayService::class.java)
            )
        }

        fun stop(context: Context) {
            val runtime = (context.applicationContext as? BalanceIslandApplication)
                ?.container?.runtimePreferences
                ?: ServiceRuntimePreferences(context)
            runtime.clearRunningState()
            cancelScheduledRestart(context)
            context.stopService(Intent(context, IslandOverlayService::class.java))
        }

        fun restart(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            ContextCompat.startForegroundService(
                context,
                Intent(context, IslandOverlayService::class.java).setAction(ACTION_RESTART)
            )
        }

        fun restore(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            ContextCompat.startForegroundService(
                context,
                Intent(context, IslandOverlayService::class.java).setAction(ACTION_SHOW_OVERLAY)
            )
        }

        private fun scheduleRestart(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 5_000L,
                restartPendingIntent(context)
            )
        }

        private fun cancelScheduledRestart(context: Context) {
            context.getSystemService(AlarmManager::class.java)
                .cancel(restartPendingIntent(context))
        }

        private fun restartPendingIntent(context: Context): PendingIntent =
            PendingIntent.getForegroundService(
                context,
                RESTART_REQUEST_CODE,
                Intent(context, IslandOverlayService::class.java).setAction(ACTION_RESTART),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
