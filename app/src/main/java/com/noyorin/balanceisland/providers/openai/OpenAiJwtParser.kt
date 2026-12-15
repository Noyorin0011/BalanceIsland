package com.noyorin.balanceisland.providers.openai

import org.json.JSONObject
import java.util.Base64

data class OpenAiJwtClaims(
    val email: String? = null,
    val chatgptAccountId: String? = null,
    val chatgptUserId: String? = null,
    val planType: String? = null,
    val expiresAtEpochMillis: Long? = null
)

object OpenAiJwtParser {
    private const val PROFILE_CLAIM = "https://api.openai.com/profile"
    private const val AUTH_CLAIM = "https://api.openai.com/auth"

    fun parse(jwt: String?): OpenAiJwtClaims {
        if (jwt.isNullOrBlank()) return OpenAiJwtClaims()
        val parts = jwt.split('.')
        if (parts.size < 2) return OpenAiJwtClaims()
        return runCatching {
            val payloadBytes = Base64.getUrlDecoder().decode(parts[1])
            val payload = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val profile = payload.optJSONObject(PROFILE_CLAIM)
            val auth = payload.optJSONObject(AUTH_CLAIM)
            val email = payload.optString("email").takeIf { it.isNotBlank() }
                ?: profile?.optString("email")?.takeIf { it.isNotBlank() }
            val accountId = auth?.optString("chatgpt_account_id")?.takeIf { it.isNotBlank() }
            val userId = auth?.optString("chatgpt_user_id")?.takeIf { it.isNotBlank() }
                ?: payload.optString("sub").takeIf { it.isNotBlank() }
            val planType = auth?.optString("chatgpt_plan_type")?.takeIf { it.isNotBlank() }
            val expSeconds = payload.optLong("exp", 0L).takeIf { it > 0L }
            OpenAiJwtClaims(
                email = email,
                chatgptAccountId = accountId,
                chatgptUserId = userId,
                planType = planType,
                expiresAtEpochMillis = expSeconds?.times(1_000L)
            )
        }.getOrDefault(OpenAiJwtClaims())
    }
}
