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

class DeepSeekAdapter(
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val baseUrl: String = "https://api.deepseek.com"
) : ProviderAdapter {
    override val provider = Provider.DEEPSEEK
    override val recommendedRefreshIntervalMinutes = 1
    override val tracksLocalDailyUsage = true
    override val iconSpec = ProviderIconSpec(R.drawable.ic_provider_deepseek)

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val json = http.getJson("${baseUrl.trimEnd('/')}/user/balance", credential.apiKey)
        val infos = json.optJSONArray("balance_infos")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_BALANCE,
                message = "Missing balance_infos"
            )
        if (infos.length() == 0) {
            throw ProviderApiException(
                errorKind = SnapshotErrorKind.NO_CURRENCY,
                message = "No currency info"
            )
        }
        val selected = (0 until infos.length())
            .map { infos.getJSONObject(it) }
            .firstOrNull { it.optString("currency") == "CNY" }
            ?: infos.getJSONObject(0)

        val currency = selected.optString("currency", "CNY")
        val total = selected.optString("total_balance", "0").toDoubleOrNull() ?: 0.0
        val granted = selected.optString("granted_balance", "0").toDoubleOrNull() ?: 0.0
        val toppedUp = selected.optString("topped_up_balance", "0").toDoubleOrNull() ?: 0.0
        val available = json.optBoolean("is_available", total > 0.0)

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.DEEPSEEK,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.Balance(toppedUp = toppedUp, granted = granted),
                balanceAmount = total,
                currencyCode = currency,
                isManualBalance = false,
                status = if (available) SnapshotStatus.OK else SnapshotStatus.WARNING,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }
}
