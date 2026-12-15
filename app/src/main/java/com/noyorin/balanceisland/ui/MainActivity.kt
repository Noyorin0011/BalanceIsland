package com.noyorin.balanceisland.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.providers.openai.OAuthLoginState
import com.noyorin.balanceisland.quicksettings.BalanceQuickSettingsTileService
import com.noyorin.balanceisland.service.IslandOverlayService
import com.noyorin.balanceisland.ui.components.BalanceIslandTheme
import com.noyorin.balanceisland.ui.navigation.MainAppShell
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<MainViewModel>()
    private var lastLaunchedAuthorizeUrl: String? = null

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) IslandOverlayService.start(this)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val pickBackgroundLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.importCustomBackground(uri)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguagePreferences.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        observeBrowserOAuthLaunch()
        setContent {
            val uiState = viewModel.uiState.collectAsStateWithLifecycle().value
            BalanceIslandTheme(
                themeMode = uiState.appearanceConfig.themeMode,
                colorPreset = uiState.appearanceConfig.colorPreset,
                customAccentHue = uiState.appearanceConfig.customAccentHue
            ) {
                MainAppShell(
                    viewModel = viewModel,
                    startOverlay = ::startOverlay,
                    stopOverlay = { IslandOverlayService.stop(this) },
                    requestQuickSettingsTile = ::requestQuickSettingsTile,
                    openExternalUrl = ::openUrlInCustomTab,
                    onPickBackgroundImage = {
                        pickBackgroundLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    changeLanguage = { language ->
                        AppLanguagePreferences.set(this, language)
                        recreate()
                    }
                )
            }
        }
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.loadCached()
    }

    private fun observeBrowserOAuthLaunch() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    val oauth = state.oauthLoginState
                    if (oauth is OAuthLoginState.BrowserPending) {
                        if (lastLaunchedAuthorizeUrl != oauth.authorizeUrl) {
                            lastLaunchedAuthorizeUrl = oauth.authorizeUrl
                            openUrlInCustomTab(oauth.authorizeUrl)
                        }
                    } else {
                        lastLaunchedAuthorizeUrl = null
                    }
                }
            }
        }
    }

    private fun openUrlInCustomTab(url: String) {
        val uri = url.toUri()
        runCatching {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(this, uri)
        }.onFailure {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
    }

    private fun startOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!Settings.canDrawOverlays(this)) {
            overlayPermissionLauncher.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    "package:$packageName".toUri()
                )
            )
        } else {
            IslandOverlayService.start(this)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(IslandOverlayService.EXTRA_RESTORE_OVERLAY, false) == true) {
            intent.removeExtra(IslandOverlayService.EXTRA_RESTORE_OVERLAY)
            IslandOverlayService.restore(this)
        }
    }

    private fun requestQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(this, BalanceQuickSettingsTileService::class.java),
                getString(R.string.quick_settings_tile_label),
                Icon.createWithResource(this, R.drawable.ic_qs_balance),
                mainExecutor
            ) { }
        } else {
            startActivity(Intent("android.settings.QUICK_SETTINGS_SETTINGS"))
        }
    }
}
