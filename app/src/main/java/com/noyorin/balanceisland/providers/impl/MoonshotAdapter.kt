package com.noyorin.balanceisland.providers.impl

import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.providers.ProviderAdapter
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.ProviderIconSpec
import com.noyorin.balanceisland.providers.requireDouble

class MoonshotAdapter(
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val cnBaseUrl: String = "https://api.moonshot.cn",
    private val globalBaseUrl: String = "https://api.moonshot.ai"
) : ProviderAdapter {
    override val provider = Provider.MOONSHOT
    override val recommendedRefreshIntervalMinutes = 2
    override val tracksLocalDailyUsage = true
    override val iconSpec = ProviderIconSpec(
        drawableRes = R.drawable.ic_provider_kimi,
        badgeBackgroundArgb = 0xFFFFFFFF.toInt()
    )

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val (json, currency) = runCatching {
            http.getJson("${cnBaseUrl.trimEnd('/')}/v1/users/me/balance", credential.apiKey) to "CNY"
        }.getOrElse {
            http.getJson("${globalBaseUrl.trimEnd('/')}/v1/users/me/balance", credential.apiKey) to "USD"
        }
        val data = json.optJSONObject("data")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_BALANCE,
                message = "Missing Moonshot balance data"
            )
        val available = data.requireDouble("available_balance")
        val cash = data.requireDouble("cash_balance")
        val voucher = data.requireDouble("voucher_balance")

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.MOONSHOT,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.Balance(cash = cash, voucher = voucher),
                balanceAmount = available,
                currencyCode = currency,
                isManualBalance = false,
                status = if (available > 0.0) SnapshotStatus.OK else SnapshotStatus.WARNING,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }
}
