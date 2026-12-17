package com.noyorin.balanceisland.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONObject

object SnapshotDetailJson {
    fun encode(detail: SnapshotDetail): JSONObject = when (detail) {
        SnapshotDetail.Waiting -> JSONObject().put("type", "waiting")
        is SnapshotDetail.Balance -> JSONObject()
            .put("type", "balance")
            .putNullableDouble("toppedUp", detail.toppedUp)
            .putNullableDouble("granted", detail.granted)
            .putNullableDouble("purchased", detail.purchased)
            .putNullableDouble("used", detail.used)
            .putNullableDouble("cash", detail.cash)
            .putNullableDouble("voucher", detail.voucher)
            .put("officialTotalFallback", detail.officialTotalFallback)
            .apply {
                detail.subtitle?.takeIf { it.isNotBlank() }?.let { put("subtitle", it) }
            }
        is SnapshotDetail.Budget -> JSONObject()
            .put("type", "budget")
            .put("spent", detail.spent)
            .put("limit", detail.limit)
        is SnapshotDetail.MonthSpend -> JSONObject()
            .put("type", "month_spend")
            .put("spent", detail.spent)
        SnapshotDetail.KeyValid -> JSONObject().put("type", "key_valid")
        is SnapshotDetail.PlanQuota -> JSONObject()
            .put("type", "plan_quota")
            .put("planType", detail.planType)
            .apply {
                detail.primary?.let { put("primary", encodeWindow(it)) }
                detail.secondary?.let { put("secondary", encodeWindow(it)) }
                detail.accountHandle?.takeIf { it.isNotBlank() }?.let { put("accountHandle", it) }
            }
        is SnapshotDetail.RateLimited -> JSONObject()
            .put("type", "rate_limited")
            .put("retryAtEpochMillis", detail.retryAtEpochMillis)
            .apply {
                detail.previousDetail?.let { put("previousDetail", encode(it)) }
            }
        is SnapshotDetail.AuthExpired -> JSONObject()
            .put("type", "auth_expired")
            .apply {
                detail.reason?.let { put("reason", it) }
            }
        is SnapshotDetail.Error -> JSONObject()
            .put("type", "error")
            .put("kind", detail.kind.name)
            .apply {
                detail.httpStatus?.let { put("httpStatus", it) }
                detail.fieldName?.let { put("fieldName", it) }
                detail.rawMessage?.let { put("rawMessage", it) }
            }
        is SnapshotDetail.ManualOverride -> JSONObject()
            .put("type", "manual_override")
            .put("baseDetail", encode(detail.baseDetail))
        is SnapshotDetail.LegacyText -> JSONObject()
            .put("type", "legacy_text")
            .put("primaryText", detail.primaryText)
            .put("secondaryText", detail.secondaryText)
    }

    fun decode(json: JSONObject): SnapshotDetail = when (json.optString("type")) {
        "waiting" -> SnapshotDetail.Waiting
        "balance" -> SnapshotDetail.Balance(
            toppedUp = json.optFiniteDouble("toppedUp"),
            granted = json.optFiniteDouble("granted"),
            purchased = json.optFiniteDouble("purchased"),
            used = json.optFiniteDouble("used"),
            cash = json.optFiniteDouble("cash"),
            voucher = json.optFiniteDouble("voucher"),
            officialTotalFallback = json.optBoolean("officialTotalFallback", false),
            subtitle = json.optString("subtitle").takeIf { it.isNotBlank() }
        )
        "budget" -> SnapshotDetail.Budget(
            spent = json.optDouble("spent", 0.0),
            limit = json.optDouble("limit", 0.0)
        )
        "month_spend" -> SnapshotDetail.MonthSpend(
            spent = json.optDouble("spent", 0.0)
        )
        "key_valid" -> SnapshotDetail.KeyValid
        "plan_quota" -> SnapshotDetail.PlanQuota(
            planType = json.optString("planType", ""),
            primary = json.optJSONObject("primary")?.let(::decodeWindow),
            secondary = json.optJSONObject("secondary")?.let(::decodeWindow),
            accountHandle = if (json.isNull("accountHandle")) null
            else json.optString("accountHandle").takeIf { it.isNotBlank() }
        )
        "rate_limited" -> SnapshotDetail.RateLimited(
            retryAtEpochMillis = json.optLong("retryAtEpochMillis", 0L),
            previousDetail = json.optJSONObject("previousDetail")?.let(::decode)
        )
        "auth_expired" -> SnapshotDetail.AuthExpired(
            reason = json.optString("reason").takeIf { it.isNotBlank() }
        )
        "error" -> SnapshotDetail.Error(
            kind = runCatching {
                SnapshotErrorKind.valueOf(json.optString("kind"))
            }.getOrDefault(SnapshotErrorKind.UNKNOWN),
            httpStatus = if (json.has("httpStatus") && !json.isNull("httpStatus")) {
                json.optInt("httpStatus")
            } else {
                null
            },
            fieldName = json.optString("fieldName").takeIf { it.isNotBlank() },
            rawMessage = json.optString("rawMessage").takeIf { it.isNotBlank() }
        )
        "manual_override" -> SnapshotDetail.ManualOverride(
            baseDetail = json.optJSONObject("baseDetail")?.let(::decode) ?: SnapshotDetail.Waiting
        )
        "legacy_text" -> SnapshotDetail.LegacyText(
            primaryText = json.optString("primaryText"),
            secondaryText = json.optString("secondaryText")
        )
        else -> SnapshotDetail.Waiting
    }

