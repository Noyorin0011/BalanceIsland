package com.noyorin.balanceisland.service

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.domain.overlay.DisplayTextFormatter

data class BalanceChangeItem(
    val providerName: String,
    val accountLabel: String,
    val previousDisplay: String,
    val currentDisplay: String
)

class OverlayChangeTracker(
    private val clock: AppClock = SystemAppClock
) {
    private var lastObserved: Map<String, ObservedValue> = emptyMap()
    var lastChangeElapsedMillis: Long = clock.elapsedRealtimeMillis()
        private set

    fun markActive() {
        lastChangeElapsedMillis = clock.elapsedRealtimeMillis()
    }

    fun resetBaseline() {
        lastObserved = emptyMap()
        lastChangeElapsedMillis = clock.elapsedRealtimeMillis()
    }

    fun observe(snapshots: List<BalanceSnapshot>): List<BalanceChangeItem> {
        val current = snapshots.associate { snapshot ->
            snapshot.credentialId to ObservedValue(
                comparableKey = comparableKey(snapshot),
                displayValue = displayValue(snapshot),
                providerName = snapshot.provider.displayName,
                accountLabel = snapshot.accountDisplayLabel
            )
        }
        if (lastObserved.isEmpty() || current.keys != lastObserved.keys) {
            lastObserved = current
            lastChangeElapsedMillis = clock.elapsedRealtimeMillis()
            return emptyList()
        }
        val changes = current.mapNotNull { (credentialId, value) ->
            val previous = lastObserved[credentialId] ?: return@mapNotNull null
            if (previous.comparableKey == value.comparableKey) {
                null
            } else {
                BalanceChangeItem(
                    providerName = value.providerName,
                    accountLabel = value.accountLabel,
                    previousDisplay = previous.displayValue,
                    currentDisplay = value.currentDisplayOr(value.displayValue)
                )
            }
        }
        lastObserved = current
        if (changes.isNotEmpty()) {
            lastChangeElapsedMillis = clock.elapsedRealtimeMillis()
        }
        return changes
    }

    private fun ObservedValue.currentDisplayOr(fallback: String): String = displayValue.ifBlank { fallback }

    private fun comparableKey(snapshot: BalanceSnapshot): String {
        snapshot.balanceAmount?.takeIf(Double::isFinite)?.let {
            return "number:${java.lang.Double.doubleToLongBits(it)}"
        }
        return when (val detail = snapshot.detail) {
            is SnapshotDetail.PlanQuota -> {
                "plan:${detail.primary?.remainingPercent}:${detail.secondary?.remainingPercent}"
            }
            is SnapshotDetail.LegacyText -> "text:${detail.primaryText}"
            else -> "detail:${detail::class.simpleName}:${snapshot.status.name}"
        }
    }

    private fun displayValue(snapshot: BalanceSnapshot): String {
        snapshot.balanceAmount?.takeIf(Double::isFinite)?.let {
            return DisplayTextFormatter.currencyAmount(snapshot.currencyCode, it)
        }
        return when (val detail = snapshot.detail) {
            is SnapshotDetail.PlanQuota -> buildString {
                detail.primary?.let { append("${it.remainingPercent}%") }
                detail.secondary?.let {
                    if (isNotEmpty()) append(" / ")
                    append("${it.remainingPercent}%")
                }
            }.ifBlank { "--" }
            is SnapshotDetail.LegacyText -> detail.primaryText
            else -> snapshot.status.name
        }
    }

    private data class ObservedValue(
        val comparableKey: String,
        val displayValue: String,
        val providerName: String,
        val accountLabel: String
    )
}
