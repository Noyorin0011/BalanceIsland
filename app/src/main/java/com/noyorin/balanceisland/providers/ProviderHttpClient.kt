package com.noyorin.balanceisland.providers

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.core.clock.SystemAppClock
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.domain.policy.RefreshBackoffPolicy
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class ProviderApiException(
    val errorKind: SnapshotErrorKind,
    val statusCode: Int? = null,
    val retryAfterMillis: Long? = null,
    val fieldName: String? = null,
    override val message: String
) : Exception(message)

class ProviderHttpClient(
    private val client: OkHttpClient,
    private val clock: AppClock = SystemAppClock
) {
    fun getJson(url: String, bearerToken: String): JSONObject =
        getJson(url, mapOf("Authorization" to "Bearer $bearerToken"))

    fun getJson(url: String, headers: Map<String, String>): JSONObject {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    val json = JSONObject(body)
                    json.optJSONObject("error")?.optString("message")
                        ?: json.optString("detail")
                }.getOrNull().orEmpty()
                throw ProviderApiException(
                    errorKind = SnapshotErrorKind.HTTP,
                    statusCode = response.code,
                    retryAfterMillis = response.header("Retry-After")?.let {
                        RefreshBackoffPolicy.parseRetryAfterMillis(it, clock.nowEpochMillis())
                    },
                    message = if (message.isBlank()) "HTTP ${response.code}" else "HTTP ${response.code}: $message"
                )
            }
            if (body.isBlank()) {
                throw ProviderApiException(
                    errorKind = SnapshotErrorKind.EMPTY_RESPONSE,
                    message = "Empty response"
                )
            }
            JSONObject(body)
        }
    }
}

fun JSONObject.requireDouble(name: String): Double = optDoubleOrNull(name)
    ?: throw ProviderApiException(
        errorKind = SnapshotErrorKind.MISSING_FIELD,
        fieldName = name,
        message = "Missing field: $name"
    )

fun JSONObject.optDoubleOrNull(name: String): Double? {
    if (!has(name) || isNull(name)) return null
    return when (val value = opt(name)) {
        is Number -> value.toDouble().takeIf(Double::isFinite)
        is String -> value.toDoubleOrNull()?.takeIf(Double::isFinite)
        else -> null
    }
}
