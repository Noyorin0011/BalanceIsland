package com.noyorin.balanceisland.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.AccountBalanceSettings
import com.noyorin.balanceisland.data.ApiKeySanitizer
import com.noyorin.balanceisland.data.AuthType
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.providers.openai.OAuthLoginErrorKind
import com.noyorin.balanceisland.providers.openai.OAuthLoginState
import com.noyorin.balanceisland.ui.MainUiState
import com.noyorin.balanceisland.ui.components.AccountAlertEditor
import com.noyorin.balanceisland.ui.components.AeroKeyTag
import com.noyorin.balanceisland.ui.components.AeroSubCard
import com.noyorin.balanceisland.ui.components.CollapsibleAeroCard
import com.noyorin.balanceisland.ui.components.CollapsibleAeroSubSection
import com.noyorin.balanceisland.ui.components.CompactButton
import com.noyorin.balanceisland.ui.components.CompactOutlinedButton
import com.noyorin.balanceisland.ui.components.CompactTextField
import com.noyorin.balanceisland.ui.components.HelpInfoButton
import com.noyorin.balanceisland.ui.components.ProviderLogo
import com.noyorin.balanceisland.ui.components.SettingDropdownRow
import com.noyorin.balanceisland.ui.components.SettingsGroupCard
import com.noyorin.balanceisland.ui.components.aeroDividerColor
import com.noyorin.balanceisland.ui.components.providerHelp

private enum class AddAccountMethod(val labelRes: Int) {
    API_KEY(R.string.accounts_tab_api_key),
    CHATGPT_OAUTH(R.string.accounts_tab_chatgpt),
    CUSTOM_JSON(R.string.accounts_tab_custom_json)
}

