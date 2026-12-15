package com.noyorin.balanceisland.providers.openai

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface LoopbackCallbackResult {
    data class Success(val code: String) : LoopbackCallbackResult
    data class OAuthError(val error: String, val description: String?) : LoopbackCallbackResult
    data object Cancelled : LoopbackCallbackResult
    data object TimedOut : LoopbackCallbackResult
}

/**
 * Ephemeral HTTP loopback callback listener bound strictly to 127.0.0.1.
 * Follows OpenAI Codex CLI's redirect URI ports (1455 with 1457 fallback).
 */
class OpenAiLoopbackCallbackServer(
    preferredPort: Int = OpenAiOAuthClient.DEFAULT_CALLBACK_PORT,
    fallbackPort: Int = OpenAiOAuthClient.FALLBACK_CALLBACK_PORT
) : AutoCloseable {
    private val serverSocket: ServerSocket = bind(preferredPort, fallbackPort)
    val port: Int get() = serverSocket.localPort
    val redirectUri: String get() = "http://127.0.0.1:$port/auth/callback"

    fun awaitCallback(
        expectedState: String,
        timeoutMillis: Long = 5L * 60_000L,
        returnDeepLink: String = "balanceisland://oauth-complete",
        successTitle: String = "Sign-in complete",
        successBody: String = "You can return to Balance Island.",
        returnButtonLabel: String = "Return to Balance Island",
        errorTitle: String = "Sign-in failed"
    ): LoopbackCallbackResult {
        val deadline = System.currentTimeMillis() + timeoutMillis
        serverSocket.soTimeout = 1_000
        while (System.currentTimeMillis() < deadline && !serverSocket.isClosed) {
            val socket = try {
                serverSocket.accept()
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: Exception) {
                return LoopbackCallbackResult.Cancelled
            }
            socket.use { client ->
                client.soTimeout = 5_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return@use
                // Drain HTTP headers before responding.
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeResponse(client, 400, "Bad Request")
                    return@use
                }
                val target = parts[1]
                val path = target.substringBefore('?')
                val queryParams = parseQuery(target.substringAfter('?', ""))

                when (path) {
                    "/cancel" -> {
                        writeResponse(client, 200, "Cancelled")
                        return LoopbackCallbackResult.Cancelled
                    }
                    "/auth/callback" -> {
                        val error = queryParams["error"]
                        if (!error.isNullOrBlank()) {
                            val desc = queryParams["error_description"]
                            writeHtml(
                                client = client,
                                status = 400,
                                title = errorTitle,
                                body = desc ?: error,
                                deepLink = returnDeepLink,
                                buttonLabel = returnButtonLabel,
                                autoRedirect = false
                            )
                            return LoopbackCallbackResult.OAuthError(error, desc)
                        }
                        val state = queryParams["state"]
                        val code = queryParams["code"]
                        if (state != expectedState || code.isNullOrBlank()) {
                            writeHtml(
                                client = client,
                                status = 400,
                                title = errorTitle,
                                body = "Invalid OAuth state or missing authorization code.",
                                deepLink = returnDeepLink,
                                buttonLabel = returnButtonLabel,
                                autoRedirect = false
                            )
                            return LoopbackCallbackResult.OAuthError(
                                "invalid_state",
                                "State mismatch or missing code"
                            )
                        }
                        writeHtml(
                            client = client,
                            status = 200,
                            title = successTitle,
                            body = successBody,
                            deepLink = returnDeepLink,
                            buttonLabel = returnButtonLabel,
                            autoRedirect = true
                        )
                        return LoopbackCallbackResult.Success(code)
                    }
                    else -> writeResponse(client, 404, "Not Found")
                }
            }
        }
        return if (serverSocket.isClosed) LoopbackCallbackResult.Cancelled else LoopbackCallbackResult.TimedOut
    }

    override fun close() {
        runCatching { serverSocket.close() }
    }

    private fun writeResponse(socket: java.net.Socket, status: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status ${statusText(status)}\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        socket.getOutputStream().apply {
            write(header)
            write(bytes)
            flush()
        }
    }

    private fun writeHtml(
        client: java.net.Socket,
        status: Int,
        title: String,
        body: String,
        deepLink: String,
        buttonLabel: String,
        autoRedirect: Boolean
    ) {
        val metaRefresh = if (autoRedirect) {
            "<meta http-equiv=\"refresh\" content=\"0;url=${escapeHtml(deepLink)}\">"
        } else {
            ""
        }
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              $metaRefresh
              <title>${escapeHtml(title)}</title>
              <style>
                body{font-family:sans-serif;background:#10131a;color:#f1f3f7;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;}
                .card{max-width:400px;background:#191d26;border-radius:16px;padding:24px;text-align:center;}
                a.btn{display:inline-block;margin-top:16px;padding:12px 20px;border-radius:10px;background:#73e0c1;color:#052019;font-weight:600;text-decoration:none;}
              </style>
            </head>
            <body>
              <div class="card">
                <h2>${escapeHtml(title)}</h2>
                <p>${escapeHtml(body)}</p>
                <a class="btn" href="${escapeHtml(deepLink)}">${escapeHtml(buttonLabel)}</a>
              </div>
            </body>
            </html>
        """.trimIndent()
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status ${statusText(status)}\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        client.getOutputStream().apply {
            write(header)
            write(bytes)
            flush()
        }
    }

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        404 -> "Not Found"
        else -> "Error"
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            val rawKey = if (eq < 0) pair else pair.substring(0, eq)
            val rawVal = if (eq < 0) "" else pair.substring(eq + 1)
            val key = URLDecoder.decode(rawKey, "UTF-8")
            val value = URLDecoder.decode(rawVal, "UTF-8")
            if (key.isEmpty()) null else key to value
        }.toMap()
    }

    companion object {
        private fun bind(preferredPort: Int, fallbackPort: Int): ServerSocket {
            val loopback = InetAddress.getByName("127.0.0.1")
            return try {
                ServerSocket(preferredPort, 8, loopback)
            } catch (ex: BindException) {
                if (fallbackPort == preferredPort || fallbackPort <= 0) {
                    throw ex
                }
                ServerSocket(fallbackPort, 8, loopback)
            }
        }
    }
}
