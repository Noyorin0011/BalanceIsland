package com.noyorin.balanceisland.display

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.domain.overlay.OverlayDisplayEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow

enum class ProviderDisplayMode(val provider: Provider?) {
    AUTO_CONFIGURED(null),
    CUSTOM_GROUP(null),
    PIN_CHATGPT_CODEX(Provider.CHATGPT_CODEX),
    PIN_DEEPSEEK(Provider.DEEPSEEK),
    PIN_OPENAI(Provider.OPENAI),
    PIN_OPENROUTER(Provider.OPENROUTER),
    PIN_SILICONFLOW(Provider.SILICONFLOW),
    PIN_MOONSHOT(Provider.MOONSHOT),
    PIN_MIMO(Provider.MIMO),
    PIN_ANTHROPIC(Provider.ANTHROPIC),
    PIN_GEMINI(Provider.GEMINI),
    PIN_XAI(Provider.XAI),
    PIN_CUSTOM_JSON(Provider.CUSTOM_JSON)
}

enum class StatusBarPositionPreset(
    val alignStart: Boolean,
    val roundedCornerSafeArea: Boolean
) {
    LEFT_SAFE(true, true),
    RIGHT_SAFE(false, true),
    LEFT_EDGE(true, false),
    RIGHT_EDGE(false, false)
}

enum class StatusBarVisualStyle {
    TEXT_ONLY,
    TRANSLUCENT_PILL,
    OUTLINED_TEXT,
    ADAPTIVE_PILL,
    ADAPTIVE_TEXT
}

enum class BalanceContentMode {
    BALANCE_ONLY,
    TODAY_AND_BALANCE,
    AUTO_ROTATE
}

enum class OverlayTextOverflowMode {
    AUTO_ADAPTIVE,
    INFINITE_MARQUEE
}

enum class ScreenOffRefreshMode {
    NORMAL,
    REDUCED_30M,
    PAUSE
}

enum class CodexOverlayStyle {
    TEXT,
    GAUGE_ICON
}

/** Contrast helpers shared by the settings preview and the real overlay. */
object StatusBarContrast {
    fun textColorForNightMode(isNightMode: Boolean): Int =
        if (isNightMode) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()

    fun isLight(argb: Int): Boolean {
        val red = ColorChannel.red(argb) / 255.0
        val green = ColorChannel.green(argb) / 255.0
        val blue = ColorChannel.blue(argb) / 255.0
        val luminance = 0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)
        return luminance >= 0.42
    }

    fun outlineColorFor(textColor: Int): Int =
        if (isLight(textColor)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()

    fun backgroundColorFor(textColor: Int): Int =
        if (isLight(textColor)) 0xB8000000.toInt() else 0xD9FFFFFF.toInt()

    private fun linear(channel: Double): Double =
        if (channel <= 0.04045) channel / 12.92
        else ((channel + 0.055) / 1.055).pow(2.4)

    private object ColorChannel {
        fun red(color: Int) = color shr 16 and 0xFF
        fun green(color: Int) = color shr 8 and 0xFF
        fun blue(color: Int) = color and 0xFF
    }
}

enum class StatusBarTextColor(val argb: Int) {
    WHITE(0xFFFFFFFF.toInt()),
    MINT(0xFF73E0C1.toInt()),
    SKY(0xFF68B4FF.toInt()),
    CORAL(0xFFFF8A75.toInt()),
    LIME(0xFFB7DD43.toInt())
}

@Immutable
data class OverlayDisplayConfig(
    val mode: ProviderDisplayMode = ProviderDisplayMode.AUTO_CONFIGURED,
    val providerGroup: Set<Provider> = emptySet(),
    val position: StatusBarPositionPreset = StatusBarPositionPreset.LEFT_SAFE,
    val visualStyle: StatusBarVisualStyle = StatusBarVisualStyle.TEXT_ONLY,
    val contentMode: BalanceContentMode = BalanceContentMode.BALANCE_ONLY,
    val textColor: StatusBarTextColor = StatusBarTextColor.WHITE,
    val horizontalOffsetDp: Int = 0,
    val verticalOffsetDp: Int = 0,
    val contentWidthDp: Int = 220,
    val textOverflowMode: OverlayTextOverflowMode = OverlayTextOverflowMode.AUTO_ADAPTIVE,
    val codexOverlayStyle: CodexOverlayStyle = CodexOverlayStyle.TEXT,
    val hideInLandscape: Boolean = true,
    val screenOffRefreshMode: ScreenOffRefreshMode = ScreenOffRefreshMode.REDUCED_30M,
    val wifiOnlyAutoRefresh: Boolean = false,
    val refreshIntervalMinutes: Int = 1,
    val autoHideEnabled: Boolean = false,
    val autoHideMinutes: Int = 30
)