@Composable
fun AccountsScreen(
    state: MainUiState,
    recommendedIntervalMinutes: (Provider) -> Int,
    onAddApiCredential: (Provider, String, String, Int) -> Unit,
    onAddCustomJsonSource: (String, String, String, Int) -> Unit,
    onStartBrowserOAuth: (String, Int) -> Unit,
    onStartDeviceCodeOAuth: (String, Int) -> Unit,
    onCancelOAuth: () -> Unit,
    onResetOAuth: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onRemoveCredential: (String) -> Unit,
    onSaveAccountSettings: (AccountBalanceSettings) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val apiProviders = Provider.entries.filter { it.authType == AuthType.API_KEY }
    var selectedProviderName by rememberSaveable { mutableStateOf(Provider.DEEPSEEK.name) }
    val selectedProvider = runCatching { Provider.valueOf(selectedProviderName) }
        .getOrDefault(Provider.DEEPSEEK)
        .let { if (it.authType != AuthType.API_KEY) Provider.DEEPSEEK else it }

    var addMethodIndex by rememberSaveable { mutableIntStateOf(0) }
    val addMethod = AddAccountMethod.entries[addMethodIndex.coerceIn(0, AddAccountMethod.entries.lastIndex)]
    var addCardExpanded by rememberSaveable { mutableStateOf(state.credentials.isEmpty()) }
    var expandedCredId by rememberSaveable { mutableStateOf<String?>(null) }

    var oauthLabel by rememberSaveable { mutableStateOf("") }
    var oauthRefreshMinutes by rememberSaveable { mutableStateOf("0") }
    var showOauthOptions by rememberSaveable { mutableStateOf(false) }

    var customJsonLabel by rememberSaveable { mutableStateOf("") }
    var customJsonUrl by rememberSaveable { mutableStateOf("") }
    var customJsonAuth by rememberSaveable { mutableStateOf("") }
    var customJsonRefreshMinutes by rememberSaveable { mutableStateOf("0") }
    var showCustomJsonAuth by rememberSaveable { mutableStateOf(false) }
    var showCustomJsonOptions by rememberSaveable { mutableStateOf(false) }
    var showCustomJsonSchema by rememberSaveable { mutableStateOf(false) }

    var accountLabel by rememberSaveable { mutableStateOf("") }
    var apiKey by rememberSaveable { mutableStateOf("") }
    var accountRefreshMinutes by rememberSaveable { mutableStateOf("0") }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var showApiMoreOptions by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.credentialSaveEvent) {
        if (state.credentialSaveEvent > 0) {
            accountLabel = ""
            apiKey = ""
            accountRefreshMinutes = "0"
            customJsonLabel = ""
            customJsonUrl = ""
            customJsonAuth = ""
            customJsonRefreshMinutes = "0"
        }
    }

    LaunchedEffect(state.oauthLoginState) {
        when (val oauth = state.oauthLoginState) {
            is OAuthLoginState.Succeeded -> {
                oauthLabel = ""
                oauthRefreshMinutes = "0"
                onShowMessage(resources.getString(R.string.oauth_login_succeeded, oauth.accountLabel))
                onResetOAuth()
            }
            OAuthLoginState.Idle -> Unit
            else -> {
                addCardExpanded = true
                addMethodIndex = AddAccountMethod.CHATGPT_OAUTH.ordinal
            }
        }
    }

    if (state.credentials.isNotEmpty()) {
        SettingsGroupCard(
            title = stringResource(R.string.section_saved_accounts),
            helpBody = "${stringResource(R.string.key_security_help)}\n\n${stringResource(R.string.multi_key_help)}"
        ) {
            state.credentials.forEachIndexed { index, summary ->
                val isExpanded = expandedCredId == summary.id
                CredentialExpandableRow(
                    summary = summary,
                    expanded = isExpanded,
                    settings = state.accountSettings[summary.id]
                        ?: AccountBalanceSettings(summary.id),
                    recommendedIntervalMinutes = recommendedIntervalMinutes(summary.provider),
                    snapshotDetail = state.snapshots.firstOrNull { it.credentialId == summary.id }?.detail,
                    onToggle = {
                        expandedCredId = if (isExpanded) null else summary.id
                    },
                    onRemove = {
                        if (expandedCredId == summary.id) {
                            expandedCredId = null
                        }
                        onRemoveCredential(summary.id)
                    },
                    onSaveAccountSettings = onSaveAccountSettings
                )
                if (index < state.credentials.lastIndex) {
                    HorizontalDivider(color = aeroDividerColor())
                }
            }
        }
    }

    CollapsibleAeroCard(
        title = stringResource(R.string.accounts_add_card_title),
        expanded = addCardExpanded,
        onToggle = { addCardExpanded = !addCardExpanded },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    ) {
        SettingDropdownRow(
            label = stringResource(R.string.accounts_auth_method_label),
            options = AddAccountMethod.entries,
            selected = addMethod,
            optionLabel = { stringResource(it.labelRes) },
            onSelect = { addMethodIndex = it.ordinal }
        )

        HorizontalDivider(color = aeroDividerColor())

        when (addMethod) {
            AddAccountMethod.API_KEY -> {
                val providerHelpDetail = buildString {
                    append(providerHelp(selectedProvider))
                    if (selectedProvider == Provider.OPENAI) {
                        append("\n\n")
                        append(stringResource(R.string.openai_key_notice))
                    }
                    append("\n\n")
                    append(stringResource(R.string.api_key_cleanup_help))
                    append("\n")
                    append(stringResource(R.string.key_security_help))
                }

                SettingDropdownRow(
                    label = stringResource(R.string.accounts_provider_label),
                    options = apiProviders,
                    selected = selectedProvider,
                    optionLabel = { it.displayName },
                    optionIcon = { provider -> ProviderLogo(provider, 16) },
                    helpTitle = selectedProvider.displayName,
                    helpBody = providerHelpDetail,
                    onSelect = { provider ->
                        if (selectedProvider != provider) {
                            selectedProviderName = provider.name
                            accountLabel = ""
                            apiKey = ""
                            accountRefreshMinutes = "0"
                            showKey = false
                        }
                    }
                )

                CompactTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = selectedProvider.keyLabel,
                    placeholder = selectedProvider.keyPlaceholder,
                    visualTransformation = if (showKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(
                            onClick = { showKey = !showKey },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 26.dp)
                        ) {
                            Text(
                                text = stringResource(if (showKey) R.string.hide_key else R.string.show_key),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedProvider == Provider.OPENAI &&
                    ApiKeySanitizer.clean(apiKey).startsWith("sk-proj-")
                ) {
                    Text(
                        text = stringResource(R.string.openai_project_key_detected),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                CompactTextField(
                    value = accountLabel,
                    onValueChange = { accountLabel = it.take(12) },
                    label = stringResource(R.string.account_note),
                    placeholder = stringResource(R.string.account_note_hint),
                    modifier = Modifier.fillMaxWidth()
                )

                CollapsibleAeroSubSection(
                    title = stringResource(R.string.accounts_more_options),
                    expanded = showApiMoreOptions,
                    onToggle = { showApiMoreOptions = !showApiMoreOptions }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactTextField(
                            value = accountRefreshMinutes,
                            onValueChange = { accountRefreshMinutes = it.filter(Char::isDigit).take(4) },
                            label = stringResource(R.string.account_refresh_interval_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        HelpInfoButton(
                            title = stringResource(R.string.account_refresh_interval_label),
                            body = stringResource(
                                R.string.account_refresh_interval_help,
                                recommendedIntervalMinutes(selectedProvider)
                            )
                        )
                    }
                }

                CompactButton(
                    onClick = {
                        val minutes = parseRefreshInterval(accountRefreshMinutes)
                        accountRefreshMinutes = minutes.toString()
                        onAddApiCredential(selectedProvider, accountLabel, apiKey, minutes)
                    },
                    enabled = apiKey.isNotBlank() && !state.refreshing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.add_and_test))
                }
            }

            AddAccountMethod.CHATGPT_OAUTH -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderLogo(Provider.CHATGPT_CODEX, 22)
                    Text(
                        text = stringResource(R.string.oauth_chatgpt_card_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HelpInfoButton(
                        title = stringResource(R.string.oauth_chatgpt_card_title),
                        body = stringResource(R.string.oauth_chatgpt_card_desc)
                    )
                }

                CompactTextField(
                    value = oauthLabel,
                    onValueChange = { oauthLabel = it.take(12) },
                    label = stringResource(R.string.account_note),
                    placeholder = stringResource(R.string.account_note_hint),
                    modifier = Modifier.fillMaxWidth()
                )

                CollapsibleAeroSubSection(
                    title = stringResource(R.string.accounts_more_options),
                    expanded = showOauthOptions,
                    onToggle = { showOauthOptions = !showOauthOptions }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactTextField(
                            value = oauthRefreshMinutes,
                            onValueChange = { oauthRefreshMinutes = it.filter(Char::isDigit).take(4) },
                            label = stringResource(R.string.account_refresh_interval_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        HelpInfoButton(
                            title = stringResource(R.string.account_refresh_interval_label),
                            body = stringResource(
                                R.string.account_refresh_interval_help,
                                recommendedIntervalMinutes(Provider.CHATGPT_CODEX)
                            )
                        )
                    }
                }

                val oauthBusy = state.oauthLoginState is OAuthLoginState.BrowserPending ||
                    state.oauthLoginState is OAuthLoginState.DeviceCodePending ||
                    state.oauthLoginState is OAuthLoginState.Exchanging

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        onClick = {
                            val minutes = parseRefreshInterval(oauthRefreshMinutes)
                            oauthRefreshMinutes = minutes.toString()
                            onStartBrowserOAuth(oauthLabel, minutes)
                        },
                        enabled = !oauthBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            stringResource(R.string.oauth_login_browser),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    CompactOutlinedButton(
                        onClick = {
                            val minutes = parseRefreshInterval(oauthRefreshMinutes)
                            oauthRefreshMinutes = minutes.toString()
                            onStartDeviceCodeOAuth(oauthLabel, minutes)
                        },
                        enabled = !oauthBusy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            stringResource(R.string.oauth_login_device_code),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OAuthStatusBanner(
                    loginState = state.oauthLoginState,
                    onOpenUrl = onOpenUrl,
                    onCopyCode = { code ->
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("openai_device_code", code))
                        onShowMessage(resources.getString(R.string.oauth_device_code_copied))
                    },
                    onCancel = onCancelOAuth,
                    onDismissError = onResetOAuth
                )
            }

            AddAccountMethod.CUSTOM_JSON -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderLogo(Provider.CUSTOM_JSON, 22)
                    Text(
                        text = stringResource(R.string.custom_json_card_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    HelpInfoButton(
                        title = stringResource(R.string.custom_json_card_title),
                        body = "${stringResource(R.string.custom_json_card_desc)}\n\n${stringResource(R.string.custom_json_url_help)}"
                    )
                }

                CompactTextField(
                    value = customJsonUrl,
                    onValueChange = { customJsonUrl = it },
                    label = stringResource(R.string.custom_json_url_label),
                    placeholder = Provider.CUSTOM_JSON.keyPlaceholder,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                CompactTextField(
                    value = customJsonLabel,
                    onValueChange = { customJsonLabel = it.take(12) },
                    label = stringResource(R.string.account_note),
                    placeholder = stringResource(R.string.account_note_hint),
                    modifier = Modifier.fillMaxWidth()
                )

                CollapsibleAeroSubSection(
                    title = stringResource(R.string.accounts_more_options),
                    expanded = showCustomJsonOptions,
                    onToggle = { showCustomJsonOptions = !showCustomJsonOptions }
                ) {
                    CompactTextField(
                        value = customJsonAuth,
                        onValueChange = { customJsonAuth = it },
                        label = stringResource(R.string.custom_json_auth_label),
                        placeholder = stringResource(R.string.custom_json_auth_hint),
                        visualTransformation = if (showCustomJsonAuth) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            TextButton(
                                onClick = { showCustomJsonAuth = !showCustomJsonAuth },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 26.dp)
                            ) {
                                Text(
                                    text = stringResource(if (showCustomJsonAuth) R.string.hide_key else R.string.show_key),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactTextField(
                            value = customJsonRefreshMinutes,
                            onValueChange = { customJsonRefreshMinutes = it.filter(Char::isDigit).take(4) },
                            label = stringResource(R.string.account_refresh_interval_label),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        HelpInfoButton(
                            title = stringResource(R.string.account_refresh_interval_label),
                            body = stringResource(
                                R.string.account_refresh_interval_help,
                                recommendedIntervalMinutes(Provider.CUSTOM_JSON)
                            )
                        )
                    }
                    TextButton(
                        onClick = { showCustomJsonSchema = !showCustomJsonSchema },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 28.dp)
                    ) {
                        Text(
                            stringResource(R.string.custom_json_schema_toggle),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (showCustomJsonSchema) {
                        Text(
                            text = CUSTOM_JSON_EXAMPLE,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp)
                        )
                    }
                }

                CompactButton(
                    onClick = {
                        val minutes = parseRefreshInterval(customJsonRefreshMinutes)
                        customJsonRefreshMinutes = minutes.toString()
                        onAddCustomJsonSource(customJsonLabel, customJsonUrl, customJsonAuth, minutes)
                    },
                    enabled = customJsonUrl.isNotBlank() && !state.refreshing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.add_and_test))
                }
            }
        }
    }
}

@Composable
private fun CredentialExpandableRow(
    summary: CredentialSummary,
    expanded: Boolean,
    settings: AccountBalanceSettings,
    recommendedIntervalMinutes: Int,
    snapshotDetail: SnapshotDetail?,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onSaveAccountSettings: (AccountBalanceSettings) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderLogo(summary.provider, 24)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val title = if (summary.label.isNotBlank()) {
                        "${summary.provider.displayName} · ${summary.label}"
                    } else {
                        summary.provider.displayName
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (summary.keySuffix.isNotBlank()) {
                        AeroKeyTag(summary.keySuffix)
                    }
                }
                if (summary.needsReauth) {
                    Text(
                        text = stringResource(R.string.keystore_reauth_badge),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.accounts_configure_button),
                        onClick = onToggle
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings_tune),
                    contentDescription = stringResource(R.string.accounts_configure_button),
                    tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.delete),
                        onClick = onRemove
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            AeroSubCard(
                highlighted = true,
                contentPadding = PaddingValues(10.dp)
            ) {
                AccountAlertEditor(
                    summary = summary,
                    settings = settings,
                    recommendedIntervalMinutes = recommendedIntervalMinutes,
                    save = onSaveAccountSettings,
                    snapshotDetail = snapshotDetail
                )
            }
        }
    }
}

