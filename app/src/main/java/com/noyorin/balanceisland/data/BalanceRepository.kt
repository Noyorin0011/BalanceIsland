package com.noyorin.balanceisland.data

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.domain.policy.BalanceAlertPolicy
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderRegistry
import com.noyorin.balanceisland.providers.openai.OAuthException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException

class BalanceRepository(
    private val keyStore: CredentialVault,
    private val snapshotStore: SnapshotStore,
    private val accountSettings: AccountSettingsStore,
    private val dailyUsage: DailyUsageStore,
    private val refreshSchedule: RefreshScheduleStore,
    private val alertNotifier: BalanceAlertNotifier,
    private val planResetNotifier: PlanResetNotifier,
    private val providerRegistry: ProviderRegistry,
    private val clock: AppClock = SystemAppClock,
    private val onBalanceUpdatedBroadcast: () -> Unit = {}
) {
    private val refreshMutex = Mutex()
    private val _snapshotsFlow by lazy { MutableStateFlow(computeCached()) }
    val snapshotsFlow: StateFlow<List<BalanceSnapshot>> get() = _snapshotsFlow.asStateFlow()

    suspend fun refreshAll(
        force: Boolean = false,
        targetCredentialId: String? = null
    ): List<BalanceSnapshot> = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val summaries = keyStore.credentialsFlow.value.filterNot { it.needsReauth }
            val needsAnyNetworkAttempt = summaries.any { summary ->
                (targetCredentialId == null || summary.id == targetCredentialId) &&
                    refreshSchedule.shouldAttempt(summary.id, force)
            }
            val outcomes = if (!needsAnyNetworkAttempt) {
                summaries.map { summary ->
                    val isTarget = targetCredentialId == null || summary.id == targetCredentialId
                    if (isTarget && refreshSchedule.isRateLimited(summary.id)) {
                        ProviderFetchOutcome(
                            rateLimitedSnapshot(summary, refreshSchedule.rateLimitUntil(summary.id))
                        )
                    } else {
                        ProviderFetchOutcome(snapshotStore.get(summary))
                    }
                }
            } else {
                val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
                coroutineScope {
                    keyStore.credentials().map { credential ->
                        async {
                            if (targetCredentialId != null && credential.id != targetCredentialId) {
                                ProviderFetchOutcome(snapshotStore.get(credential))
                            } else {
                                semaphore.withPermit {
                                    refreshOne(credential, force)
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            val rawSnapshots = outcomes.map { it.snapshot }
            rawSnapshots.forEach(snapshotStore::save)

            val result = rawSnapshots.map(::applyUserSettings)
            result.forEach(alertNotifier::evaluate)
            outcomes.forEach { outcome ->
                if (outcome.planResetEvents.isNotEmpty()) {
                    planResetNotifier.notifyIfEnabled(
                        credentialId = outcome.snapshot.credentialId,
                        accountDisplayLabel = outcome.snapshot.accountDisplayLabel,
                        events = outcome.planResetEvents
                    )
                }
            }

            _snapshotsFlow.value = result
            onBalanceUpdatedBroadcast()
            result
        }
    }

    fun cached(): List<BalanceSnapshot> = computeCached()

    fun reloadFromCache(): List<BalanceSnapshot> = computeCached().also {
        _snapshotsFlow.value = it
    }

    fun resetSchedule(credentialId: String) {
        refreshSchedule.remove(credentialId)
    }

    fun schedulerHeartbeatMinutes(configuredMinutes: Int): Int {
        val accountIntervals = keyStore.credentialsFlow.value.map {
            effectiveRefreshIntervalMinutes(it.id, it.provider)
        }
        return (accountIntervals + configuredMinutes.coerceIn(1, 1_440)).minOrNull() ?: 1
    }

    fun removeCached(credentialId: String) {
        snapshotStore.remove(credentialId)
        dailyUsage.remove(credentialId)
        refreshSchedule.remove(credentialId)
        planResetNotifier.remove(credentialId)
        reloadFromCache()
    }

    private fun computeCached(): List<BalanceSnapshot> = keyStore.credentialsFlow.value
        .filterNot { it.needsReauth }
        .map(snapshotStore::get)
        .map(::hydrateBalancePeak)
        .map(::applyUserSettings)

    private fun hydrateBalancePeak(snapshot: BalanceSnapshot): BalanceSnapshot {
        val balance = snapshot.balanceAmount ?: return snapshot
        if (snapshot.balancePeakAmount != null || snapshot.isManualBalance) return snapshot
        val peak = dailyUsage.peekPeakBalance(snapshot.credentialId) ?: return snapshot
        return snapshot.copy(balancePeakAmount = maxOf(peak, balance))
    }

    private fun refreshOne(credential: ApiCredential, force: Boolean): ProviderFetchOutcome {
        val intervalMinutes = effectiveRefreshIntervalMinutes(credential)
        if (!refreshSchedule.shouldAttempt(credential.id, force)) {
            return if (refreshSchedule.isRateLimited(credential.id)) {
                ProviderFetchOutcome(
                    rateLimitedSnapshot(credential, refreshSchedule.rateLimitUntil(credential.id))
                )
            } else {
                ProviderFetchOutcome(snapshotStore.get(credential))
            }
        }
        refreshSchedule.markAttempt(credential.id)

        val adapter = providerRegistry.adapterFor(credential.provider)
        val outcome = try {
            adapter.fetch(credential)
        } catch (throwable: Throwable) {
            if (throwable is ProviderApiException && throwable.statusCode == 429) {
                val retryAt = refreshSchedule.recordRateLimit(
                    credentialId = credential.id,
                    intervalMinutes = intervalMinutes,
                    retryAfterMillis = throwable.retryAfterMillis
                )
                return ProviderFetchOutcome(rateLimitedSnapshot(credential, retryAt))
            }
            refreshSchedule.recordFailure(credential.id, intervalMinutes)
            val detail = when (throwable) {
                is OAuthException -> if (throwable.isPermanentReauth) {
                    SnapshotDetail.AuthExpired(throwable.message)
                } else {
                    SnapshotDetail.Error(
                        kind = SnapshotErrorKind.HTTP,
                        httpStatus = throwable.statusCode,
                        rawMessage = throwable.message
                    )
                }
                is ProviderApiException -> SnapshotDetail.Error(
                    kind = throwable.errorKind,
                    httpStatus = throwable.statusCode,
                    fieldName = throwable.fieldName,
                    rawMessage = throwable.message
                )
                is IOException -> SnapshotDetail.Error(
                    kind = SnapshotErrorKind.NETWORK,
                    rawMessage = throwable.message
                )
                else -> SnapshotDetail.Error(
                    kind = SnapshotErrorKind.UNKNOWN,
                    rawMessage = throwable.message?.take(100)
                )
            }
            return ProviderFetchOutcome(
                BalanceSnapshot(
                    provider = credential.provider,
                    credentialId = credential.id,
                    accountLabel = credential.label,
                    keySuffix = credential.keySuffix,
                    detail = detail,
                    balanceAmount = null,
                    currencyCode = credential.provider.defaultCurrency,
                    isManualBalance = false,
                    status = SnapshotStatus.ERROR,
                    updatedAtEpochMillis = clock.nowEpochMillis()
                )
            )
        }

        refreshSchedule.recordSuccess(credential.id, intervalMinutes)
        val withDaily = if (adapter.tracksLocalDailyUsage) {
            attachDailyUsage(outcome.snapshot)
        } else {
            outcome.snapshot
        }
        return outcome.copy(snapshot = withDaily)
    }

    private fun effectiveRefreshIntervalMinutes(credential: ApiCredential): Int =
        effectiveRefreshIntervalMinutes(credential.id, credential.provider)

    private fun effectiveRefreshIntervalMinutes(credentialId: String, provider: Provider): Int {
        val configured = accountSettings.get(credentialId).refreshIntervalMinutes
        return if (configured > 0) {
            configured
        } else {
            providerRegistry.recommendedRefreshIntervalMinutes(provider)
        }
    }

    private fun rateLimitedSnapshot(
        credential: ApiCredential,
        retryAtEpochMillis: Long
    ): BalanceSnapshot = rateLimitedSnapshot(
        cached = snapshotStore.get(credential),
        provider = credential.provider,
        credentialId = credential.id,
        accountLabel = credential.label,
        keySuffix = credential.keySuffix,
        retryAtEpochMillis = retryAtEpochMillis
    )

    private fun rateLimitedSnapshot(
        summary: CredentialSummary,
        retryAtEpochMillis: Long
    ): BalanceSnapshot = rateLimitedSnapshot(
        cached = snapshotStore.get(summary),
        provider = summary.provider,
        credentialId = summary.id,
        accountLabel = summary.label,
        keySuffix = summary.keySuffix,
        retryAtEpochMillis = retryAtEpochMillis
    )

    private fun rateLimitedSnapshot(
        cached: BalanceSnapshot,
        provider: Provider,
        credentialId: String,
        accountLabel: String,
        keySuffix: String,
        retryAtEpochMillis: Long
    ): BalanceSnapshot {
        return if (cached.updatedAtEpochMillis > 0L) {
            val baseDetail = (cached.detail as? SnapshotDetail.RateLimited)?.previousDetail
                ?: cached.detail
            cached.copy(
                detail = SnapshotDetail.RateLimited(
                    retryAtEpochMillis = retryAtEpochMillis,
                    previousDetail = baseDetail
                ),
                status = when (cached.status) {
                    SnapshotStatus.CRITICAL -> SnapshotStatus.CRITICAL
                    else -> SnapshotStatus.WARNING
                }
            )
        } else {
            BalanceSnapshot(
                provider = provider,
                credentialId = credentialId,
                accountLabel = accountLabel,
                keySuffix = keySuffix,
                detail = SnapshotDetail.RateLimited(
                    retryAtEpochMillis = retryAtEpochMillis,
                    previousDetail = null
                ),
                balanceAmount = null,
                currencyCode = provider.defaultCurrency,
                isManualBalance = false,
                status = SnapshotStatus.WARNING,
                updatedAtEpochMillis = clock.nowEpochMillis()
            )
        }
    }

    private fun applyUserSettings(raw: BalanceSnapshot): BalanceSnapshot {
        if (raw.provider.balanceCapability == BalanceCapability.PLAN_QUOTA ||
            raw.detail is SnapshotDetail.PlanQuota
        ) {
            return raw
        }
        val settings = accountSettings.get(raw.credentialId)
        val amount = settings.manualBalance ?: raw.balanceAmount
        val status = when {
            !settings.alertEnabled ->
                if (settings.manualBalance != null) SnapshotStatus.OK else raw.status
            amount == null -> raw.status
            amount <= settings.warningLine -> SnapshotStatus.CRITICAL
            amount <= settings.warningLine * BalanceAlertPolicy.NEAR_LINE_MULTIPLIER ->
                SnapshotStatus.WARNING
            else -> raw.status
        }
        if (settings.manualBalance == null) return raw.copy(status = status)

        return raw.copy(
            detail = SnapshotDetail.ManualOverride(raw.detail),
            balanceAmount = settings.manualBalance,
            isManualBalance = true,
            todayUsedAmount = null,
            todayUsageIsEstimated = false,
            balancePeakAmount = null,
            status = status
        )
    }

    private fun attachDailyUsage(snapshot: BalanceSnapshot): BalanceSnapshot {
        if (snapshot.status == SnapshotStatus.ERROR || snapshot.balanceAmount == null) return snapshot
        val usage = dailyUsage.recordState(snapshot.credentialId, snapshot.balanceAmount)
        return snapshot.copy(
            todayUsedAmount = usage.usedToday,
            todayUsageIsEstimated = true,
            balancePeakAmount = usage.peakBalance
        )
    }

    companion object {
        private const val MAX_CONCURRENT_REQUESTS = 4
        const val ACTION_BALANCE_UPDATED = "com.noyorin.balanceisland.BALANCE_UPDATED"
    }
}
