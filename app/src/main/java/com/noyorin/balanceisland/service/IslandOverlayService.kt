package com.noyorin.balanceisland.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.PowerManager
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
import com.noyorin.balanceisland.display.ScreenOffRefreshMode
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
    private var rotationLoopJob: Job? = null
    private var rotationLoopIntervalMs: Long? = null
    private var autoHideLoopJob: Job? = null
    private var isScreenInteractive = true
    private var screenReceiverRegistered = false
    private var lastConfig: OverlayDisplayConfig? = null
    private var lastLanguage: AppLanguage? = null
    private var latestSnapshots: List<BalanceSnapshot> = emptyList()
    private var lastNotificationFingerprint: NotificationFingerprint? = null
    private var lastDensityDpi: Int = 0
    private var lastFontScale: Float = 0f
    private var lastSmallestWidthDp: Int = 0

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    if (::windowController.isInitialized) {
                        windowController.setScreenInteractive(false)
                    }
                    syncDisplayLoops()
                    rescheduleRefreshLoop()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    if (::windowController.isInitialized) {
                        windowController.setScreenInteractive(true)
                    }
                    evaluateAutoHideIfNeeded()
                    renderCurrent()
                    syncDisplayLoops()
                    rescheduleRefreshLoop()
                    if (currentConfig().screenOffRefreshMode != ScreenOffRefreshMode.NORMAL) {
                        refreshNow(force = false)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val initialResConfig = resources.configuration
        lastDensityDpi = initialResConfig.densityDpi
        lastFontScale = initialResConfig.fontScale
        lastSmallestWidthDp = initialResConfig.smallestScreenWidthDp
        runtimePreferences.setServiceRunning(true)
        notificationHelper = OverlayNotificationHelper(this)
        notificationHelper.createRunningChannel()
        val initialConfig = displayPreferences.currentConfig()
        startForeground(
            OverlayNotificationHelper.RUNNING_NOTIFICATION_ID,
            notificationHelper.buildForegroundNotification(config = initialConfig)
        )

        if (!Settings.canDrawOverlays(this)) {
            runtimePreferences.setDesiredRunning(false)
            runtimePreferences.setServiceRunning(false)
            stopSelf()
            return
        }

        isScreenInteractive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            screenFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenReceiverRegistered = true

        changeTracker = OverlayChangeTracker(clock)
        windowController = OverlayWindowController(
            context = this,
            onTap = ::showNextAccount,
            onLongPress = ::openSettings,
            onDragOffsetsCommitted = { horizontalDp, verticalDp ->
                displayPreferences.setOffsets(horizontalDp, verticalDp)
            }
        ).apply {
            setScreenInteractive(isScreenInteractive)
            setEnvironmentHidden(
                OverlayVisibilityPolicy.shouldHideForEnvironment(
                    hideInLandscape = initialConfig.hideInLandscape,
                    isLandscape = isLandscapeNow()
                )
            )
            setDragRepositionEnabled(runtimePreferences.runtimeFlow.value.dragRepositionEnabled)
        }
        windowController.ensureAttached(reveal = true, config = initialConfig)

        observeStateFlows()
        syncDisplayLoops(config = initialConfig)
        rescheduleRefreshLoop()
        refreshNow(force = false)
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
            val config = currentConfig()
            windowController.ensureAttached(
                reveal = decision.revealOverlay,
                config = config
            )
            renderCurrent(
                snapshots = latestSnapshots,
                config = config,
                language = lastLanguage ?: AppLanguagePreferences.languageFlow.value
            )
            syncDisplayLoops(latestSnapshots, config)
        }
        if (decision.refreshNow) {
            refreshNow(force = true)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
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
        val metricsChanged = lastDensityDpi != newConfig.densityDpi ||
            lastFontScale != newConfig.fontScale ||
            lastSmallestWidthDp != newConfig.smallestScreenWidthDp
        if (metricsChanged) {
            lastDensityDpi = newConfig.densityDpi
            lastFontScale = newConfig.fontScale
            lastSmallestWidthDp = newConfig.smallestScreenWidthDp
        }
        if (::windowController.isInitialized) {
            if (metricsChanged) {
                windowController.onDisplayMetricsChanged()
            }
            windowController.setEnvironmentHidden(
                OverlayVisibilityPolicy.shouldHideForEnvironment(
                    hideInLandscape = currentConfig().hideInLandscape,
                    isLandscape = isLandscapeNow(newConfig)
                )
            )
            renderCurrent()
            syncDisplayLoops()
        }
    }

    private fun observeStateFlows() {
        scope.launch {
            runtimePreferences.runtimeFlow.collect { runtime ->
                if (::windowController.isInitialized) {
                    windowController.setDragRepositionEnabled(runtime.dragRepositionEnabled)
                    syncDisplayLoops()
                }
            }
        }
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

                windowController.setEnvironmentHidden(
                    OverlayVisibilityPolicy.shouldHideForEnvironment(
                        hideInLandscape = config.hideInLandscape,
                        isLandscape = isLandscapeNow()
                    )
                )

                val visible = OverlayDisplayEngine.selectVisible(snapshots, config)
                if (configChanged) {
                    changeTracker.resetBaseline()
                    if (!config.autoHideEnabled) {
                        windowController.setVisible(true)
                    }
                } else {
                    val changes = changeTracker.observe(visible)
                    if (changes.isNotEmpty() && windowController.isIdleHidden()) {
                        windowController.setVisible(true)
                        notificationHelper.notifySilentChanges(changes)
                    }
                }

                if (configChanged || languageChanged) {
                    rescheduleRefreshLoop()
                }
                syncForegroundNotification(visible, config, language)
                renderCurrent(snapshots, config, language)
                syncDisplayLoops(snapshots, config)
            }
        }
    }

    private fun syncForegroundNotification(
        visible: List<BalanceSnapshot>,
        config: OverlayDisplayConfig,
        language: AppLanguage
    ) {
        val snapshotsKey = visible.map { snapshot ->
            "${snapshot.credentialId}:${snapshot.status.name}:${snapshot.updatedAtEpochMillis}:" +
                "${snapshot.balanceAmount}:${snapshot.accountLabel}:${snapshot.detail.hashCode()}"
        }
        val fingerprint = NotificationFingerprint(
            refreshIntervalMinutes = config.refreshIntervalMinutes,
            language = language,
            snapshotsKey = snapshotsKey
        )
        if (fingerprint == lastNotificationFingerprint) {
            return
        }
        lastNotificationFingerprint = fingerprint
        val notification = notificationHelper.buildForegroundNotification(
            config = config,
            visibleSnapshots = visible,
            nowMillis = clock.nowEpochMillis()
        )
        notificationHelper.updateRunningNotification(notification)
    }

    private fun currentConfig(): OverlayDisplayConfig =
        lastConfig ?: displayPreferences.currentConfig()

    private fun syncDisplayLoops(
        snapshots: List<BalanceSnapshot> = latestSnapshots,
        config: OverlayDisplayConfig = currentConfig()
    ) {
        val visible = OverlayDisplayEngine.selectVisible(snapshots, config)
        val overlayVisible = ::windowController.isInitialized && !windowController.isHidden()

        val nextInterval = OverlayTickPolicy.nextDisplayTickIntervalMillis(
            visibleSnapshots = visible,
            config = config,
            overlayVisible = overlayVisible,
            screenInteractive = isScreenInteractive
        )
        if (nextInterval == null) {
            rotationLoopJob?.cancel()
            rotationLoopJob = null
            rotationLoopIntervalMs = null
        } else if (rotationLoopJob?.isActive != true || rotationLoopIntervalMs != nextInterval) {
            rotationLoopJob?.cancel()
            rotationLoopIntervalMs = nextInterval
            rotationLoopJob = scope.launch {
                while (isActive) {
                    delay(nextInterval)
                    val activeConfig = currentConfig()
                    if (nextInterval == OverlayTickPolicy.ROTATE_INTERVAL_MS) {
                        val currentVisible = OverlayDisplayEngine.selectVisible(latestSnapshots, activeConfig)
                        rotationState = rotationState.advanceTick(currentVisible, activeConfig.contentMode)
                    }
                    renderCurrent(
                        snapshots = latestSnapshots,
                        config = activeConfig,
                        language = lastLanguage ?: AppLanguagePreferences.languageFlow.value
                    )
                }
            }
        }

        val needAutoHide = OverlayTickPolicy.shouldRunAutoHideCheck(
            config = config,
            overlayVisible = overlayVisible,
            screenInteractive = isScreenInteractive
        )
        if (!needAutoHide) {
            autoHideLoopJob?.cancel()
            autoHideLoopJob = null
        } else if (autoHideLoopJob?.isActive != true) {
            autoHideLoopJob = scope.launch {
                while (isActive) {
                    delay(OverlayTickPolicy.HIDE_CHECK_INTERVAL_MS)
                    evaluateAutoHideIfNeeded()
                }
            }
        }
    }

    private fun evaluateAutoHideIfNeeded(config: OverlayDisplayConfig = currentConfig()) {
        if (!config.autoHideEnabled || !::windowController.isInitialized || windowController.isIdleHidden()) {
            return
        }
        val idleFor = clock.elapsedRealtimeMillis() - changeTracker.lastChangeElapsedMillis
        val timeout = config.autoHideMinutes * 60_000L
        if (idleFor >= timeout) {
            windowController.setVisible(false)
            syncDisplayLoops(latestSnapshots, config)
        }
    }

    private fun rescheduleRefreshLoop() {
        refreshLoopJob?.cancel()
        val initialConfig = currentConfig()
        val initialDelay = RefreshPowerPolicy.effectiveLoopDelayMinutes(
            baseMinutes = repository.schedulerHeartbeatMinutes(initialConfig.refreshIntervalMinutes),
            screenInteractive = isScreenInteractive,
            screenOffMode = initialConfig.screenOffRefreshMode
        )
        if (initialDelay == null) {
            refreshLoopJob = null
            return
        }
        refreshLoopJob = scope.launch {
            while (isActive) {
                val activeConfig = currentConfig()
                val delayMinutes = RefreshPowerPolicy.effectiveLoopDelayMinutes(
                    baseMinutes = repository.schedulerHeartbeatMinutes(activeConfig.refreshIntervalMinutes),
                    screenInteractive = isScreenInteractive,
                    screenOffMode = activeConfig.screenOffRefreshMode
                ) ?: break
                delay(delayMinutes * 60_000L)
                refreshNow(force = false)
            }
        }
    }

    private fun refreshNow(force: Boolean = false) {
        if (refreshInProgress) return
        val config = currentConfig()
        if (
            !RefreshPowerPolicy.shouldRunAutoRefresh(
                force = force,
                screenInteractive = isScreenInteractive,
                screenOffMode = config.screenOffRefreshMode,
                wifiOnly = config.wifiOnlyAutoRefresh,
                isUnmeteredOrWifi = isUnmeteredOrWifi()
            )
        ) {
            return
        }
        refreshInProgress = true
        scope.launch {
            try {
                repository.refreshAll(force = force)
            } finally {
                refreshInProgress = false
                rescheduleRefreshLoop()
            }
        }
    }

    private fun isLandscapeNow(config: Configuration = resources.configuration): Boolean =
        config.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun isUnmeteredOrWifi(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private data class NotificationFingerprint(
        val refreshIntervalMinutes: Int,
        val language: AppLanguage,
        val snapshotsKey: List<String>
    )

    private fun showNextAccount() {
        val config = currentConfig()
        val count = OverlayDisplayEngine.selectVisible(latestSnapshots, config).size
        if (count <= 1 && ::windowController.isInitialized) {
            windowController.restartMarquee()
            return
        }
        rotationState = rotationState.advanceManual(count)
        renderCurrent(
            snapshots = latestSnapshots,
            config = config,
            language = lastLanguage ?: AppLanguagePreferences.languageFlow.value
        )
    }

    private fun renderCurrent(
        snapshots: List<BalanceSnapshot> = latestSnapshots,
        config: OverlayDisplayConfig = currentConfig(),
        language: AppLanguage = lastLanguage ?: AppLanguagePreferences.languageFlow.value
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
