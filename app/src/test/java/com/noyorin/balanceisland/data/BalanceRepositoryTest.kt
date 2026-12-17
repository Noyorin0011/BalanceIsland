package com.noyorin.balanceisland.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.providers.ProviderAdapter
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderFetchOutcome
import com.noyorin.balanceisland.providers.ProviderIconSpec
import com.noyorin.balanceisland.providers.ProviderRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class BalanceRepositoryTest {
    private var nowMs = 1_700_000_000_000L
    private val clock = object : AppClock {
        override fun nowEpochMillis(): Long = nowMs
        override fun elapsedRealtimeMillis(): Long = 5_000L
        override fun currentLocalDate(): LocalDate = LocalDate.of(2026, 12, 14)
    }

    @Test
    fun refreshesMultipleAccountsConcurrentlyAndPreservesOrder() = runBlocking {
        val context = inMemoryContext()
        val vault = InMemoryVault()
        vault.addCredential(Provider.DEEPSEEK, "A", "sk-11111111")
        vault.addCredential(Provider.OPENROUTER, "B", "sk-22222222")
        vault.addCredential(Provider.SILICONFLOW, "C", "sk-33333333")

        val concurrentPeak = AtomicInteger(0)
        val active = AtomicInteger(0)

        fun slowAdapter(provider: Provider, amount: Double) = object : ProviderAdapter {
            override val provider = provider
            override val recommendedRefreshIntervalMinutes = 5
            override val tracksLocalDailyUsage = false
            override val iconSpec = ProviderIconSpec(1)
            override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
                val nowActive = active.incrementAndGet()
                concurrentPeak.accumulateAndGet(nowActive, ::maxOf)
                Thread.sleep(60)
                active.decrementAndGet()
                return ProviderFetchOutcome(
                    BalanceSnapshot(
                        provider = provider,
                        credentialId = credential.id,
                        accountLabel = credential.label,
                        keySuffix = credential.keySuffix,
                        detail = SnapshotDetail.Balance(),
                        balanceAmount = amount,
                        currencyCode = provider.defaultCurrency,
                        isManualBalance = false,
                        status = SnapshotStatus.OK,
                        updatedAtEpochMillis = clock.nowEpochMillis()
                    )
                )
            }
        }

        val repo = buildRepo(
            context = context,
            vault = vault,
            adapters = listOf(
                slowAdapter(Provider.DEEPSEEK, 10.0),
                slowAdapter(Provider.OPENROUTER, 20.0),
                slowAdapter(Provider.SILICONFLOW, 30.0)
            )
        )

        val snapshots = repo.refreshAll(force = true)
        assertEquals(listOf("A", "B", "C"), snapshots.map { it.accountLabel })
        assertEquals(listOf(10.0, 20.0, 30.0), snapshots.map { it.balanceAmount })
        assertTrue("Expected concurrent execution", concurrentPeak.get() >= 2)
    }

    @Test
    fun appliesManualBalanceOverrideAndRateLimitPreservesCachedDetail() = runBlocking {
        val context = inMemoryContext()
        val vault = InMemoryVault()
        val c1 = vault.addCredential(Provider.ANTHROPIC, "Claude", "sk-ant-111111")
        val c2 = vault.addCredential(Provider.DEEPSEEK, "DS", "sk-ds-222222")

        var dsShouldRateLimit = false
        val anthropicAdapter = object : ProviderAdapter {
            override val provider = Provider.ANTHROPIC
            override val recommendedRefreshIntervalMinutes = 15
            override val tracksLocalDailyUsage = false
            override val iconSpec = ProviderIconSpec(1)
            override fun fetch(credential: ApiCredential) = ProviderFetchOutcome(
                BalanceSnapshot(
                    provider = Provider.ANTHROPIC,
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
        val dsAdapter = object : ProviderAdapter {
            override val provider = Provider.DEEPSEEK
            override val recommendedRefreshIntervalMinutes = 1
            override val tracksLocalDailyUsage = false
            override val iconSpec = ProviderIconSpec(1)
            override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
                if (dsShouldRateLimit) {
                    throw ProviderApiException(
                        errorKind = SnapshotErrorKind.HTTP,
                        statusCode = 429,
                        retryAfterMillis = 120_000L,
                        message = "HTTP 429"
                    )
                }
                return ProviderFetchOutcome(
                    BalanceSnapshot(
                        provider = Provider.DEEPSEEK,
                        credentialId = credential.id,
                        accountLabel = credential.label,
                        keySuffix = credential.keySuffix,
                        detail = SnapshotDetail.Balance(toppedUp = 40.0, granted = 2.0),
                        balanceAmount = 42.0,
                        currencyCode = "CNY",
                        isManualBalance = false,
                        status = SnapshotStatus.OK,
                        updatedAtEpochMillis = clock.nowEpochMillis()
                    )
                )
            }
        }

        val settingsStore = AccountSettingsStore(context)
        settingsStore.save(
            AccountBalanceSettings(
                credentialId = c1.id,
                warningLine = 20.0,
                manualBalance = 15.0
            )
        )
        val repo = buildRepo(
            context = context,
            vault = vault,
            settingsStore = settingsStore,
            adapters = listOf(anthropicAdapter, dsAdapter)
        )

        val first = repo.refreshAll(force = true)
        assertTrue(first[0].isManualBalance)
        assertEquals(15.0, first[0].balanceAmount!!, 0.001)
        assertEquals(SnapshotStatus.CRITICAL, first[0].status)
        assertEquals(42.0, first[1].balanceAmount!!, 0.001)

        // Advance past 30s force spacing and trigger 429 on DeepSeek
        nowMs += 40_000L
        dsShouldRateLimit = true
        val second = repo.refreshAll(force = true, targetCredentialId = c2.id)
        val rateLimited = second[1].detail as SnapshotDetail.RateLimited
        assertEquals(SnapshotDetail.Balance(toppedUp = 40.0, granted = 2.0), rateLimited.previousDetail)
        assertEquals(SnapshotStatus.WARNING, second[1].status)
    }

    @Test
    fun resetScheduleAllowsImmediateRefreshWithinForceThrottleWindow() = runBlocking {
        val context = inMemoryContext()
        val vault = InMemoryVault()
        val cred = vault.addCredential(Provider.DEEPSEEK, "DS", "sk-ds-123456")
        val calls = AtomicInteger(0)
        val adapter = object : ProviderAdapter {
            override val provider = Provider.DEEPSEEK
            override val recommendedRefreshIntervalMinutes = 1
            override val tracksLocalDailyUsage = false
            override val iconSpec = ProviderIconSpec(1)
            override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
                val n = calls.incrementAndGet()
                return ProviderFetchOutcome(
                    BalanceSnapshot(
                        provider = Provider.DEEPSEEK,
                        credentialId = credential.id,
                        accountLabel = credential.label,
                        keySuffix = credential.keySuffix,
                        detail = SnapshotDetail.Balance(),
                        balanceAmount = n.toDouble(),
                        currencyCode = "CNY",
                        isManualBalance = false,
                        status = SnapshotStatus.OK,
                        updatedAtEpochMillis = clock.nowEpochMillis()
                    )
                )
            }
        }
        val repo = buildRepo(context = context, vault = vault, adapters = listOf(adapter))
        repo.refreshAll(force = true)
        // Within 30s, blocked unless schedule reset
        nowMs += 5_000L
        repo.refreshAll(force = true)
        assertEquals(1, calls.get())

        repo.resetSchedule(cred.id)
        repo.refreshAll(force = true, targetCredentialId = cred.id)
        assertEquals(2, calls.get())
    }

    @Test
    fun cachedHeartbeatAndThrottledRefreshDoNotDecryptCredentials() = runBlocking {
        val context = inMemoryContext()
        val vault = InMemoryVault()
        vault.addCredential(Provider.DEEPSEEK, "DS", "sk-ds-123456")
        val calls = AtomicInteger(0)
        val adapter = object : ProviderAdapter {
            override val provider = Provider.DEEPSEEK
            override val recommendedRefreshIntervalMinutes = 3
            override val tracksLocalDailyUsage = false
            override val iconSpec = ProviderIconSpec(1)
            override fun fetch(credential: ApiCredential): ProviderFetchOutcome {
                calls.incrementAndGet()
                return ProviderFetchOutcome(
                    BalanceSnapshot(
                        provider = Provider.DEEPSEEK,
                        credentialId = credential.id,
                        accountLabel = credential.label,
                        keySuffix = credential.keySuffix,
                        detail = SnapshotDetail.Balance(),
                        balanceAmount = 20.0,
                        currencyCode = "CNY",
                        isManualBalance = false,
                        status = SnapshotStatus.OK,
                        updatedAtEpochMillis = clock.nowEpochMillis()
                    )
                )
            }
        }
        val repo = buildRepo(context = context, vault = vault, adapters = listOf(adapter))

        assertEquals(0, vault.credentialsCalls.get())
        assertEquals(1, repo.cached().size)
        assertEquals(3, repo.schedulerHeartbeatMinutes(10))
        assertEquals(0, vault.credentialsCalls.get())

        repo.refreshAll(force = true)
        assertEquals(1, calls.get())
        assertEquals(1, vault.credentialsCalls.get())

        // Within 30s force spacing, no network attempt is needed so credentials() must not run.
        nowMs += 5_000L
        val throttled = repo.refreshAll(force = true)
        assertEquals(1, throttled.size)
        assertEquals(20.0, throttled[0].balanceAmount!!, 0.001)
        assertEquals(1, calls.get())
        assertEquals(1, vault.credentialsCalls.get())
    }

    private fun buildRepo(
        context: Context,
        vault: CredentialVault,
        settingsStore: AccountSettingsStore = AccountSettingsStore(context),
        adapters: List<ProviderAdapter>
    ): BalanceRepository = BalanceRepository(
        keyStore = vault,
        snapshotStore = SnapshotStore(context),
        accountSettings = settingsStore,
        dailyUsage = DailyUsageStore(context, clock),
        refreshSchedule = RefreshScheduleStore(context, clock),
        alertNotifier = BalanceAlertNotifier(context, settingsStore, clock),
        planResetNotifier = PlanResetNotifier(context, settingsStore),
        providerRegistry = ProviderRegistry(adapters),
        clock = clock
    )

    private fun inMemoryContext(): Context {
        val prefsMap = mutableMapOf<String, SharedPreferences>()
        return object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                prefsMap.getOrPut(name) { InMemorySharedPreferences() }
            override fun getPackageName(): String = "com.noyorin.balanceisland"
        }
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        inner class EditorImpl : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var cleared = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { cleared = true }
            override fun commit(): Boolean {
                if (cleared) data.clear()
                pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }

    private class InMemoryVault : CredentialVault {
        private val list = mutableListOf<ApiCredential>()
        private val flow = MutableStateFlow<List<CredentialSummary>>(emptyList())
        val credentialsCalls = AtomicInteger(0)
        override val credentialsFlow: StateFlow<List<CredentialSummary>> = flow
        override fun credentials(): List<ApiCredential> {
            credentialsCalls.incrementAndGet()
            return list.toList()
        }
        override fun summaries() = list.map { CredentialSummary(it.id, it.provider, it.label, it.keySuffix, it.authType) }
        override fun addCredential(provider: Provider, label: String, apiKey: String): ApiCredential {
            val c = ApiCredential("cred_${list.size + 1}", provider, label, apiKey, apiKey.takeLast(4))
            list.add(c)
            flow.value = summaries()
            return c
        }
        override fun addOrUpdateOAuthCredential(
            provider: Provider,
            subjectKey: String?,
            label: String,
            secretJson: String,
            keySuffix: String
        ): ApiCredential {
            val c = ApiCredential("oauth_${list.size + 1}", provider, label, secretJson, keySuffix, AuthType.OAUTH_OPENAI)
            list.add(c)
            flow.value = summaries()
            return c
        }
        override fun addOrUpdateCustomJsonCredential(
            label: String,
            configJson: String,
            urlKey: String,
            hostSuffix: String
        ): ApiCredential {
            val c = ApiCredential("json_${list.size + 1}", Provider.CUSTOM_JSON, label, configJson, hostSuffix, AuthType.CUSTOM_JSON)
            list.add(c)
            flow.value = summaries()
            return c
        }
        override fun updateCredentialSecret(id: String, newSecret: String): Boolean = true
        override fun removeCredential(id: String) {
            list.removeAll { it.id == id }
            flow.value = summaries()
        }
    }
}
