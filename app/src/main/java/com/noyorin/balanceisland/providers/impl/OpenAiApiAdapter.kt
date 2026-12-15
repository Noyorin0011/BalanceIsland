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
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Instant
import java.time.ZoneOffset

class OpenAiApiAdapter(
    private val http: ProviderHttpClient,
    private val clock: AppClock = SystemAppClock,
    private val baseUrl: String = "https://api.openai.com"
) : ProviderAdapter {
    override val provider = Provider.OPENAI
    override val recommendedRefreshIntervalMinutes = 5
    override val tracksLocalDailyUsage = false
    override val iconSpec = ProviderIconSpec(
        drawableRes = R.drawable.ic_provider_openai,
        badgeBackgroundArgb = 0xFF14161B.toInt()
    )

    override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
        val cleanBase = baseUrl.trimEnd('/')
        if (!credential.apiKey.startsWith(ADMIN_KEY_PREFIX)) {
            http.getJson("$cleanBase/v1/models", credential.apiKey)
            return ProviderFetchOutcome(
                snapshot = BalanceSnapshot(
                    provider = Provider.OPENAI,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = SnapshotDetail.KeyValid,
                    balanceAmount = null,
                    currencyCode = "USD",
                    isManualBalance = false,
                    status = SnapshotStatus.OK,
                    updatedAtEpochMillis = clock.nowEpochMillis()
                )
            )
        }

        val nowMs = clock.nowEpochMillis()
        val nowSec = nowMs / 1_000L
        val utcDate = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).toLocalDate()
        val todayStart = utcDate.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val monthStart = utcDate.withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond()

        val costsUrl = "$cleanBase/v1/organization/costs".toHttpUrl()
            .newBuilder()
            .addQueryParameter("start_time", monthStart.toString())
            .addQueryParameter("end_time", nowSec.toString())
            .addQueryParameter("bucket_width", "1d")
            .addQueryParameter("limit", "31")
            .build()

        val costsJson = http.getJson(costsUrl.toString(), credential.apiKey)
        val buckets = costsJson.optJSONArray("data")
            ?: throw ProviderApiException(
                errorKind = SnapshotErrorKind.MISSING_USAGE,
                message = "Missing costs data"
            )
        var spent = 0.0
        var todaySpent = 0.0
        for (i in 0 until buckets.length()) {
            val bucket = buckets.getJSONObject(i)
            val results = bucket.optJSONArray("results") ?: continue
            var bucketSpent = 0.0
            for (j in 0 until results.length()) {
                bucketSpent += results.getJSONObject(j)
                    .optJSONObject("amount")
                    ?.optDouble("value", 0.0) ?: 0.0
            }
            spent += bucketSpent
            if (bucket.optLong("start_time", 0L) >= todayStart) todaySpent += bucketSpent
        }

        val spendLimit = runCatching {
            http.getJson("$cleanBase/v1/organization/spend_limit", credential.apiKey)
        }.getOrNull()
        val limit = spendLimit?.optDouble("threshold_amount", Double.NaN)
            ?.takeUnless(Double::isNaN)
            ?.div(100.0)

        return if (limit != null) {
            val remaining = (limit - spent).coerceAtLeast(0.0)
            ProviderFetchOutcome(
                snapshot = BalanceSnapshot(
                    provider = Provider.OPENAI,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = SnapshotDetail.Budget(spent = spent, limit = limit),
                    balanceAmount = remaining,
                    currencyCode = "USD",
                    isManualBalance = false,
                    status = if (remaining <= limit * 0.1) SnapshotStatus.WARNING else SnapshotStatus.OK,
                    updatedAtEpochMillis = nowMs,
                    todayUsedAmount = todaySpent
                )
            )
        } else {
            ProviderFetchOutcome(
                snapshot = BalanceSnapshot(
                    provider = Provider.OPENAI,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = SnapshotDetail.MonthSpend(spent = spent),
                    balanceAmount = null,
                    currencyCode = "USD",
                    isManualBalance = false,
                    status = SnapshotStatus.OK,
                    updatedAtEpochMillis = nowMs,
                    todayUsedAmount = todaySpent
                )
            )
        }
    }

    companion object {
        private const val ADMIN_KEY_PREFIX = "sk-admin-"
    }
}