/** Controls which configured providers are allowed to appear in the island and how it renders. */
class OverlayDisplayPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _configFlow by lazy { MutableStateFlow(readConfig()) }
    val configFlow: StateFlow<OverlayDisplayConfig> get() = _configFlow.asStateFlow()

    fun currentConfig(): OverlayDisplayConfig = readConfig()

    fun mode(): ProviderDisplayMode {
        val raw = prefs.getString(KEY_PROVIDER_DISPLAY_MODE, null)
            ?: return ProviderDisplayMode.AUTO_CONFIGURED
        if (raw == LEGACY_PIN_EXPERIMENTAL_PLAN) {
            return ProviderDisplayMode.PIN_CHATGPT_CODEX
        }
        return runCatching { ProviderDisplayMode.valueOf(raw) }
            .getOrDefault(ProviderDisplayMode.AUTO_CONFIGURED)
    }

    fun setMode(value: ProviderDisplayMode) {
        putString(KEY_PROVIDER_DISPLAY_MODE, value.name)
    }

    fun providerGroup(): Set<Provider> = prefs
        .getStringSet(KEY_PROVIDER_GROUP, emptySet())
        .orEmpty()
        .mapNotNullTo(linkedSetOf()) { name ->
            runCatching { Provider.valueOf(name) }.getOrNull()
        }

    fun setProviderGroup(providers: Set<Provider>) {
        prefs.edit {
            putStringSet(KEY_PROVIDER_GROUP, providers.mapTo(linkedSetOf()) { it.name })
        }
        notifyChanged()
    }

    fun position(): StatusBarPositionPreset = enumPreference(
        KEY_POSITION_PRESET,
        StatusBarPositionPreset.LEFT_SAFE
    )

    fun setPosition(value: StatusBarPositionPreset) = putString(KEY_POSITION_PRESET, value.name)

    fun visualStyle(): StatusBarVisualStyle = enumPreference(
        KEY_VISUAL_STYLE,
        StatusBarVisualStyle.TEXT_ONLY
    )

    fun setVisualStyle(value: StatusBarVisualStyle) = putString(KEY_VISUAL_STYLE, value.name)

    fun contentMode(): BalanceContentMode = enumPreference(
        KEY_CONTENT_MODE,
        BalanceContentMode.BALANCE_ONLY
    )

    fun setContentMode(value: BalanceContentMode) = putString(KEY_CONTENT_MODE, value.name)

    fun textOverflowMode(): OverlayTextOverflowMode = enumPreference(
        KEY_TEXT_OVERFLOW_MODE,
        OverlayTextOverflowMode.AUTO_ADAPTIVE
    )

    fun setTextOverflowMode(value: OverlayTextOverflowMode) =
        putString(KEY_TEXT_OVERFLOW_MODE, value.name)

    fun textColor(): StatusBarTextColor = enumPreference(
        KEY_TEXT_COLOR,
        StatusBarTextColor.WHITE
    )

    fun setTextColor(value: StatusBarTextColor) = putString(KEY_TEXT_COLOR, value.name)

    fun horizontalOffsetDp(): Int = prefs.getInt(KEY_HORIZONTAL_OFFSET_DP, 0).coerceIn(0, 160)

    fun setHorizontalOffsetDp(value: Int) {
        val clamped = value.coerceIn(0, 160)
        prefs.edit { putInt(KEY_HORIZONTAL_OFFSET_DP, clamped) }
        notifyChangedWith { it.copy(horizontalOffsetDp = clamped) }
    }

    fun verticalOffsetDp(): Int = prefs.getInt(KEY_VERTICAL_OFFSET_DP, 0).coerceIn(0, 72)

    fun setVerticalOffsetDp(value: Int) {
        val clamped = value.coerceIn(0, 72)
        prefs.edit { putInt(KEY_VERTICAL_OFFSET_DP, clamped) }
        notifyChangedWith { it.copy(verticalOffsetDp = clamped) }
    }

    fun setOffsets(horizontalDp: Int, verticalDp: Int) {
        val clampedH = horizontalDp.coerceIn(0, 160)
        val clampedV = verticalDp.coerceIn(0, 72)
        prefs.edit {
            putInt(KEY_HORIZONTAL_OFFSET_DP, clampedH)
            putInt(KEY_VERTICAL_OFFSET_DP, clampedV)
        }
        notifyChangedWith {
            it.copy(horizontalOffsetDp = clampedH, verticalOffsetDp = clampedV)
        }
    }

    fun codexOverlayStyle(): CodexOverlayStyle = enumPreference(
        KEY_CODEX_OVERLAY_STYLE,
        CodexOverlayStyle.TEXT
    )

    fun setCodexOverlayStyle(style: CodexOverlayStyle) =
        putString(KEY_CODEX_OVERLAY_STYLE, style.name)

    fun hideInLandscape(): Boolean = prefs.getBoolean(KEY_HIDE_IN_LANDSCAPE, true)

    fun setHideInLandscape(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_IN_LANDSCAPE, enabled) }
        notifyChangedWith { it.copy(hideInLandscape = enabled) }
    }

    fun screenOffRefreshMode(): ScreenOffRefreshMode = enumPreference(
        KEY_SCREEN_OFF_REFRESH_MODE,
        ScreenOffRefreshMode.REDUCED_30M
    )

    fun setScreenOffRefreshMode(mode: ScreenOffRefreshMode) =
        putString(KEY_SCREEN_OFF_REFRESH_MODE, mode.name)

    fun wifiOnlyAutoRefresh(): Boolean = prefs.getBoolean(KEY_WIFI_ONLY_AUTO_REFRESH, false)

    fun setWifiOnlyAutoRefresh(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_WIFI_ONLY_AUTO_REFRESH, enabled) }
        notifyChangedWith { it.copy(wifiOnlyAutoRefresh = enabled) }
    }

    fun contentWidthDp(): Int = prefs.getInt(KEY_CONTENT_WIDTH_DP, DEFAULT_CONTENT_WIDTH_DP)
        .coerceIn(MIN_CONTENT_WIDTH_DP, MAX_CONTENT_WIDTH_DP)

    fun setContentWidthDp(value: Int) {
        val clamped = value.coerceIn(MIN_CONTENT_WIDTH_DP, MAX_CONTENT_WIDTH_DP)
        prefs.edit {
            putInt(KEY_CONTENT_WIDTH_DP, clamped)
        }
        notifyChangedWith { it.copy(contentWidthDp = clamped) }
    }

    fun refreshIntervalMinutes(): Int =
        prefs.getInt(KEY_REFRESH_INTERVAL_MINUTES, DEFAULT_REFRESH_INTERVAL_MINUTES)
            .coerceIn(MIN_REFRESH_INTERVAL_MINUTES, MAX_REFRESH_INTERVAL_MINUTES)

    fun setRefreshIntervalMinutes(value: Int) {
        prefs.edit {
            putInt(
                KEY_REFRESH_INTERVAL_MINUTES,
                value.coerceIn(MIN_REFRESH_INTERVAL_MINUTES, MAX_REFRESH_INTERVAL_MINUTES)
            )
        }
        notifyChanged()
    }

    fun autoHideEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_HIDE_ENABLED, false)

    fun setAutoHideEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_HIDE_ENABLED, enabled) }
        notifyChanged()
    }

    fun autoHideMinutes(): Int =
        prefs.getInt(KEY_AUTO_HIDE_MINUTES, DEFAULT_AUTO_HIDE_MINUTES)
            .coerceIn(MIN_AUTO_HIDE_MINUTES, MAX_AUTO_HIDE_MINUTES)

    fun setAutoHideMinutes(value: Int) {
        prefs.edit {
            putInt(
                KEY_AUTO_HIDE_MINUTES,
                value.coerceIn(MIN_AUTO_HIDE_MINUTES, MAX_AUTO_HIDE_MINUTES)
            )
        }
        notifyChanged()
    }

    fun select(snapshots: List<BalanceSnapshot>): List<BalanceSnapshot> =
        OverlayDisplayEngine.selectVisible(snapshots, readConfig())

    private fun readConfig(): OverlayDisplayConfig = OverlayDisplayConfig(
        mode = mode(),
        providerGroup = providerGroup(),
        position = position(),
        visualStyle = visualStyle(),
        contentMode = contentMode(),
        textColor = textColor(),
        horizontalOffsetDp = horizontalOffsetDp(),
        verticalOffsetDp = verticalOffsetDp(),
        contentWidthDp = contentWidthDp(),
        textOverflowMode = textOverflowMode(),
        codexOverlayStyle = codexOverlayStyle(),
        hideInLandscape = hideInLandscape(),
        screenOffRefreshMode = screenOffRefreshMode(),
        wifiOnlyAutoRefresh = wifiOnlyAutoRefresh(),
        refreshIntervalMinutes = refreshIntervalMinutes(),
        autoHideEnabled = autoHideEnabled(),
        autoHideMinutes = autoHideMinutes()
    )

    private inline fun <reified T : Enum<T>> enumPreference(key: String, fallback: T): T =
        runCatching {
            enumValueOf<T>(prefs.getString(key, null) ?: fallback.name)
        }.getOrDefault(fallback)

    private fun putString(key: String, value: String) {
        prefs.edit { putString(key, value) }
        notifyChanged()
    }

    private fun notifyChangedWith(transform: (OverlayDisplayConfig) -> OverlayDisplayConfig) {
        _configFlow.value = transform(_configFlow.value)
        appContext.sendBroadcast(
            Intent(ACTION_DISPLAY_SETTINGS_CHANGED).setPackage(appContext.packageName)
        )
    }

    private fun notifyChanged() {
        _configFlow.value = readConfig()
        appContext.sendBroadcast(
            Intent(ACTION_DISPLAY_SETTINGS_CHANGED).setPackage(appContext.packageName)
        )
    }

    companion object {
        private const val PREFS_NAME = "overlay_settings"
        private const val KEY_PROVIDER_DISPLAY_MODE = "provider_display_mode"
        private const val LEGACY_PIN_EXPERIMENTAL_PLAN = "PIN_EXPERIMENTAL_PLAN"
        private const val KEY_PROVIDER_GROUP = "provider_group"
        private const val KEY_POSITION_PRESET = "status_bar_position_preset"
        private const val KEY_VISUAL_STYLE = "status_bar_visual_style"
        private const val KEY_CONTENT_MODE = "balance_content_mode"
        private const val KEY_TEXT_COLOR = "status_bar_text_color"
        private const val KEY_HORIZONTAL_OFFSET_DP = "status_bar_horizontal_offset_dp"
        private const val KEY_VERTICAL_OFFSET_DP = "status_bar_vertical_adjustment_dp"
        private const val KEY_CONTENT_WIDTH_DP = "status_bar_content_width_dp"
        private const val KEY_TEXT_OVERFLOW_MODE = "status_bar_text_overflow_mode"
        private const val KEY_CODEX_OVERLAY_STYLE = "status_bar_codex_overlay_style"
        private const val KEY_HIDE_IN_LANDSCAPE = "status_bar_hide_in_landscape"
        private const val KEY_SCREEN_OFF_REFRESH_MODE = "screen_off_refresh_mode"
        private const val KEY_WIFI_ONLY_AUTO_REFRESH = "wifi_only_auto_refresh"
        private const val KEY_REFRESH_INTERVAL_MINUTES = "refresh_interval_minutes"
        private const val KEY_AUTO_HIDE_ENABLED = "auto_hide_enabled"
        private const val KEY_AUTO_HIDE_MINUTES = "auto_hide_minutes"
        private const val DEFAULT_REFRESH_INTERVAL_MINUTES = 1
        private const val MIN_REFRESH_INTERVAL_MINUTES = 1
        private const val MAX_REFRESH_INTERVAL_MINUTES = 1440
        private const val DEFAULT_AUTO_HIDE_MINUTES = 30
        private const val MIN_AUTO_HIDE_MINUTES = 5
        private const val MAX_AUTO_HIDE_MINUTES = 1440
        private const val DEFAULT_CONTENT_WIDTH_DP = 220
        private const val MIN_CONTENT_WIDTH_DP = 72
        private const val MAX_CONTENT_WIDTH_DP = 320
        const val ACTION_DISPLAY_SETTINGS_CHANGED =
            "com.noyorin.balanceisland.DISPLAY_SETTINGS_CHANGED"
    }
}
