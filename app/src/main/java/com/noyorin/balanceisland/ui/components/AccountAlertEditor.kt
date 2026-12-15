package com.noyorin.balanceisland.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.AnomalyMode
import com.noyorin.balanceisland.data.BalanceCapability
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.SnapshotDetail

@Composable
fun AccountAlertEditor(
    summary: CredentialSummary,
    settings: AccountBalanceSettings,
    recommendedIntervalMinutes: Int,
    save: (AccountBalanceSettings) -> Unit,
    snapshotDetail: SnapshotDetail? = null
) {
    var refreshIntervalMinutes by remember(summary.id, settings.refreshIntervalMinutes) {
        mutableStateOf(settings.refreshIntervalMinutes.toString())
    }
    var enabled by remember(summary.id, settings.alertEnabled) {
        mutableStateOf(settings.alertEnabled)
    }
    var warningLine by remember(summary.id, settings.warningLine) {
        mutableStateOf(settings.warningLine.toString())
    }
    var dropStep by remember(summary.id, settings.dropStep) {
        mutableStateOf(settings.dropStep.toString())
    }
    var manualBalance by remember(summary.id, settings.manualBalance) {
        mutableStateOf(settings.manualBalance?.toString().orEmpty())
    }
    var anomalyEnabled by remember(summary.id, settings.anomalyEnabled) {
        mutableStateOf(settings.anomalyEnabled)
    }
    var anomalyThreshold by remember(summary.id, settings.anomalyThreshold) {
        mutableStateOf(settings.anomalyThreshold.toString())
    }
    var anomalyPercentThreshold by remember(summary.id, settings.anomalyPercentThreshold) {
        mutableStateOf(settings.anomalyPercentThreshold.toString())
    }
    var anomalyMode by remember(summary.id, settings.anomalyMode) {
        mutableStateOf(settings.anomalyMode)
    }
    var anomalyCooldownMinutes by remember(summary.id, settings.anomalyCooldownMinutes) {
        mutableStateOf(settings.anomalyCooldownMinutes.toString())
    }
    var planResetAlertEnabled by remember(summary.id, settings.planResetAlertEnabled) {
        mutableStateOf(settings.planResetAlertEnabled)
    }
    var showAdvanced by rememberSaveable(summary.id) { mutableStateOf(false) }

    val isPlanAccount = summary.provider.balanceCapability == BalanceCapability.PLAN_QUOTA ||
        snapshotDetail is SnapshotDetail.PlanQuota

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isPlanAccount) {
            SettingSwitchRow(
                label = stringResource(R.string.plan_reset_notifications_enable),
                checked = planResetAlertEnabled,
                onCheckedChange = { planResetAlertEnabled = it },
                helpBody = stringResource(R.string.plan_reset_notifications_help)
            )
            CollapsibleAeroSubSection(
                title = stringResource(R.string.accounts_more_options),
                expanded = showAdvanced,
                onToggle = { showAdvanced = !showAdvanced }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactTextField(
                        value = refreshIntervalMinutes,
                        onValueChange = { refreshIntervalMinutes = it.filter(Char::isDigit).take(4) },
                        label = stringResource(R.string.account_refresh_interval_label),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    HelpInfoButton(
                        title = stringResource(R.string.account_refresh_interval_label),
                        body = stringResource(
                            R.string.account_refresh_interval_help,
                            recommendedIntervalMinutes
                        )
                    )
                }
            }
            CompactButton(
                onClick = {
                    val parsedMinutes = parseRefreshInterval(refreshIntervalMinutes)
                    refreshIntervalMinutes = parsedMinutes.toString()
                    save(
                        settings.copy(
                            refreshIntervalMinutes = parsedMinutes,
                            planResetAlertEnabled = planResetAlertEnabled
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.save_short))
            }
        } else {
            SettingSwitchRow(
                label = stringResource(R.string.alert_enable_toggle),
                checked = enabled,
                onCheckedChange = { enabled = it },
                helpBody = stringResource(R.string.alert_rule_help)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (enabled) {
                    CompactTextField(
                        value = warningLine,
                        onValueChange = { warningLine = decimalInput(it) },
                        label = stringResource(R.string.warning_line),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(0.85f)
                    )
                }
                CompactTextField(
                    value = manualBalance,
                    onValueChange = { manualBalance = decimalInput(it) },
                    label = stringResource(R.string.manual_balance),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.15f)
                )
                HelpInfoButton(
                    title = stringResource(R.string.manual_balance),
                    body = stringResource(R.string.manual_balance_help)
                )
            }

            CollapsibleAeroSubSection(
                title = stringResource(R.string.alert_advanced_section),
                expanded = showAdvanced,
                onToggle = { showAdvanced = !showAdvanced }
            ) {
                CompactTextField(
                    value = dropStep,
                    onValueChange = { dropStep = decimalInput(it) },
                    label = stringResource(R.string.drop_notification_step),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactTextField(
                        value = refreshIntervalMinutes,
                        onValueChange = { refreshIntervalMinutes = it.filter(Char::isDigit).take(4) },
                        label = stringResource(R.string.account_refresh_interval_label),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    HelpInfoButton(
                        title = stringResource(R.string.account_refresh_interval_label),
                        body = stringResource(
                            R.string.account_refresh_interval_help,
                            recommendedIntervalMinutes
                        )
                    )
                }
                HorizontalDivider(color = aeroDividerColor())
                SettingSwitchRow(
                    label = stringResource(R.string.anomaly_alerts_title),
                    checked = anomalyEnabled,
                    onCheckedChange = { anomalyEnabled = it },
                    helpBody = stringResource(R.string.anomaly_alerts_summary),
                    enabled = enabled
                )
                if (anomalyEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactTextField(
                            value = anomalyThreshold,
                            onValueChange = { anomalyThreshold = decimalInput(it) },
                            label = stringResource(R.string.anomaly_threshold_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        CompactTextField(
                            value = anomalyPercentThreshold,
                            onValueChange = { anomalyPercentThreshold = decimalInput(it) },
                            label = stringResource(R.string.anomaly_percent_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SettingDropdownRow(
                        label = stringResource(R.string.anomaly_mode_label),
                        options = AnomalyMode.entries,
                        selected = anomalyMode,
                        optionLabel = { it.localizedLabel() },
                        onSelect = { anomalyMode = it }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactTextField(
                            value = anomalyCooldownMinutes,
                            onValueChange = { anomalyCooldownMinutes = it.filter(Char::isDigit).take(5) },
                            label = stringResource(R.string.anomaly_cooldown_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        HelpInfoButton(
                            title = stringResource(R.string.anomaly_cooldown_label),
                            body = stringResource(R.string.anomaly_cooldown_help)
                        )
                    }
                }
            }

            val anomalyValuesValid = !anomalyEnabled || (
                (anomalyThreshold.toDoubleOrNull() ?: 0.0) > 0.0 &&
                    (anomalyPercentThreshold.toDoubleOrNull() ?: 0.0) > 0.0 &&
                    (anomalyCooldownMinutes.toIntOrNull() ?: 0) > 0
                )
            CompactButton(
                onClick = {
                    val parsedMinutes = parseRefreshInterval(refreshIntervalMinutes)
                    refreshIntervalMinutes = parsedMinutes.toString()
                    save(
                        AccountBalanceSettings(
                            credentialId = summary.id,
                            refreshIntervalMinutes = parsedMinutes,
                            alertEnabled = enabled,
                            warningLine = warningLine.toDoubleOrNull() ?: 20.0,
                            dropStep = dropStep.toDoubleOrNull() ?: 5.0,
                            manualBalance = manualBalance.toDoubleOrNull(),
                            anomalyEnabled = anomalyEnabled,
                            anomalyThreshold = anomalyThreshold.toDoubleOrNull() ?: 50.0,
                            anomalyPercentThreshold =
                                anomalyPercentThreshold.toDoubleOrNull() ?: 50.0,
                            anomalyMode = anomalyMode,
                            anomalyCooldownMinutes = anomalyCooldownMinutes.toIntOrNull()
                                ?.coerceIn(1, 10_080) ?: 1440,
                            planResetAlertEnabled = planResetAlertEnabled
                        )
                    )
                },
                enabled = (warningLine.toDoubleOrNull() ?: 0.0) > 0.0 &&
                    (dropStep.toDoubleOrNull() ?: 0.0) > 0.0 && anomalyValuesValid,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.save_short))
            }
        }
    }
}

private fun parseRefreshInterval(raw: String): Int = raw.toIntOrNull()
    ?.let { if (it == 0) 0 else it.coerceIn(1, 1440) }
    ?: 0

private fun decimalInput(value: String): String {
    val filtered = value.filter { it.isDigit() || it == '.' }
    val firstDot = filtered.indexOf('.')
    return if (firstDot < 0) filtered.take(10)
    else filtered.take(firstDot + 1) + filtered.drop(firstDot + 1).replace(".", "").take(2)
}
