package com.noyorin.balanceisland.data

import androidx.compose.runtime.Immutable

enum class BalanceCapability {
    DIRECT_BALANCE,
    USAGE_OR_LIMIT,
    PLAN_QUOTA,
    KEY_CHECK_ONLY
}

enum class AuthType {
    API_KEY,
    OAUTH_OPENAI,
    CUSTOM_JSON
}

enum class Provider(
    val displayName: String,
    val defaultCurrency: String,
    val keyLabel: String,
    val keyPlaceholder: String,
    val balanceCapability: BalanceCapability,
    val authType: AuthType = AuthType.API_KEY
) {
    DEEPSEEK(
        "DeepSeek", "CNY", "DeepSeek API Key", "sk-...", BalanceCapability.DIRECT_BALANCE
    ),
    OPENAI(
        "OpenAI", "USD", "OpenAI API Key", "sk-proj-... / sk-admin-...", BalanceCapability.USAGE_OR_LIMIT
    ),
    CHATGPT_CODEX(
        "ChatGPT / Codex", "", "ChatGPT OAuth", "", BalanceCapability.PLAN_QUOTA, AuthType.OAUTH_OPENAI
    ),
    OPENROUTER(
        "OpenRouter", "USD", "OpenRouter Management Key", "sk-or-...", BalanceCapability.DIRECT_BALANCE
    ),
    SILICONFLOW(
        "SiliconFlow", "CNY", "SiliconFlow API Key", "sk-...", BalanceCapability.DIRECT_BALANCE
    ),
    MOONSHOT(
        "Kimi / Moonshot", "CNY", "Moonshot API Key", "sk-...", BalanceCapability.DIRECT_BALANCE
    ),
    MIMO(
        "Xiaomi MiMo", "CNY", "MiMo API Key", "sk-...", BalanceCapability.KEY_CHECK_ONLY
    ),
    ANTHROPIC(
        "Anthropic", "USD", "Anthropic API Key", "sk-ant-...", BalanceCapability.KEY_CHECK_ONLY
    ),
    GEMINI(
        "Google Gemini", "USD", "Gemini API Key", "AQ... / AIza...", BalanceCapability.KEY_CHECK_ONLY
    ),
    XAI(
        "xAI / Grok", "USD", "xAI API Key", "xai-...", BalanceCapability.KEY_CHECK_ONLY
    ),
    CUSTOM_JSON(
        "Custom JSON", "USD", "JSON URL", "https://.../usage.json",
        BalanceCapability.DIRECT_BALANCE, AuthType.CUSTOM_JSON
    );

    val isOAuth: Boolean
        get() = authType == AuthType.OAUTH_OPENAI

    val isCustomJson: Boolean
        get() = authType == AuthType.CUSTOM_JSON
}

enum class SnapshotStatus {
    OK,
    WARNING,
    CRITICAL,
    ERROR,
    NOT_CONFIGURED
}

enum class AnomalyMode {
    ABSOLUTE,
    PERCENT,
    BOTH
}

data class ApiCredential(
    val id: String,
    val provider: Provider,
    val label: String,
    val apiKey: String,
    val keySuffix: String,
    val authType: AuthType = provider.authType
)

@Immutable
data class CredentialSummary(
    val id: String,
    val provider: Provider,
    val label: String,
    val keySuffix: String,
    val authType: AuthType = provider.authType,
    val needsReauth: Boolean = false
) {
    val displayLabel: String
        get() = label.ifBlank { keySuffix.ifBlank { provider.displayName } }
}

@Immutable
data class QuotaWindow(
    val remainingPercent: Int,
    val resetAtEpochSeconds: Long?,
    val windowSeconds: Long?,
    val customLabel: String? = null
)

enum class SnapshotErrorKind {
    MISSING_BALANCE,
    NO_CURRENCY,
    MISSING_USAGE,
    MISSING_CREDIT,
    MISSING_ACCOUNT,
    MISSING_RECOGNIZABLE_BALANCE,
    MIMO_TOKEN_PLAN_UNSUPPORTED,
    EMPTY_RESPONSE,
    MISSING_FIELD,
    NETWORK,
    HTTP,
    PARSE,
    UNKNOWN
}

