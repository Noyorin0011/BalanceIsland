package com.noyorin.balanceisland.providers

import androidx.annotation.DrawableRes
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.domain.plan.PlanResetEvent

data class ProviderIconSpec(
    @DrawableRes val drawableRes: Int,
    val badgeBackgroundArgb: Int? = null
)

data class ProviderFetchOutcome(
    val snapshot: BalanceSnapshot,
    val planResetEvents: List<PlanResetEvent> = emptyList()
)

interface ProviderAdapter {
    val provider: Provider
    val recommendedRefreshIntervalMinutes: Int
    val tracksLocalDailyUsage: Boolean
    val iconSpec: ProviderIconSpec
    fun fetch(credential: ApiCredential): ProviderFetchOutcome
}
