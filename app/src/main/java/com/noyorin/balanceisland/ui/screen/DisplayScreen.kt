package com.noyorin.balanceisland.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.display.BalanceContentMode
import com.noyorin.balanceisland.display.CodexOverlayStyle
import com.noyorin.balanceisland.display.OverlayTextOverflowMode
import com.noyorin.balanceisland.display.ProviderDisplayMode
import com.noyorin.balanceisland.display.StatusBarPositionPreset
import com.noyorin.balanceisland.display.StatusBarTextColor
import com.noyorin.balanceisland.display.StatusBarVisualStyle
import com.noyorin.balanceisland.ui.MainUiState
import com.noyorin.balanceisland.ui.components.AeroGlassSlider
import com.noyorin.balanceisland.ui.components.CollapsibleAeroSubSection
import com.noyorin.balanceisland.ui.components.CompactChipGroup
import com.noyorin.balanceisland.ui.components.CompactFilterChip
import com.noyorin.balanceisland.ui.components.HelpInfoButton
import com.noyorin.balanceisland.ui.components.SettingDropdownRow
import com.noyorin.balanceisland.ui.components.SettingSwitchRow
import com.noyorin.balanceisland.ui.components.SettingsGroupCard
import com.noyorin.balanceisland.ui.components.StatusBarPreview
import com.noyorin.balanceisland.ui.components.aeroDividerColor
import com.noyorin.balanceisland.ui.components.localizedLabel
import kotlin.math.roundToInt

