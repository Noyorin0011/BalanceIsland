package com.noyorin.balanceisland.ui.components

import android.app.Activity
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.noyorin.balanceisland.display.AppBackgroundPreferences
import com.noyorin.balanceisland.display.AppThemeColorPreset
import com.noyorin.balanceisland.display.AppThemeMode

private object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun equals(other: Any?) = other === this
    override fun hashCode() = -1
}

private fun normalizeHue(hue: Float): Float = ((hue % 360f) + 360f) % 360f

/**
 * Four overlapping preview swatch colors (front-left primary to back-right accent)
 * matching the Featured Colors pill language.
 */
fun themePresetSwatches(
    preset: AppThemeColorPreset,
    customHue: Float
): List<Color> = when (preset) {
    AppThemeColorPreset.NEUTRAL -> listOf(
        Color(0xFF9AA5B4),
        Color(0xFFA5817C),
        Color(0xFFA6836B),
        Color(0xFFAD987E)
    )
    AppThemeColorPreset.CLASSY -> listOf(
        Color(0xFFC88A5A),
        Color(0xFFA86D56),
        Color(0xFFC7A35B),
        Color(0xFFD6BC83)
    )
    AppThemeColorPreset.GEEK -> listOf(
        Color(0xFF3B82F6),
        Color(0xFFE11D64),
        Color(0xFFF97316),
        Color(0xFFFACC15)
    )
    AppThemeColorPreset.MIST -> listOf(
        Color(0xFF6FA4C4),
        Color(0xFF6B9D9A),
        Color(0xFF7C92BA),
        Color(0xFF99B4BD)
    )
    AppThemeColorPreset.FOREST -> listOf(
        Color(0xFF7BA68B),
        Color(0xFF698E80),
        Color(0xFF99A87B),
        Color(0xFFB0A480)
    )
    AppThemeColorPreset.SAKURA -> listOf(
        Color(0xFFC98B9E),
        Color(0xFFA986B0),
        Color(0xFFCFA192),
        Color(0xFFB89EAD)
    )
    AppThemeColorPreset.CUSTOM -> {
        val h = normalizeHue(customHue)
        listOf(
            Color.hsl(h, 0.62f, 0.62f),
            Color.hsl(h, 0.56f, 0.50f),
            Color.hsl(h, 0.50f, 0.40f),
            Color.hsl(h, 0.46f, 0.31f)
        )
    }
}

