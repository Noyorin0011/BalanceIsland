package com.noyorin.balanceisland.providers.openai

import org.json.JSONObject

data class OAuthTokenBundle(
    val accessToken: String,
    val refreshToken: String,
    val idToken: String,
    val accountId: String?,
    val email: String?,
    val planType: String?,
    val expiresAtEpochMillis: Long?,
    val displayName: String? = null
) {
    fun isExpiringSoon(nowMillis: Long, bufferMillis: Long = DEFAULT_EXPIRY_BUFFER_MS): Boolean {
        val expiresAt = expiresAtEpochMillis ?: return false
        return nowMillis + bufferMillis >= expiresAt
    }

    fun resolvedDisplayName(): String? {
        val explicit = displayName?.trim()?.takeIf { it.isNotBlank() && !it.contains('@') }
        if (explicit != null) return explicit
        return OpenAiJwtParser.parse(idToken).displayName
            ?: OpenAiJwtParser.parse(accessToken).displayName
    }

    fun resolvedEmail(): String? {
        return email?.trim()?.takeIf { it.isNotBlank() }
            ?: OpenAiJwtParser.parse(idToken).email
            ?: OpenAiJwtParser.parse(accessToken).email
    }

    fun toJson(): String = JSONObject()
        .put("access_token", accessToken)
        .put("refresh_token", refreshToken)
        .put("id_token", idToken)
        .apply {
            if (!accountId.isNullOrBlank()) put("account_id", accountId)
            if (!email.isNullOrBlank()) put("email", email)
            if (!planType.isNullOrBlank()) put("plan_type", planType)
            if (!displayName.isNullOrBlank()) put("display_name", displayName)
            if (expiresAtEpochMillis != null && expiresAtEpochMillis > 0L) {
                put("expires_at_ms", expiresAtEpochMillis)
            }
        }
        .toString()

    fun safeSuffix(): String {
        val cleanId = accountId?.trim().orEmpty()
        if (cleanId.length >= 4) return cleanId.takeLast(4).uppercase()
        return maskEmail(email) ?: "OAuth"
    }

    companion object {
        private const val DEFAULT_EXPIRY_BUFFER_MS = 5L * 60_000L

        fun fromJson(raw: String): OAuthTokenBundle? = runCatching {
            val json = JSONObject(raw)
            val accessToken = json.optString("access_token").takeIf { it.isNotBlank() }
                ?: return@runCatching null
            OAuthTokenBundle(
                accessToken = accessToken,
                refreshToken = json.optString("refresh_token"),
                idToken = json.optString("id_token"),
                accountId = json.optString("account_id").takeIf { it.isNotBlank() },
                email = json.optString("email").takeIf { it.isNotBlank() },
                planType = json.optString("plan_type").takeIf { it.isNotBlank() },
                expiresAtEpochMillis = json.optLong("expires_at_ms", 0L).takeIf { it > 0L },
                displayName = if (json.isNull("display_name")) null
                else json.optString("display_name").takeIf { it.isNotBlank() }
            )
        }.getOrNull()

        fun maskEmail(email: String?): String? {
            val clean = email?.trim()?.takeIf { it.contains('@') } ?: return null
            val parts = clean.split('@', limit = 2)
            val local = parts[0]
            val domain = parts[1]
            if (local.isEmpty() || domain.isEmpty()) return null
            val visible = local.take(2)
            return "$visible***@$domain"
        }
    }
}