@Composable
private fun OAuthStatusBanner(
    loginState: OAuthLoginState,
    onOpenUrl: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onCancel: () -> Unit,
    onDismissError: () -> Unit
) {
    when (loginState) {
        OAuthLoginState.Idle, is OAuthLoginState.Succeeded -> Unit
        is OAuthLoginState.BrowserPending -> {
            AeroSubCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.oauth_waiting_browser),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactOutlinedButton(onClick = { onOpenUrl(loginState.authorizeUrl) }) {
                        Text(stringResource(R.string.oauth_reopen_browser))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            }
        }
        is OAuthLoginState.DeviceCodePending -> {
            AeroSubCard {
                Text(
                    stringResource(R.string.oauth_device_code_instructions, loginState.verificationUrl),
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = loginState.userCode,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(onClick = {
                        onCopyCode(loginState.userCode)
                        onOpenUrl(loginState.verificationUrl)
                    }) {
                        Text(stringResource(R.string.oauth_copy_and_open))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                }
            }
        }
        OAuthLoginState.Exchanging -> {
            AeroSubCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.oauth_exchanging), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        is OAuthLoginState.Failed -> {
            AeroSubCard(tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)) {
                Text(
                    text = oauthErrorMessage(loginState.kind, loginState.detail),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.labelSmall
                )
                TextButton(onClick = onDismissError) {
                    Text(stringResource(R.string.dialog_ok))
                }
            }
        }
    }
}