@Composable
fun DisplayScreen(
    state: MainUiState,
    onSetDisplayMode: (ProviderDisplayMode) -> Unit,
    onSetProviderGroup: (Set<Provider>) -> Unit,
    onSetContentMode: (BalanceContentMode) -> Unit,
    onSetTextOverflowMode: (OverlayTextOverflowMode) -> Unit,
    onSetCodexOverlayStyle: (CodexOverlayStyle) -> Unit,
    onSetHideInLandscape: (Boolean) -> Unit,
    onSetDragRepositionEnabled: (Boolean) -> Unit,
    onSetPositionPreset: (StatusBarPositionPreset) -> Unit,
    onSetHorizontalOffsetDp: (Int) -> Unit,
    onSetVerticalOffsetDp: (Int) -> Unit,
    onSetContentWidthDp: (Int) -> Unit,
    onSetVisualStyle: (StatusBarVisualStyle) -> Unit,
    onSetTextColor: (StatusBarTextColor) -> Unit
) {
    val config = state.displayConfig
    var horizontalOffset by remember(config.horizontalOffsetDp) {
        mutableFloatStateOf(config.horizontalOffsetDp.toFloat())
    }
    var verticalOffset by remember(config.verticalOffsetDp) {
        mutableFloatStateOf(config.verticalOffsetDp.toFloat())
    }
    var contentWidth by remember(config.contentWidthDp) {
        mutableFloatStateOf(config.contentWidthDp.toFloat())
    }
    var positionTuneExpanded by rememberSaveable { mutableStateOf(false) }

    SettingsGroupCard(
        title = stringResource(R.string.overview_preview_title),
        helpBody = stringResource(R.string.overview_preview_help)
    ) {
        StatusBarPreview(
            snapshots = state.snapshots,
            config = config,
            accountSettings = state.accountSettings
        )
    }

    val configuredProviders = remember(state.credentials) {
        state.credentials.map { it.provider }.distinct()
    }
    val configuredProviderSet = remember(configuredProviders) {
        configuredProviders.toSet()
    }
    val visibleModes = remember(configuredProviderSet, config.mode) {
        ProviderDisplayMode.entries.filter { mode ->
            mode == ProviderDisplayMode.AUTO_CONFIGURED ||
                mode == ProviderDisplayMode.CUSTOM_GROUP ||
                mode == config.mode ||
                mode.provider?.let { it in configuredProviderSet } == true
        }
    }

    SettingsGroupCard(title = stringResource(R.string.section_display_overview)) {
        SettingDropdownRow(
            label = stringResource(R.string.section_display_accounts),
            options = visibleModes,
            selected = config.mode,
            optionLabel = { it.localizedLabel() },
            optionEnabled = { mode ->
                when (mode) {
                    ProviderDisplayMode.AUTO_CONFIGURED -> true
                    ProviderDisplayMode.CUSTOM_GROUP -> configuredProviders.isNotEmpty()
                    else -> mode.provider?.let { it in configuredProviderSet } == true
                }
            },
            helpBody = stringResource(R.string.display_rotation_help),
            onSelect = { mode ->
                if (mode == ProviderDisplayMode.CUSTOM_GROUP &&
                    config.providerGroup.intersect(configuredProviderSet).isEmpty()
                ) {
                    onSetProviderGroup(configuredProviderSet)
                }
                onSetDisplayMode(mode)
            }
        )

        if (config.mode == ProviderDisplayMode.CUSTOM_GROUP) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    stringResource(R.string.mode_custom_group),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HelpInfoButton(
                    title = stringResource(R.string.mode_custom_group),
                    body = stringResource(R.string.provider_group_help)
                )
            }
            CompactChipGroup {
                configuredProviders.forEach { provider ->
                    val activeSelection = config.providerGroup.intersect(configuredProviderSet)
                    val selected = provider in config.providerGroup
                    CompactFilterChip(
                        selected = selected,
                        onClick = {
                            if (!selected || activeSelection.size > 1) {
                                val next = if (selected) {
                                    config.providerGroup - provider
                                } else {
                                    config.providerGroup + provider
                                }
                                onSetProviderGroup(next)
                            }
                        },
                        label = provider.displayName
                    )
                }
            }
        }

        HorizontalDivider(color = aeroDividerColor())

        SettingDropdownRow(
            label = stringResource(R.string.section_display_content),
            options = BalanceContentMode.entries,
            selected = config.contentMode,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.content_mode_help),
            onSelect = onSetContentMode
        )

        HorizontalDivider(color = aeroDividerColor())

        SettingDropdownRow(
            label = stringResource(R.string.section_overflow_mode),
            options = OverlayTextOverflowMode.entries,
            selected = config.textOverflowMode,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.overflow_mode_help),
            onSelect = onSetTextOverflowMode
        )

        HorizontalDivider(color = aeroDividerColor())

        SettingDropdownRow(
            label = stringResource(R.string.section_codex_overlay_style),
            options = CodexOverlayStyle.entries,
            selected = config.codexOverlayStyle,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.codex_overlay_style_help),
            onSelect = onSetCodexOverlayStyle
        )

        HorizontalDivider(color = aeroDividerColor())

        SettingDropdownRow(
            label = stringResource(R.string.section_style),
            options = StatusBarVisualStyle.entries,
            selected = config.visualStyle,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.style_readability_help),
            onSelect = onSetVisualStyle
        )

        HorizontalDivider(color = aeroDividerColor())

        val colorPickEnabled = config.visualStyle != StatusBarVisualStyle.ADAPTIVE_TEXT
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (colorPickEnabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.normal_text_color),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            HelpInfoButton(
                title = stringResource(R.string.normal_text_color),
                body = stringResource(R.string.warning_color_help)
            )
            Spacer(Modifier.weight(1f))
            StatusBarTextColor.entries.forEach { preset ->
                val selected = config.textColor == preset
                Box(
                    modifier = Modifier
                        .size(if (selected) 28.dp else 24.dp)
                        .clip(CircleShape)
                        .background(Color(preset.argb), CircleShape)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White.copy(alpha = 0.65f)
                            },
                            shape = CircleShape
                        )
                        .clickable(
                            enabled = colorPickEnabled,
                            role = Role.RadioButton,
                            onClickLabel = preset.localizedLabel()
                        ) { onSetTextColor(preset) }
                )
            }
        }
    }

    SettingsGroupCard(title = stringResource(R.string.section_position)) {
        SettingDropdownRow(
            label = stringResource(R.string.section_position),
            options = StatusBarPositionPreset.entries,
            selected = config.position,
            optionLabel = { it.localizedLabel() },
            helpBody = stringResource(R.string.safe_area_help),
            onSelect = onSetPositionPreset
        )

        HorizontalDivider(color = aeroDividerColor())

        SettingSwitchRow(
            label = stringResource(R.string.hide_in_landscape_title),
            checked = config.hideInLandscape,
            onCheckedChange = onSetHideInLandscape,
            helpBody = stringResource(R.string.hide_in_landscape_help)
        )

        HorizontalDivider(color = aeroDividerColor())

        SettingSwitchRow(
            label = stringResource(R.string.drag_reposition_title),
            checked = state.runtimeState.dragRepositionEnabled,
            onCheckedChange = onSetDragRepositionEnabled,
            enabled = state.runtimeState.isOverlayActive,
            helpBody = stringResource(R.string.drag_reposition_help)
        )

        HorizontalDivider(color = aeroDividerColor())

        CollapsibleAeroSubSection(
            title = stringResource(R.string.display_position_tune_title),
            summary = stringResource(
                R.string.display_position_tune_summary,
                horizontalOffset.roundToInt(),
                verticalOffset.roundToInt(),
                contentWidth.roundToInt()
            ),
            expanded = positionTuneExpanded,
            onToggle = { positionTuneExpanded = !positionTuneExpanded }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.horizontal_offset, horizontalOffset.roundToInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AeroGlassSlider(
                    value = horizontalOffset,
                    onValueChange = { next ->
                        horizontalOffset = next
                        val rounded = next.roundToInt().coerceIn(0, 160)
                        if (rounded != config.horizontalOffsetDp) {
                            onSetHorizontalOffsetDp(rounded)
                        }
                    },
                    valueRange = 0f..160f,
                    visibilityThreshold = 1f
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.vertical_offset, verticalOffset.roundToInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                AeroGlassSlider(
                    value = verticalOffset,
                    onValueChange = { next ->
                        verticalOffset = next
                        val rounded = next.roundToInt().coerceIn(0, 72)
                        if (rounded != config.verticalOffsetDp) {
                            onSetVerticalOffsetDp(rounded)
                        }
                    },
                    valueRange = 0f..72f,
                    visibilityThreshold = 1f
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.overlay_content_width, contentWidth.roundToInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HelpInfoButton(
                        title = stringResource(R.string.display_position_tune_title),
                        body = stringResource(R.string.overlay_content_width_help)
                    )
                }
                AeroGlassSlider(
                    value = contentWidth,
                    onValueChange = { next ->
                        contentWidth = next
                        val rounded = next.roundToInt().coerceIn(72, 320)
                        if (rounded != config.contentWidthDp) {
                            onSetContentWidthDp(rounded)
                        }
                    },
                    valueRange = 72f..320f,
                    visibilityThreshold = 2f
                )
            }
        }
    }
}
