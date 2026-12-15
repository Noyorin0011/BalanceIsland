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

class SiliconFlowAdapter(
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val baseUrl: String = "https://api.siliconflow.cn"
) : ProviderAdapter {
    override val provider = Provider.SILICONFLOW
    override val recommendedRefreshIntervalMinutes = 2
    override val tracksLocalDailyUsage = true
    override val iconSpec = ProviderIconSpec(R.drawable.ic_provider_siliconflow)

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val data = http.getJson("${baseUrl.trimEnd('/')}/v1/user/info", credential.apiKey)
            .optJSONObject("data")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_ACCOUNT,
                message = "Missing SiliconFlow user data"
            )
        val total = data.optDoubleOrNull("totalBalance")
            ?: data.optDoubleOrNull("total_balance")
            ?: data.optDoubleOrNull("balance")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_RECOGNIZABLE_BALANCE,
                message = "Missing balance field"
            )
        val charged = data.optDoubleOrNull("chargeBalance") ?: data.optDoubleOrNull("charge_balance")
        val gifted = data.optDoubleOrNull("balance")

        return ProviderFetchOutcome(
            snapshot = BalanceSnapshot(
                provider = Provider.SILICONFLOW,
                credentialId = credential.id,
                accountLabel = credential.label,
                keySuffix = credential.keySuffix,
                detail = SnapshotDetail.Balance(
                    toppedUp = charged,
                    granted = gifted,
                    officialTotalFallback = charged == null && gifted == null
                ),
                balanceAmount = total,
                currencyCode = "CNY",
                isManualBalance = false,
                status = SnapshotStatus.OK,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        )
    }
}