    private fun encodeWindow(window: QuotaWindow): JSONObject = JSONObject()
        .put("remainingPercent", window.remainingPercent)
        .apply {
            window.resetAtEpochSeconds?.let { put("resetAtEpochSeconds", it) }
            window.windowSeconds?.let { put("windowSeconds", it) }
            window.customLabel?.takeIf { it.isNotBlank() }?.let { put("customLabel", it) }
        }

    private fun decodeWindow(json: JSONObject): QuotaWindow = QuotaWindow(
        remainingPercent = json.optInt("remainingPercent", 0).coerceIn(0, 100),
        resetAtEpochSeconds = if (json.has("resetAtEpochSeconds") && !json.isNull("resetAtEpochSeconds")) {
            json.optLong("resetAtEpochSeconds")
        } else {
            null
        },
        windowSeconds = if (json.has("windowSeconds") && !json.isNull("windowSeconds")) {
            json.optLong("windowSeconds")
        } else {
            null
        },
        customLabel = json.optString("customLabel").takeIf { it.isNotBlank() }
    )

    private fun JSONObject.putNullableDouble(key: String, value: Double?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private fun JSONObject.optFiniteDouble(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf(Double::isFinite)
}

class SnapshotStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(snapshot: BalanceSnapshot) {
        val json = JSONObject()
            .put("provider", snapshot.provider.name)
            .put("credentialId", snapshot.credentialId)
            .put("accountLabel", snapshot.accountLabel)
            .put("keySuffix", snapshot.keySuffix)
            .put("detail", SnapshotDetailJson.encode(snapshot.detail))
            .put("balanceAmount", snapshot.balanceAmount ?: JSONObject.NULL)
            .put("currencyCode", snapshot.currencyCode)
            .put("isManualBalance", snapshot.isManualBalance)
            .put("status", snapshot.status.name)
            .put("updatedAt", snapshot.updatedAtEpochMillis)
            .put("todayUsedAmount", snapshot.todayUsedAmount ?: JSONObject.NULL)
            .put("todayUsageIsEstimated", snapshot.todayUsageIsEstimated)
            .put("balancePeakAmount", snapshot.balancePeakAmount ?: JSONObject.NULL)
        prefs.edit { putString(keyFor(snapshot.credentialId), json.toString()) }
    }

    fun get(summary: CredentialSummary): BalanceSnapshot = get(
        credentialId = summary.id,
        provider = summary.provider,
        accountLabel = summary.label,
        keySuffix = summary.keySuffix
    )

    fun get(credential: ApiCredential): BalanceSnapshot = get(
        credentialId = credential.id,
        provider = credential.provider,
        accountLabel = credential.label,
        keySuffix = credential.keySuffix
    )

    private fun get(
        credentialId: String,
        provider: Provider,
        accountLabel: String,
        keySuffix: String
    ): BalanceSnapshot {
        val raw = prefs.getString(keyFor(credentialId), null)
            ?: legacySnapshot(credentialId, provider)
            ?: return BalanceSnapshot.waiting(
                credentialId = credentialId,
                provider = provider,
                accountLabel = accountLabel,
                keySuffix = keySuffix
            )
        return runCatching {
            val json = JSONObject(raw)
            val detail = json.optJSONObject("detail")?.let(SnapshotDetailJson::decode)
                ?: SnapshotDetail.LegacyText(
                    primaryText = json.optString("primaryText"),
                    secondaryText = json.optString("secondaryText")
                )
            BalanceSnapshot(
                provider = provider,
                credentialId = credentialId,
                accountLabel = accountLabel,
                keySuffix = keySuffix,
                detail = detail,
                balanceAmount = if (json.isNull("balanceAmount")) null
                else json.optDouble("balanceAmount").takeIf(Double::isFinite),
                currencyCode = json.optString("currencyCode", provider.defaultCurrency),
                isManualBalance = json.optBoolean("isManualBalance", false),
                status = runCatching {
                    SnapshotStatus.valueOf(json.getString("status"))
                }.getOrDefault(SnapshotStatus.NOT_CONFIGURED),
                updatedAtEpochMillis = json.optLong("updatedAt", 0L),
                todayUsedAmount = if (json.isNull("todayUsedAmount")) null
                else json.optDouble("todayUsedAmount").takeIf(Double::isFinite),
                todayUsageIsEstimated = json.optBoolean("todayUsageIsEstimated", false),
                balancePeakAmount = if (!json.has("balancePeakAmount") || json.isNull("balancePeakAmount")) null
                else json.optDouble("balancePeakAmount").takeIf(Double::isFinite)
            )
        }.getOrElse {
            BalanceSnapshot.waiting(
                credentialId = credentialId,
                provider = provider,
                accountLabel = accountLabel,
                keySuffix = keySuffix
            )
        }
    }

    fun remove(credentialId: String) {
        prefs.edit { remove(keyFor(credentialId)) }
    }

    private fun legacySnapshot(credentialId: String, provider: Provider): String? {
        if (!credentialId.startsWith("legacy_")) return null
        return prefs.getString("snapshot_${provider.name.lowercase()}", null)
    }

    private fun keyFor(credentialId: String) = "snapshot_$credentialId"

    companion object {
        private const val PREFS_NAME = "balance_snapshots"
    }
}
