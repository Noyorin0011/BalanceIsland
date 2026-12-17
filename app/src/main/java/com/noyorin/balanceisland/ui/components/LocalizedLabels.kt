package com.noyorin.balanceisland.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.AnomalyMode
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.display.AppDesignStyle
import com.noyorin.balanceisland.display.AppThemeColorPreset
import com.noyorin.balanceisland.display.AppThemeMode
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.ProviderDisplayMode
import com.noyorin.balanceisland.display.ScreenOffRefreshMode
import com.noyorin.balanceisland.display.StatusBarPositionPreset
import com.noyorin.balanceisland.display.StatusBarTextColor
import com.noyorin.balanceisland.display.StatusBarVisualStyle
import com.noyorin.balanceisland.localization.AppLanguage

@Composable
fun ProviderDisplayMode.localizedLabel(): String = when (this) {
    ProviderDisplayMode.AUTO_CONFIGURED -> stringResource(R.string.mode_auto)
    ProviderDisplayMode.CUSTOM_GROUP -> stringResource(R.string.mode_custom_group)
    ProviderDisplayMode.PIN_CHATGPT_CODEX -> stringResource(R.string.mode_pin_plan_usage)
    else -> stringResource(R.string.mode_pin_provider, checkNotNull(provider).displayName)
}

@Composable
fun StatusBarPositionPreset.localizedLabel(): String = stringResource(
    when (this) {
        StatusBarPositionPreset.LEFT_SAFE -> R.string.position_left_safe
        StatusBarPositionPreset.RIGHT_SAFE -> R.string.position_right_safe
        StatusBarPositionPreset.LEFT_EDGE -> R.string.position_left_edge
        StatusBarPositionPreset.RIGHT_EDGE -> R.string.position_right_edge
    }
)

@Composable
fun StatusBarVisualStyle.localizedLabel(): String = stringResource(
    when (this) {
        StatusBarVisualStyle.TEXT_ONLY -> R.string.style_text_only
        StatusBarVisualStyle.TRANSLUCENT_PILL -> R.string.style_translucent_pill
        StatusBarVisualStyle.OUTLINED_TEXT -> R.string.style_outlined_text
        StatusBarVisualStyle.ADAPTIVE_PILL -> R.string.style_adaptive_pill
        StatusBarVisualStyle.ADAPTIVE_TEXT -> R.string.style_adaptive_text
    }
)

@Composable
fun BalanceContentMode.localizedLabel(): String = stringResource(
    when (this) {
        BalanceContentMode.BALANCE_ONLY -> R.string.content_balance_only
        BalanceContentMode.TODAY_AND_BALANCE -> R.string.content_today_balance
        BalanceContentMode.AUTO_ROTATE -> R.string.content_auto_rotate
    }
)

@Composable
fun OverlayTextOverflowMode.localizedLabel(): String = stringResource(
    when (this) {
        OverlayTextOverflowMode.AUTO_ADAPTIVE -> R.string.overflow_mode_auto_adaptive
        OverlayTextOverflowMode.INFINITE_MARQUEE -> R.string.overflow_mode_infinite_marquee
    }
)

@Composable
fun CodexOverlayStyle.localizedLabel(): String = stringResource(
    when (this) {
        CodexOverlayStyle.TEXT -> R.string.codex_style_text
        CodexOverlayStyle.GAUGE_ICON -> R.string.codex_style_gauge_icon
    }
)

@Composable
fun ScreenOffRefreshMode.localizedLabel(): String = stringResource(
    when (this) {
        ScreenOffRefreshMode.NORMAL -> R.string.screen_off_refresh_normal
        ScreenOffRefreshMode.REDUCED_30M -> R.string.screen_off_refresh_reduced
        ScreenOffRefreshMode.PAUSE -> R.string.screen_off_refresh_pause
    }
)

@Composable
fun AnomalyMode.localizedLabel(): String = stringResource(
    when (this) {
        AnomalyMode.ABSOLUTE -> R.string.anomaly_mode_absolute
        AnomalyMode.PERCENT -> R.string.anomaly_mode_percent
        AnomalyMode.BOTH -> R.string.anomaly_mode_both
    }
)

@Composable
fun StatusBarTextColor.localizedLabel(): String = stringResource(
    when (this) {
        StatusBarTextColor.WHITE -> R.string.color_white
        StatusBarTextColor.MINT -> R.string.color_mint
        StatusBarTextColor.SKY -> R.string.color_sky
        StatusBarTextColor.CORAL -> R.string.color_coral
        StatusBarTextColor.LIME -> R.string.color_lime
    }
)

@Composable
fun AppLanguage.localizedLabel(): String = stringResource(
    when (this) {
        AppLanguage.SYSTEM -> R.string.language_system
        AppLanguage.SIMPLIFIED_CHINESE -> R.string.language_chinese
        AppLanguage.TRADITIONAL_CHINESE -> R.string.language_traditional_chinese
        AppLanguage.ENGLISH -> R.string.language_english
        AppLanguage.JAPANESE -> R.string.language_japanese
        AppLanguage.KOREAN -> R.string.language_korean
    }
)

@Composable
fun providerHelp(provider: Provider): String = stringResource(
    when (provider) {
        Provider.DEEPSEEK -> R.string.provider_help_deepseek
        Provider.OPENAI -> R.string.provider_help_openai
        Provider.CHATGPT_CODEX -> R.string.oauth_chatgpt_card_desc
        Provider.OPENROUTER -> R.string.provider_help_openrouter
        Provider.SILICONFLOW -> R.string.provider_help_siliconflow
        Provider.MOONSHOT -> R.string.provider_help_moonshot
        Provider.MIMO -> R.string.provider_help_mimo
        Provider.ANTHROPIC -> R.string.provider_help_anthropic
        Provider.GEMINI -> R.string.provider_help_gemini
        Provider.XAI -> R.string.provider_help_xai
        Provider.CUSTOM_JSON -> R.string.provider_help_custom_json
    }
)

@Composable
fun AppDesignStyle.localizedLabel(): String = stringResource(
    when (this) {
        AppDesignStyle.LIQUID_GLASS -> R.string.design_style_liquid_glass
        AppDesignStyle.MATERIAL_3 -> R.string.design_style_material3
    }
)

@Composable
fun AppThemeMode.localizedLabel(): String = stringResource(
    when (this) {
        AppThemeMode.SYSTEM -> R.string.theme_mode_system
        AppThemeMode.DARK -> R.string.theme_mode_dark
        AppThemeMode.LIGHT -> R.string.theme_mode_light
    }
)

@Composable
fun AppThemeColorPreset.localizedLabel(): String = stringResource(
    when (this) {
        AppThemeColorPreset.NEUTRAL -> R.string.theme_preset_neutral
        AppThemeColorPreset.CLASSY -> R.string.theme_preset_classy
        AppThemeColorPreset.GEEK -> R.string.theme_preset_geek
        AppThemeColorPreset.MIST -> R.string.theme_preset_mist
        AppThemeColorPreset.FOREST -> R.string.theme_preset_forest
        AppThemeColorPreset.SAKURA -> R.string.theme_preset_sakura
        AppThemeColorPreset.CUSTOM -> R.string.theme_preset_custom
    }
)
