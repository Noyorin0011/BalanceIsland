package com.noyorin.balanceisland.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.display.AppDesignStyle
import com.noyorin.balanceisland.display.AppThemeColorPreset
import com.noyorin.balanceisland.display.AppThemeMode
import com.noyorin.balanceisland.display.ScreenOffRefreshMode
import com.noyorin.balanceisland.localization.AppLanguage
import com.noyorin.balanceisland.ui.MainUiState
import com.noyorin.balanceisland.ui.components.AppearanceSettingsContent
import com.noyorin.balanceisland.ui.components.CompactButton
import com.noyorin.balanceisland.ui.components.CompactTextField
import com.noyorin.balanceisland.ui.components.HelpInfoButton
import com.noyorin.balanceisland.ui.components.SettingActionRow
import com.noyorin.balanceisland.ui.components.SettingDropdownRow
import com.noyorin.balanceisland.ui.components.SettingSwitchRow
import com.noyorin.balanceisland.ui.components.SettingsGroupCard
import com.noyorin.balanceisland.ui.components.aeroDividerColor
import com.noyorin.balanceisland.ui.components.localizedLabel

@Composable
fun SystemScreen(
    state: MainUiState,
    onSelectDesignStyle: (AppDesignStyle) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectColorPreset: (AppThemeColorPreset) -> Unit,
    onSetCustomAccentHue: (Float) -> Unit,
    onPickBackgroundImage: () -> Unit,
    onClearCustomImage: () -> Unit,
    onSetBackgroundDimAlpha: (Float) -> Unit,
    onSetFrostIntensity: (Float) -> Unit,
    onSaveRefreshAndAutoHide: (Int, Boolean, Int) -> Unit,
    onSetScreenOffRefreshMode: (ScreenOffRefreshMode) -> Unit,
    onSetWifiOnlyAutoRefresh: (Boolean) -> Unit,
    onSetAutoRestart: (Boolean) -> Unit,
    onRequestQuickSettingsTile: () -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit
) {
    val config = state.displayConfig
    var refreshMinutes by rememberSaveable(config.refreshIntervalMinutes) {
        mutableStateOf(config.refreshIntervalMinutes.toString())
    }
    var autoHideEnabled by remember(config.autoHideEnabled) {
        mutableStateOf(config.autoHideEnabled)
    }
    var autoHideMinutes by rememberSaveable(config.autoHideMinutes) {
        mutableStateOf(config.autoHideMinutes.toString())
    }

    SettingsGroupCard(title = stringResource(R.string.section_appearance)) {
        AppearanceSettingsContent(
            config = state.appearanceConfig,
            onSelectDesignStyle = onSelectDesignStyle,
            onSelectThemeMode = onSelectThemeMode,
            onSelectColorPreset = onSelectColorPreset,
            onSetCustomAccentHue = onSetCustomAccentHue,
            onPickImage = onPickBackgroundImage,
            onClearCustomImage = onClearCustomImage,
            onSetDimAlpha = onSetBackgroundDimAlpha,
            onSetFrostIntensity = onSetFrostIntensity
        )
    }

    SettingsGroupCard(
        title = stringResource(R.string.section_refresh),
        helpBody = "${stringResource(R.string.refresh_interval_help)}\n\n${stringResource(R.string.background_refresh_help)}"
    ) {
        CompactTextField(
            value = refreshMinutes,
            onValueChange = { refreshMinutes = it.filter(Char::isDigit).take(4) },
            label = stringResource(R.string.refresh_interval_label),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        HorizontalDivider(color = aeroDividerColor())
        SettingSwitchRow(
            label = stringResource(R.string.auto_hide_title),
            checked = autoHideEnabled,
            onCheckedChange = { autoHideEnabled = it },
            helpBody = "${stringResource(R.string.auto_hide_summary)}\n\n${stringResource(R.string.auto_hide_timeout_help)}"
        )
        if (autoHideEnabled) {
            CompactTextField(
                value = autoHideMinutes,
                onValueChange = { autoHideMinutes = it.filter(Char::isDigit).take(4) },
                label = stringResource(R.string.auto_hide_timeout_label),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        CompactButton(
            onClick = {
                val minutes = refreshMinutes.toIntOrNull()?.coerceIn(1, 1440) ?: 1
                val hideMinutes = autoHideMinutes.toIntOrNull()?.coerceIn(5, 1440) ?: 30
                refreshMinutes = minutes.toString()
                autoHideMinutes = hideMinutes.toString()
                onSaveRefreshAndAutoHide(minutes, autoHideEnabled, hideMinutes)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.save_short))
        }
        HorizontalDivider(color = aeroDividerColor())
        SettingDropdownRow(
            label = stringResource(R.string.screen_off_refresh_title),
            options = ScreenOffRefreshMode.entries,
            selected = config.screenOffRefreshMode,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.screen_off_refresh_help),
            onSelect = onSetScreenOffRefreshMode
        )
        HorizontalDivider(color = aeroDividerColor())
        SettingSwitchRow(
            label = stringResource(R.string.wifi_only_refresh_title),
            checked = config.wifiOnlyAutoRefresh,
            onCheckedChange = onSetWifiOnlyAutoRefresh,
            helpBody = stringResource(R.string.wifi_only_refresh_help)
        )
        HorizontalDivider(color = aeroDividerColor())
        SettingSwitchRow(
            label = stringResource(R.string.auto_restart),
            checked = state.runtimeState.autoRestartEnabled,
            onCheckedChange = onSetAutoRestart,
            helpBody = stringResource(R.string.auto_restart_help)
        )
        HorizontalDivider(color = aeroDividerColor())
        SettingActionRow(
            label = stringResource(R.string.quick_settings_tile_label),
            actionLabel = stringResource(R.string.action_add),
            onAction = onRequestQuickSettingsTile,
            helpBody = stringResource(R.string.quick_tile_help)
        )
    }

    SettingsGroupCard(title = stringResource(R.string.section_general)) {
        SettingDropdownRow(
            label = stringResource(R.string.section_language),
            options = AppLanguage.entries,
            selected = state.currentLanguage,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.language_help),
            onSelect = onChangeLanguage
        )
        HorizontalDivider(color = aeroDividerColor())
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.generic_device_info),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(Modifier.weight(1f))
            HelpInfoButton(
                title = stringResource(R.string.system_run_permissions),
                body = stringResource(R.string.permission_help)
            )
        }
    }
}
