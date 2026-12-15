package com.noyorin.balanceisland.providers

import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.data.Provider

class ProviderRegistry(adapters: List<ProviderAdapter>) {
    private val map = adapters.associateBy { it.provider }

    fun adapterFor(provider: Provider): ProviderAdapter = map[provider]
        ?: error("Missing adapter for provider $provider")

    fun recommendedRefreshIntervalMinutes(provider: Provider): Int =
        map[provider]?.recommendedRefreshIntervalMinutes
            ?: defaultRecommendedInterval(provider)

    companion object {
        fun defaultRecommendedInterval(provider: Provider): Int = when (provider) {
            Provider.DEEPSEEK -> 1
            Provider.OPENAI,
            Provider.CHATGPT_CODEX -> 5
            Provider.OPENROUTER,
            Provider.SILICONFLOW,
            Provider.MOONSHOT,
            Provider.CUSTOM_JSON -> 2
            Provider.MIMO,
            Provider.ANTHROPIC,
            Provider.GEMINI,
            Provider.XAI -> 15
        }

        fun iconSpec(provider: Provider): ProviderIconSpec = when (provider) {
            Provider.DEEPSEEK -> ProviderIconSpec(R.drawable.ic_provider_deepseek)
            Provider.OPENAI,
            Provider.CHATGPT_CODEX -> ProviderIconSpec(
                drawableRes = R.drawable.ic_provider_openai,
                badgeBackgroundArgb = 0xFF14161B.toInt()
            )
            Provider.OPENROUTER -> ProviderIconSpec(R.drawable.ic_provider_openrouter)
            Provider.SILICONFLOW -> ProviderIconSpec(R.drawable.ic_provider_siliconflow)
            Provider.MOONSHOT -> ProviderIconSpec(
                drawableRes = R.drawable.ic_provider_kimi,
                badgeBackgroundArgb = 0xFFFFFFFF.toInt()
            )
            Provider.MIMO -> ProviderIconSpec(R.drawable.ic_provider_mimo)
            Provider.ANTHROPIC -> ProviderIconSpec(R.drawable.ic_provider_anthropic)
            Provider.GEMINI -> ProviderIconSpec(R.drawable.ic_provider_gemini)
            Provider.XAI -> ProviderIconSpec(
                drawableRes = R.drawable.ic_provider_xai,
                badgeBackgroundArgb = 0xFF14161B.toInt()
            )
            Provider.CUSTOM_JSON -> ProviderIconSpec(
                drawableRes = R.drawable.ic_provider_custom_json,
                badgeBackgroundArgb = 0xFF1F2937.toInt()
            )
        }
    }
}
