package com.noyorin.balanceisland.providers

import com.noyorin.balanceisland.data.AuthType
import com.noyorin.balanceisland.data.BalanceCapability
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.display.ProviderDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRegistryTest {
    @Test
    fun allProvidersHaveIconsAndPositiveRecommendedIntervals() {
        assertEquals(11, Provider.entries.size)
        Provider.entries.forEach { provider ->
            val icon = ProviderRegistry.iconSpec(provider)
            assertTrue(icon.drawableRes != 0)
            assertTrue(ProviderRegistry.defaultRecommendedInterval(provider) > 0)
        }
        assertEquals(AuthType.OAUTH_OPENAI, Provider.CHATGPT_CODEX.authType)
        assertEquals(BalanceCapability.PLAN_QUOTA, Provider.CHATGPT_CODEX.balanceCapability)
        assertEquals(Provider.CHATGPT_CODEX, ProviderDisplayMode.PIN_CHATGPT_CODEX.provider)
        assertEquals(AuthType.CUSTOM_JSON, Provider.CUSTOM_JSON.authType)
        assertEquals(Provider.CUSTOM_JSON, ProviderDisplayMode.PIN_CUSTOM_JSON.provider)
    }

    @Test
    fun everyProviderHasAPinDisplayMode() {
        val pinnedProviders = ProviderDisplayMode.entries.mapNotNull { it.provider }.toSet()
        assertEquals(Provider.entries.toSet(), pinnedProviders)
    }
}
