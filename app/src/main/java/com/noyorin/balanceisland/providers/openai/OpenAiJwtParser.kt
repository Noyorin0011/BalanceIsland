package com.noyorin.balanceisland.providers.openai

import org.json.JSONObject
import java.util.Base64

data class OpenAiJwtClaims(
    val email: String? = null,
    val chatgptAccountId: String? = null,
    val chatgptUserId: String? = null,
    val planType: String? = null,
    val expiresAtEpochMillis: Long? = null,
    val displayName: String? = null
)

object OpenAiJwtParser {
    private const val PROFILE_CLAIM = "https://api.openai.com/profile"
    private const val AUTH_CLAIM = "https://api.openai.com/auth"
    private val DISPLAY_NAME_KEYS = listOf("name", "preferred_username", "nickname", "given_name")

    fun parse(jwt: String?): OpenAiJwtClaims {
        if (jwt.isNullOrBlank()) return OpenAiJwtClaims()
        val parts = jwt.split('.')
        if (parts.size < 2) return OpenAiJwtClaims()
        return runCatching {
            val payloadBytes = Base64.getUrlDecoder().decode(parts[1])
            val payload = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val profile = payload.optJSONObject(PROFILE_CLAIM)
            val auth = payload.optJSONObject(AUTH_CLAIM)
            val email = payload.optNonBlankString("email")
                ?: profile?.optNonBlankString("email")
            val accountId = auth?.optNonBlankString("chatgpt_account_id")
            val userId = auth?.optNonBlankString("chatgpt_user_id")
                ?: payload.optNonBlankString("sub")
            val planType = auth?.optNonBlankString("chatgpt_plan_type")
            val expSeconds = payload.optLong("exp", 0L).takeIf { it > 0L }
            val displayName = extractDisplayName(payload, profile)
            OpenAiJwtClaims(
                email = email,
                chatgptAccountId = accountId,
                chatgptUserId = userId,
                planType = planType,
                expiresAtEpochMillis = expSeconds?.times(1_000L),
                displayName = displayName
            )
        }.getOrDefault(OpenAiJwtClaims())
    }

    private fun extractDisplayName(payload: JSONObject, profile: JSONObject?): String? {
        for (key in DISPLAY_NAME_KEYS) {
            val candidate = payload.optNonEmailString(key) ?: profile?.optNonEmailString(key)
            if (candidate != null) return candidate
        }
        return null
    }

    private fun JSONObject.optNonBlankString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotBlank() }
    }

    private fun JSONObject.optNonEmailString(key: String): String? =
        optNonBlankString(key)?.takeIf { !it.contains('@') }
}
