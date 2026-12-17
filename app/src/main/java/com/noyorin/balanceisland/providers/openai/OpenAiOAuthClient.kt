package com.noyorin.balanceisland.providers.openai

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class PkcePair(
    val verifier: String,
    val challenge: String
)

data class DeviceCodeChallenge(
    val verificationUrl: String,
    val userCode: String,
    val deviceAuthId: String,
    val intervalSeconds: Long
)

sealed interface DeviceCodePollResult {
    data class Authorized(
        val authorizationCode: String,
        val codeVerifier: String
    ) : DeviceCodePollResult

    data object Pending : DeviceCodePollResult
    data class Failed(val statusCode: Int, val message: String) : DeviceCodePollResult
}

class OAuthException(
    val statusCode: Int? = null,
    val errorCode: String? = null,
    override val message: String,
    val isPermanentReauth: Boolean = false
) : IOException(message)

class OpenAiOAuthClient(
    private val httpClient: OkHttpClient,
    private val clock: AppClock = SystemAppClock,
    issuerUrl: String = DEFAULT_ISSUER,
    private val clientId: String = DEFAULT_CLIENT_ID
) {
    private val issuer = issuerUrl.trimEnd('/')
    private val random = SecureRandom()

    fun generatePkce(): PkcePair {
        val bytes = ByteArray(64)
        random.nextBytes(bytes)
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        return PkcePair(verifier = verifier, challenge = challenge)
    }

    fun generateState(): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun buildAuthorizeUrl(
        redirectUri: String,
        pkce: PkcePair,
        state: String
    ): String {
        return "$issuer/oauth/authorize".toHttpUrl()
            .newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("scope", SCOPE)
            .addQueryParameter("code_challenge", pkce.challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("state", state)
            .addQueryParameter("id_token_add_organizations", "true")
            .addQueryParameter("codex_cli_simplified_flow", "true")
            .addQueryParameter("originator", ORIGINATOR)
            .addQueryParameter("prompt", "select_account")
            .build()
            .toString()
    }

    fun exchangeAuthorizationCode(
        code: String,
        redirectUri: String,
        codeVerifier: String
    ): OAuthTokenBundle {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", redirectUri)
            .add("client_id", clientId)
            .add("code_verifier", codeVerifier)
            .build()
        return executeTokenRequest(body, previous = null)
    }

    fun refreshTokens(current: OAuthTokenBundle): OAuthTokenBundle {
        if (current.refreshToken.isBlank()) {
            throw OAuthException(
                statusCode = 401,
                errorCode = "missing_refresh_token",
                message = "Refresh token missing",
                isPermanentReauth = true
            )
        }
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("client_id", clientId)
            .add("refresh_token", current.refreshToken)
            .build()
        return executeTokenRequest(body, previous = current)
    }

    fun requestDeviceCode(): DeviceCodeChallenge {
        val payload = JSONObject().put("client_id", clientId).toString()
        val request = Request.Builder()
            .url("$issuer/api/accounts/deviceauth/usercode")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw OAuthException(
                    statusCode = response.code,
                    message = "Device code request failed (HTTP ${response.code})"
                )
            }
            val json = JSONObject(rawBody)
            val deviceAuthId = json.optString("device_auth_id")
            val userCode = json.optString("user_code").ifBlank { json.optString("usercode") }
            if (deviceAuthId.isBlank() || userCode.isBlank()) {
                throw OAuthException(message = "Invalid device code response")
            }
            val interval = when (val rawInterval = json.opt("interval")) {
                is Number -> rawInterval.toLong()
                is String -> rawInterval.trim().toLongOrNull() ?: DEFAULT_DEVICE_INTERVAL_SEC
                else -> DEFAULT_DEVICE_INTERVAL_SEC
            }.coerceIn(MIN_DEVICE_INTERVAL_SEC, MAX_DEVICE_INTERVAL_SEC)
            return DeviceCodeChallenge(
                verificationUrl = "$issuer/codex/device",
                userCode = userCode,
                deviceAuthId = deviceAuthId,
                intervalSeconds = interval
            )
        }
    }

    fun pollDeviceCodeOnce(deviceAuthId: String, userCode: String): DeviceCodePollResult {
        val payload = JSONObject()
            .put("device_auth_id", deviceAuthId)
            .put("user_code", userCode)
            .toString()
        val request = Request.Builder()
            .url("$issuer/api/accounts/deviceauth/token")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (response.isSuccessful) {
                val json = JSONObject(rawBody)
                val authCode = json.optString("authorization_code")
                val verifier = json.optString("code_verifier")
                if (authCode.isBlank() || verifier.isBlank()) {
                    return DeviceCodePollResult.Failed(response.code, "Incomplete device token payload")
                }
                return DeviceCodePollResult.Authorized(authCode, verifier)
            }
            if (response.code == 403 || response.code == 404) {
                return DeviceCodePollResult.Pending
            }
            return DeviceCodePollResult.Failed(response.code, "HTTP ${response.code}")
        }
    }

    fun completeDeviceCodeExchange(
        authorizationCode: String,
        codeVerifier: String
    ): OAuthTokenBundle = exchangeAuthorizationCode(
        code = authorizationCode,
        redirectUri = "$issuer/deviceauth/callback",
        codeVerifier = codeVerifier
    )

    private fun executeTokenRequest(
        formBody: FormBody,
        previous: OAuthTokenBundle?
    ): OAuthTokenBundle {
        val request = Request.Builder()
            .url("$issuer/oauth/token")
            .post(formBody)
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
                val errorCode = parsed?.optString("error")?.takeIf { it.isNotBlank() }
                val description = parsed?.optString("error_description")?.takeIf { it.isNotBlank() }
                    ?: parsed?.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                val permanent = response.code in listOf(400, 401) ||
                    errorCode in PERMANENT_REAUTH_ERRORS
                throw OAuthException(
                    statusCode = response.code,
                    errorCode = errorCode,
                    message = description ?: errorCode ?: "HTTP ${response.code}",
                    isPermanentReauth = permanent
                )
            }
            val json = JSONObject(rawBody)
            val accessToken = json.optString("access_token")
            if (accessToken.isBlank()) {
                throw OAuthException(message = "Missing access_token in OAuth response")
            }
            val refreshToken = json.optString("refresh_token").ifBlank {
                previous?.refreshToken.orEmpty()
            }
            val idToken = json.optString("id_token").ifBlank {
                previous?.idToken.orEmpty()
            }
            val idClaims = OpenAiJwtParser.parse(idToken)
            val accessClaims = OpenAiJwtParser.parse(accessToken)
            val expiresIn = json.optLong("expires_in", 0L).takeIf { it > 0L }
            val expiresAt = expiresIn?.let { clock.nowEpochMillis() + it * 1_000L }
                ?: accessClaims.expiresAtEpochMillis
                ?: idClaims.expiresAtEpochMillis
                ?: previous?.expiresAtEpochMillis

            return OAuthTokenBundle(
                accessToken = accessToken,
                refreshToken = refreshToken,
                idToken = idToken,
                accountId = idClaims.chatgptAccountId
                    ?: accessClaims.chatgptAccountId
                    ?: previous?.accountId,
                email = idClaims.email
                    ?: accessClaims.email
                    ?: previous?.email,
                planType = idClaims.planType
                    ?: accessClaims.planType
                    ?: previous?.planType,
                expiresAtEpochMillis = expiresAt,
                displayName = idClaims.displayName
                    ?: accessClaims.displayName
                    ?: previous?.displayName
            )
        }
    }

    companion object {
        const val DEFAULT_ISSUER = "https://auth.openai.com"
        const val DEFAULT_CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
        const val DEFAULT_CALLBACK_PORT = 1455
        const val FALLBACK_CALLBACK_PORT = 1457
        const val SCOPE = "openid profile email offline_access"
        private const val ORIGINATOR = "codex_cli_rs"
        private const val DEFAULT_DEVICE_INTERVAL_SEC = 5L
        private const val MIN_DEVICE_INTERVAL_SEC = 3L
        private const val MAX_DEVICE_INTERVAL_SEC = 30L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val PERMANENT_REAUTH_ERRORS = setOf(
            "invalid_grant",
            "invalid_token",
            "refresh_token_reused",
            "access_denied"
        )
    }
}
