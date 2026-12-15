package com.noyorin.balanceisland.di

import android.content.Context
import android.content.Intent
import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.AccountSettingsStore
import com.noyorin.balanceisland.data.BalanceAlertNotifier
import com.noyorin.balanceisland.data.BalanceRepository
import com.noyorin.balanceisland.data.DailyUsageStore
import com.noyorin.balanceisland.data.PlanResetNotifier
import com.noyorin.balanceisland.data.RefreshScheduleStore
import com.noyorin.balanceisland.data.SecureKeyStore
import com.noyorin.balanceisland.data.SnapshotStore
import com.noyorin.balanceisland.display.AppBackgroundPreferences
import com.noyorin.balanceisland.display.OverlayDisplayPreferences
import com.noyorin.balanceisland.localization.AppLanguagePreferences
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.ProviderRegistry
import com.noyorin.balanceisland.providers.impl.ChatGptCodexAdapter
import com.noyorin.balanceisland.providers.impl.CustomJsonAdapter
import com.noyorin.balanceisland.providers.impl.DeepSeekAdapter
import com.noyorin.balanceisland.providers.impl.KeyCheckAdapter
import com.noyorin.balanceisland.providers.impl.MoonshotAdapter
import com.noyorin.balanceisland.providers.impl.OpenAiApiAdapter
import com.noyorin.balanceisland.providers.impl.OpenRouterAdapter
import com.noyorin.balanceisland.providers.impl.SiliconFlowAdapter
import com.noyorin.balanceisland.providers.openai.OpenAiOAuthClient
import com.noyorin.balanceisland.providers.openai.OpenAiOAuthLoginManager
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.service.ServiceRuntimePreferences
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val clock: AppClock = SystemAppClock

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    val keyStore: SecureKeyStore = SecureKeyStore(appContext)
    val snapshotStore: SnapshotStore = SnapshotStore(appContext)
    val accountSettingsStore: AccountSettingsStore = AccountSettingsStore(appContext)
    val dailyUsageStore: DailyUsageStore = DailyUsageStore(appContext, clock)
    val refreshScheduleStore: RefreshScheduleStore = RefreshScheduleStore(appContext, clock)
    val displayPreferences: OverlayDisplayPreferences = OverlayDisplayPreferences(appContext)
    val backgroundPreferences: AppBackgroundPreferences = AppBackgroundPreferences(appContext)
    val runtimePreferences: ServiceRuntimePreferences = ServiceRuntimePreferences(appContext)

    val alertNotifier: BalanceAlertNotifier =
        BalanceAlertNotifier(appContext, accountSettingsStore, clock)
    val planResetNotifier: PlanResetNotifier =
        PlanResetNotifier(appContext, accountSettingsStore)

    val openAiOAuthClient: OpenAiOAuthClient = OpenAiOAuthClient(okHttpClient, clock)
    private val providerHttpClient: ProviderHttpClient = ProviderHttpClient(okHttpClient, clock)

    val providerRegistry: ProviderRegistry = ProviderRegistry(
        listOf(
            DeepSeekAdapter(providerHttpClient, clock),
            OpenAiApiAdapter(providerHttpClient, clock),
            ChatGptCodexAdapter(
                http = providerHttpClient,
                oauthClient = openAiOAuthClient,
                credentialVault = keyStore,
                previousSnapshotProvider = { snapshotStore.get(it) },
                clock = clock
            ),
            OpenRouterAdapter(providerHttpClient, clock),
            SiliconFlowAdapter(providerHttpClient, clock),
            MoonshotAdapter(providerHttpClient, clock),
            KeyCheckAdapter(Provider.MIMO, providerHttpClient, clock),
            KeyCheckAdapter(Provider.ANTHROPIC, providerHttpClient, clock),
            KeyCheckAdapter(Provider.GEMINI, providerHttpClient, clock),
            KeyCheckAdapter(Provider.XAI, providerHttpClient, clock),
            CustomJsonAdapter(
                http = providerHttpClient,
                previousSnapshotProvider = { snapshotStore.get(it) },
                clock = clock
            )
        )
    )

    val balanceRepository: BalanceRepository = BalanceRepository(
        keyStore = keyStore,
        snapshotStore = snapshotStore,
        accountSettings = accountSettingsStore,
        dailyUsage = dailyUsageStore,
        refreshSchedule = refreshScheduleStore,
        alertNotifier = alertNotifier,
        planResetNotifier = planResetNotifier,
        providerRegistry = providerRegistry,
        clock = clock,
        onBalanceUpdatedBroadcast = {
            appContext.sendBroadcast(
                Intent(BalanceRepository.ACTION_BALANCE_UPDATED).setPackage(appContext.packageName)
            )
        }
    )

    val openAiOAuthLoginManager: OpenAiOAuthLoginManager = OpenAiOAuthLoginManager(
        oauthClient = openAiOAuthClient,
        credentialVault = keyStore,
        accountSettingsStore = accountSettingsStore,
        balanceRepository = balanceRepository,
        clock = clock
    )

    init {
        AppLanguagePreferences.init(appContext)
        accountSettingsStore.onSettingsChanged = {
            balanceRepository.reloadFromCache()
        }
    }
}