@Composable
private fun oauthErrorMessage(kind: OAuthLoginErrorKind, detail: String?): String {
    val base = when (kind) {
        OAuthLoginErrorKind.NETWORK -> stringResource(R.string.error_network)
        OAuthLoginErrorKind.PORT_UNAVAILABLE -> stringResource(R.string.oauth_error_port_unavailable)
        OAuthLoginErrorKind.TIMED_OUT -> stringResource(R.string.oauth_error_timeout)
        OAuthLoginErrorKind.CANCELLED -> stringResource(R.string.dialog_cancel)
        OAuthLoginErrorKind.OAUTH_REJECTED -> stringResource(R.string.oauth_error_rejected)
        OAuthLoginErrorKind.TOKEN_EXCHANGE_FAILED -> stringResource(R.string.oauth_error_exchange)
    }
    return if (detail.isNullOrBlank()) base else "$base ($detail)"
}

private fun parseRefreshInterval(raw: String): Int = raw.toIntOrNull()
    ?.let { if (it == 0) 0 else it.coerceIn(1, 1440) }
    ?: 0

private val CUSTOM_JSON_EXAMPLE = """
Plan / Quota JSON (e.g. agy bridge):
{"plan_type":"Pro","windows":[
  {"label":"Gemini","remaining_percent":82,"reset_at":1766000000},
  {"label":"Claude","remaining_percent":45,"reset_after_seconds":14400}
]}

Balance JSON:
{"balance":12.34,"currency":"USD","today_used":1.20,"note":"Bridge OK"}
""".trimIndent()