fun themePresetAccentColor(
    preset: AppThemeColorPreset,
    customHue: Float,
    darkTheme: Boolean
): Color {
    val h = normalizeHue(customHue)
    return when (preset) {
        AppThemeColorPreset.NEUTRAL -> if (darkTheme) Color(0xFF9AA5B4) else Color(0xFF566374)
        AppThemeColorPreset.CLASSY -> if (darkTheme) Color(0xFFC88A5A) else Color(0xFF945E38)
        AppThemeColorPreset.GEEK -> if (darkTheme) Color(0xFF5292FA) else Color(0xFF2563EB)
        AppThemeColorPreset.MIST -> if (darkTheme) Color(0xFF78ABC8) else Color(0xFF3D6F8E)
        AppThemeColorPreset.FOREST -> if (darkTheme) Color(0xFF7FA98F) else Color(0xFF477259)
        AppThemeColorPreset.SAKURA -> if (darkTheme) Color(0xFFC98B9E) else Color(0xFF98536B)
        AppThemeColorPreset.CUSTOM -> if (darkTheme) {
            Color.hsl(h, 0.54f, 0.66f)
        } else {
            Color.hsl(h, 0.50f, 0.42f)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalanceIslandTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    colorPreset: AppThemeColorPreset = AppThemeColorPreset.NEUTRAL,
    customAccentHue: Float = AppBackgroundPreferences.DEFAULT_CUSTOM_ACCENT_HUE,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    val colorScheme = remember(darkTheme, colorPreset, customAccentHue) {
        buildColorScheme(darkTheme, colorPreset, customAccentHue)
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = colorScheme
    ) {
        CompositionLocalProvider(
            LocalIndication provides NoIndication,
            LocalRippleConfiguration provides null,
            content = content
        )
    }
}

private data class AccentTokens(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color
)

private fun buildColorScheme(
    darkTheme: Boolean,
    preset: AppThemeColorPreset,
    customAccentHue: Float
) = if (darkTheme) {
    val tokens = darkAccentTokens(preset, customAccentHue)
    darkColorScheme(
        primary = tokens.primary,
        onPrimary = tokens.onPrimary,
        primaryContainer = tokens.primaryContainer,
        onPrimaryContainer = tokens.onPrimaryContainer,
        secondary = tokens.secondary,
        onSecondary = tokens.onSecondary,
        tertiary = tokens.tertiary,
        onTertiary = tokens.onTertiary,
        tertiaryContainer = tokens.tertiaryContainer,
        onTertiaryContainer = tokens.onTertiaryContainer,
        background = Color(0xFF0A0D14),
        onBackground = Color(0xFFF3F5FA),
        surface = Color(0xFF151923),
        onSurface = Color(0xFFF3F5FA),
        surfaceVariant = Color(0xFF1E2432),
        onSurfaceVariant = Color(0xFFB3BCCB),
        outline = Color(0xFF7A8499),
        error = Color(0xFFC47A7A),
        onError = Color(0xFF2D1214),
        errorContainer = Color(0xFF42282B),
        onErrorContainer = Color(0xFFEBD2D2)
    )
} else {
    val tokens = lightAccentTokens(preset, customAccentHue)
    lightColorScheme(
        primary = tokens.primary,
        onPrimary = tokens.onPrimary,
        primaryContainer = tokens.primaryContainer,
        onPrimaryContainer = tokens.onPrimaryContainer,
        secondary = tokens.secondary,
        onSecondary = tokens.onSecondary,
        tertiary = tokens.tertiary,
        onTertiary = tokens.onTertiary,
        tertiaryContainer = tokens.tertiaryContainer,
        onTertiaryContainer = tokens.onTertiaryContainer,
        background = Color(0xFFF2F4F8),
        onBackground = Color(0xFF111622),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF111622),
        surfaceVariant = Color(0xFFE5EAF2),
        onSurfaceVariant = Color(0xFF4B5565),
        outline = Color(0xFF717C8F),
        error = Color(0xFFA64B4B),
        onError = Color.White,
        errorContainer = Color(0xFFF3DADA),
        onErrorContainer = Color(0xFF3D1414)
    )
}

private fun darkAccentTokens(preset: AppThemeColorPreset, customHue: Float): AccentTokens = when (preset) {
    AppThemeColorPreset.NEUTRAL -> AccentTokens(
        primary = Color(0xFF9AA5B4),
        onPrimary = Color(0xFF14181F),
        primaryContainer = Color(0xFF333B46),
        onPrimaryContainer = Color(0xFFDCE2EA),
        secondary = Color(0xFFAD987E),
        onSecondary = Color(0xFF211B14),
        tertiary = Color(0xFFA5817C),
        onTertiary = Color(0xFF231614),
        tertiaryContainer = Color(0xFF3B302C),
        onTertiaryContainer = Color(0xFFE4D3CE)
    )
    AppThemeColorPreset.CLASSY -> AccentTokens(
        primary = Color(0xFFC88A5A),
        onPrimary = Color(0xFF25170D),
        primaryContainer = Color(0xFF463225),
        onPrimaryContainer = Color(0xFFF0D7C2),
        secondary = Color(0xFFC7A35B),
        onSecondary = Color(0xFF241D0C),
        tertiary = Color(0xFFA86D56),
        onTertiary = Color(0xFF25140F),
        tertiaryContainer = Color(0xFF3F2B25),
        onTertiaryContainer = Color(0xFFEBD0C6)
    )
    AppThemeColorPreset.GEEK -> AccentTokens(
        primary = Color(0xFF5292FA),
        onPrimary = Color(0xFF0B1C38),
        primaryContainer = Color(0xFF1F365C),
        onPrimaryContainer = Color(0xFFD6E4FF),
        secondary = Color(0xFFE5648B),
        onSecondary = Color(0xFF300D18),
        tertiary = Color(0xFFEB8E48),
        onTertiary = Color(0xFF2B1707),
        tertiaryContainer = Color(0xFF4B2F1D),
        onTertiaryContainer = Color(0xFFF8DBBF)
    )
    AppThemeColorPreset.MIST -> AccentTokens(
        primary = Color(0xFF78ABC8),
        onPrimary = Color(0xFF0E1F2A),
        primaryContainer = Color(0xFF243B4A),
        onPrimaryContainer = Color(0xFFD4E6F2),
        secondary = Color(0xFF79A8A4),
        onSecondary = Color(0xFF0F211F),
        tertiary = Color(0xFF8A9EC4),
        onTertiary = Color(0xFF151C2B),
        tertiaryContainer = Color(0xFF2A3446),
        onTertiaryContainer = Color(0xFFD9E1F2)
    )
    AppThemeColorPreset.FOREST -> AccentTokens(
        primary = Color(0xFF7FA98F),
        onPrimary = Color(0xFF102016),
        primaryContainer = Color(0xFF253B2E),
        onPrimaryContainer = Color(0xFFD2E6D9),
        secondary = Color(0xFFA2AF83),
        onSecondary = Color(0xFF1C2112),
        tertiary = Color(0xFFB3A582),
        onTertiary = Color(0xFF231F13),
        tertiaryContainer = Color(0xFF3A3628),
        onTertiaryContainer = Color(0xFFE6DEC7)
    )
    AppThemeColorPreset.SAKURA -> AccentTokens(
        primary = Color(0xFFC98B9E),
        onPrimary = Color(0xFF29131B),
        primaryContainer = Color(0xFF472A34),
        onPrimaryContainer = Color(0xFFF2D6DF),
        secondary = Color(0xFFAE8EB6),
        onSecondary = Color(0xFF211425),
        tertiary = Color(0xFFCFA192),
        onTertiary = Color(0xFF291813),
        tertiaryContainer = Color(0xFF45312C),
        onTertiaryContainer = Color(0xFFF0D9D2)
    )
    AppThemeColorPreset.CUSTOM -> {
        val h = normalizeHue(customHue)
        val secHue = (h + 28f) % 360f
        val tertHue = (h + 328f) % 360f
        AccentTokens(
            primary = Color.hsl(h, 0.54f, 0.66f),
            onPrimary = Color.hsl(h, 0.40f, 0.12f),
            primaryContainer = Color.hsl(h, 0.34f, 0.25f),
            onPrimaryContainer = Color.hsl(h, 0.45f, 0.88f),
            secondary = Color.hsl(secHue, 0.38f, 0.64f),
            onSecondary = Color.hsl(secHue, 0.34f, 0.13f),
            tertiary = Color.hsl(tertHue, 0.36f, 0.64f),
            onTertiary = Color.hsl(tertHue, 0.34f, 0.14f),
            tertiaryContainer = Color.hsl(tertHue, 0.28f, 0.24f),
            onTertiaryContainer = Color.hsl(tertHue, 0.42f, 0.86f)
        )
    }
}

private fun lightAccentTokens(preset: AppThemeColorPreset, customHue: Float): AccentTokens = when (preset) {
    AppThemeColorPreset.NEUTRAL -> AccentTokens(
        primary = Color(0xFF566374),
        onPrimary = Color(0xFFF8F9FB),
        primaryContainer = Color(0xFFDCE2EA),
        onPrimaryContainer = Color(0xFF1D242E),
        secondary = Color(0xFF7D6B57),
        onSecondary = Color.White,
        tertiary = Color(0xFF84645F),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEADCD9),
        onTertiaryContainer = Color(0xFF2D1E1C)
    )
    AppThemeColorPreset.CLASSY -> AccentTokens(
        primary = Color(0xFF945E38),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF0DFD1),
        onPrimaryContainer = Color(0xFF2E1A0C),
        secondary = Color(0xFF8A6F32),
        onSecondary = Color.White,
        tertiary = Color(0xFF825040),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEDD8D1),
        onTertiaryContainer = Color(0xFF2E1710)
    )
    AppThemeColorPreset.GEEK -> AccentTokens(
        primary = Color(0xFF2563EB),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDBE7FF),
        onPrimaryContainer = Color(0xFF0A2159),
        secondary = Color(0xFFB92B5D),
        onSecondary = Color.White,
        tertiary = Color(0xFFC25E18),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFFFE2CC),
        onTertiaryContainer = Color(0xFF3E1904)
    )
    AppThemeColorPreset.MIST -> AccentTokens(
        primary = Color(0xFF3D6F8E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD5E7F2),
        onPrimaryContainer = Color(0xFF102836),
        secondary = Color(0xFF3E716D),
        onSecondary = Color.White,
        tertiary = Color(0xFF4F648D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFDCE3F2),
        onTertiaryContainer = Color(0xFF152136)
    )
    AppThemeColorPreset.FOREST -> AccentTokens(
        primary = Color(0xFF477259),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD5E8DC),
        onPrimaryContainer = Color(0xFF12261A),
        secondary = Color(0xFF66744A),
        onSecondary = Color.White,
        tertiary = Color(0xFF786B49),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEAE3D0),
        onTertiaryContainer = Color(0xFF272112)
    )
    AppThemeColorPreset.SAKURA -> AccentTokens(
        primary = Color(0xFF98536B),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF3DBE3),
        onPrimaryContainer = Color(0xFF341420),
        secondary = Color(0xFF7B5B85),
        onSecondary = Color.White,
        tertiary = Color(0xFF966353),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFF2DED8),
        onTertiaryContainer = Color(0xFF321A14)
    )
    AppThemeColorPreset.CUSTOM -> {
        val h = normalizeHue(customHue)
        val secHue = (h + 28f) % 360f
        val tertHue = (h + 328f) % 360f
        AccentTokens(
            primary = Color.hsl(h, 0.50f, 0.42f),
            onPrimary = Color.White,
            primaryContainer = Color.hsl(h, 0.42f, 0.88f),
            onPrimaryContainer = Color.hsl(h, 0.52f, 0.16f),
            secondary = Color.hsl(secHue, 0.36f, 0.42f),
            onSecondary = Color.White,
            tertiary = Color.hsl(tertHue, 0.34f, 0.44f),
            onTertiary = Color.White,
            tertiaryContainer = Color.hsl(tertHue, 0.36f, 0.88f),
            onTertiaryContainer = Color.hsl(tertHue, 0.46f, 0.18f)
        )
    }
}
