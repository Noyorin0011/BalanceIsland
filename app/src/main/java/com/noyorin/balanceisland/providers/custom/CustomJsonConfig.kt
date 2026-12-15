package com.noyorin.balanceisland.providers.custom

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Locale

enum class CustomJsonValidationError {
    EMPTY_URL,
    INVALID_URL,
    PUBLIC_HTTP_NOT_ALLOWED
}

sealed interface CustomJsonParseResult {
    data class Valid(val config: CustomJsonConfig, val hostSuffix: String) : CustomJsonParseResult
    data class Invalid(val error: CustomJsonValidationError) : CustomJsonParseResult
}

/** Encrypted configuration for a user-supplied read-only JSON endpoint. */
data class CustomJsonConfig(
    val url: String,
    val authHeaderName: String? = null,
    val authHeaderValue: String? = null
) {
    fun toJson(): String = JSONObject()
        .put(KEY_URL, url)
        .apply {
            if (!authHeaderName.isNullOrBlank() && !authHeaderValue.isNullOrBlank()) {
                put(KEY_AUTH_HEADER_NAME, authHeaderName)
                put(KEY_AUTH_HEADER_VALUE, authHeaderValue)
            }
        }
        .toString()

    companion object {
        private const val KEY_URL = "url"
        private const val KEY_AUTH_HEADER_NAME = "auth_header_name"
        private const val KEY_AUTH_HEADER_VALUE = "auth_header_value"
        private val HEADER_NAME_REGEX = Regex("^[A-Za-z0-9-]+$")

        fun fromJson(raw: String): CustomJsonConfig? = runCatching {
            val json = JSONObject(raw)
            val url = json.optString(KEY_URL).trim()
            if (url.isBlank()) return@runCatching null
            CustomJsonConfig(
                url = url,
                authHeaderName = json.optString(KEY_AUTH_HEADER_NAME).takeIf { it.isNotBlank() },
                authHeaderValue = json.optString(KEY_AUTH_HEADER_VALUE).takeIf { it.isNotBlank() }
            )
        }.getOrNull()

        fun parseAndValidate(rawUrl: String, rawAuth: String?): CustomJsonParseResult {
            val trimmedUrl = rawUrl.trim()
            if (trimmedUrl.isEmpty()) {
                return CustomJsonParseResult.Invalid(CustomJsonValidationError.EMPTY_URL)
            }
            val parsedUrl = trimmedUrl.toHttpUrlOrNull()
                ?: return CustomJsonParseResult.Invalid(CustomJsonValidationError.INVALID_URL)
            if (parsedUrl.host.isBlank()) {
                return CustomJsonParseResult.Invalid(CustomJsonValidationError.INVALID_URL)
            }
            if (parsedUrl.scheme == "http" && !isLocalOrPrivateHost(parsedUrl.host)) {
                return CustomJsonParseResult.Invalid(CustomJsonValidationError.PUBLIC_HTTP_NOT_ALLOWED)
            }

            val (headerName, headerValue) = normalizeAuthHeader(rawAuth)
            val defaultPort = okhttp3.HttpUrl.defaultPort(parsedUrl.scheme)
            val hostSuffix = buildString {
                append(parsedUrl.host)
                if (parsedUrl.port != defaultPort) {
                    append(':').append(parsedUrl.port)
                }
            }.take(24)

            return CustomJsonParseResult.Valid(
                config = CustomJsonConfig(
                    url = parsedUrl.toString(),
                    authHeaderName = headerName,
                    authHeaderValue = headerValue
                ),
                hostSuffix = hostSuffix
            )
        }

        private fun normalizeAuthHeader(rawAuth: String?): Pair<String?, String?> {
            val trimmed = rawAuth?.trim().orEmpty()
            if (trimmed.isEmpty()) return null to null

            val colonIdx = trimmed.indexOf(':')
            if (colonIdx > 0) {
                val candidateName = trimmed.substring(0, colonIdx).trim()
                val candidateValue = trimmed.substring(colonIdx + 1).trim()
                if (HEADER_NAME_REGEX.matches(candidateName) && candidateValue.isNotEmpty()) {
                    return candidateName to candidateValue
                }
            }

            val token = if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
                trimmed.substring(7).trim()
            } else {
                trimmed
            }
            if (token.isEmpty()) return null to null
            return "Authorization" to "Bearer $token"
        }

        internal fun isLocalOrPrivateHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase(Locale.US).removePrefix("[").removeSuffix("]")
            if (host == "localhost" ||
                host.endsWith(".localhost") ||
                host.endsWith(".local") ||
                host.endsWith(".ts.net")
            ) {
                return true
            }
            val ipv4 = parseIpv4(host)
            if (ipv4 != null) {
                val b0 = ipv4[0]
                val b1 = ipv4[1]
                return b0 == 127 ||
                    b0 == 10 ||
                    (b0 == 172 && b1 in 16..31) ||
                    (b0 == 192 && b1 == 168) ||
                    (b0 == 100 && b1 in 64..127) ||
                    (b0 == 169 && b1 == 254)
            }
            if (host == "::1" || host == "0:0:0:0:0:0:0:1") return true
            if (host.contains(':') && (
                    host.startsWith("fc") ||
                        host.startsWith("fd") ||
                        host.startsWith("fe8") ||
                        host.startsWith("fe9") ||
                        host.startsWith("fea") ||
                        host.startsWith("feb")
                    )
            ) {
                return true
            }
            return false
        }

        private fun parseIpv4(host: String): IntArray? {
            val parts = host.split('.')
            if (parts.size != 4) return null
            val octets = IntArray(4)
            for (i in 0..3) {
                val num = parts[i].toIntOrNull() ?: return null
                if (num !in 0..255) return null
                octets[i] = num
            }
            return octets
        }
    }
}
