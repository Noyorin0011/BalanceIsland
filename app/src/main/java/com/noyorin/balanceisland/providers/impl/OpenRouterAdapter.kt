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
import com.noyorin.balanceisland.providers.optDoubleOrNull
import com.noyorin.balanceisland.providers.requireDouble

class OpenRouterAdapter(
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val baseUrl: String = "https://openrouter.ai"
) : ProviderAdapter {
    override val provider = Provider.OPENROUTER
    override val recommendedRefreshIntervalMinutes = 2
    override val tracksLocalDailyUsage = false
    override val iconSpec = ProviderIconSpec(R.drawable.ic_provider_openrouter)

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val cleanBase = baseUrl.trimEnd('/')
        val data = http.getJson("$cleanBase/api/v1/credits", credential.apiKey)
            .optJSONObject("data")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_CREDIT,
                message = "Missing OpenRouter credits data"
            )
        val purchased = data.requireDouble("total_credits")
        val used = data.requireDouble("total_usage")
        val remaining = (purchased - used).coerceAtLeast(0.0)

        val keyRecords = runCatching {
            http.getJson("$cleanBase/api/v1/keys", credential.apiKey).optJSONArray("data")
        }.getOrNull()
        val dailyValues = buildList {
            if (keyRecords != null) {
                for (i in 0 until keyRecords.length()) {
                    keyRecords.optJSONObject(i)?.optDoubleOrNull("usage_daily")?.let(::add)
                }
            }
        }
        val todayUsed = dailyValues.takeIf { it.isNotEmpty() }?.sum()

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.OPENROUTER,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.Balance(purchased = purchased, used = used),
                balanceAmount = remaining,
                currencyCode = "USD",
                isManualBalance = false,
                status = SnapshotStatus.OK,
                updatedAtEpochMillis = clock.nowEpochMillis(),
                todayUsedAmount = todayUsed
            )
        )
    }
}