@Immutable
sealed interface SnapshotDetail {
    data object Waiting : SnapshotDetail

    data class Balance(
        val toppedUp: Double? = null,
        val granted: Double? = null,
        val purchased: Double? = null,
        val used: Double? = null,
        val cash: Double? = null,
        val voucher: Double? = null,
        val officialTotalFallback: Boolean = false,
        val subtitle: String? = null
    ) : SnapshotDetail

    data class Budget(
        val spent: Double,
        val limit: Double
    ) : SnapshotDetail

    data class MonthSpend(
        val spent: Double
    ) : SnapshotDetail

    data object KeyValid : SnapshotDetail

    data class PlanQuota(
        val planType: String,
        val primary: QuotaWindow?,
        val secondary: QuotaWindow?,
        val accountHandle: String? = null
    ) : SnapshotDetail

    data class RateLimited(
        val retryAtEpochMillis: Long,
        val previousDetail: SnapshotDetail? = null
    ) : SnapshotDetail

    data class AuthExpired(
        val reason: String? = null
    ) : SnapshotDetail

    data class Error(
        val kind: SnapshotErrorKind,
        val httpStatus: Int? = null,
        val fieldName: String? = null,
        val rawMessage: String? = null
    ) : SnapshotDetail

    data class ManualOverride(
        val baseDetail: SnapshotDetail
    ) : SnapshotDetail

    data class LegacyText(
        val primaryText: String,
        val secondaryText: String
    ) : SnapshotDetail
}

@Immutable
data class BalanceSnapshot(
    val provider: Provider,
    val credentialId: String,
    val accountLabel: String,
    val keySuffix: String,
    val detail: SnapshotDetail,
    val balanceAmount: Double?,
    val currencyCode: String,
    val isManualBalance: Boolean,
    val status: SnapshotStatus,
    val updatedAtEpochMillis: Long,
    val todayUsedAmount: Double? = null,
    val todayUsageIsEstimated: Boolean = false,
    val balancePeakAmount: Double? = null
) {
    val accountDisplayLabel: String
        get() = accountLabel.ifBlank { keySuffix.ifBlank { provider.displayName } }

    companion object {
        fun waiting(credential: ApiCredential): BalanceSnapshot = waiting(
            credentialId = credential.id,
            provider = credential.provider,
            accountLabel = credential.label,
            keySuffix = credential.keySuffix
        )

        fun waiting(
            credentialId: String,
            provider: Provider,
            accountLabel: String,
            keySuffix: String
        ): BalanceSnapshot = BalanceSnapshot(
            provider = provider,
            credentialId = credentialId,
            accountLabel = accountLabel,
            keySuffix = keySuffix,
            detail = SnapshotDetail.Waiting,
            balanceAmount = null,
            currencyCode = provider.defaultCurrency,
            isManualBalance = false,
            status = SnapshotStatus.NOT_CONFIGURED,
            updatedAtEpochMillis = 0L
        )
    }
}

@Immutable
data class AccountBalanceSettings(
    val credentialId: String,
    /** 0 follows the provider-specific automatic policy. */
    val refreshIntervalMinutes: Int = 0,
    val alertEnabled: Boolean = true,
    val warningLine: Double = 20.0,
    val dropStep: Double = 5.0,
    val manualBalance: Double? = null,
    val anomalyEnabled: Boolean = false,
    val anomalyThreshold: Double = 50.0,
    val anomalyPercentThreshold: Double = 50.0,
    val anomalyMode: AnomalyMode = AnomalyMode.BOTH,
    val anomalyCooldownMinutes: Int = 1440,
    val planResetAlertEnabled: Boolean = false
)

data class BalanceAlertState(
    val lastNotifiedAmount: Double?,
    val lastLevel: Int,
    val lastSeenAmount: Double? = null,
    val lastAnomalyAtEpochMillis: Long? = null
)
