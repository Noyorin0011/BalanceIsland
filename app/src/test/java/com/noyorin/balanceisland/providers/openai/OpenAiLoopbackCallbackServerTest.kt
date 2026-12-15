package com.noyorin.balanceisland.providers.openai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OpenAiLoopbackCallbackServerTest {
    @Test
    fun capturesValidCallbackAndIgnoresUnknownPaths() {
        val server = OpenAiLoopbackCallbackServer(preferredPort = 0, fallbackPort = 0)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<LoopbackCallbackResult> {
                server.awaitCallback(expectedState = "expected_state", timeoutMillis = 5_000L)
            }
            val faviconConn = URL("http://127.0.0.1:${server.port}/favicon.ico").openConnection() as HttpURLConnection
            assertEquals(404, faviconConn.responseCode)
            faviconConn.disconnect()

            val callbackConn = URL("http://127.0.0.1:${server.port}/auth/callback?code=my_code&state=expected_state")
                .openConnection() as HttpURLConnection
            assertEquals(200, callbackConn.responseCode)
            val html = callbackConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("balanceisland://oauth-complete"))
            callbackConn.disconnect()

            val result = future.get(5, TimeUnit.SECONDS)
            assertEquals(LoopbackCallbackResult.Success("my_code"), result)
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun rejectsMismatchedState() {
        val server = OpenAiLoopbackCallbackServer(preferredPort = 0, fallbackPort = 0)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val future = executor.submit<LoopbackCallbackResult> {
                server.awaitCallback(expectedState = "good_state", timeoutMillis = 5_000L)
            }
            val callbackConn = URL("http://127.0.0.1:${server.port}/auth/callback?code=my_code&state=bad_state")
                .openConnection() as HttpURLConnection
            assertEquals(400, callbackConn.responseCode)
            callbackConn.disconnect()

            val result = future.get(5, TimeUnit.SECONDS)
            assertTrue(result is LoopbackCallbackResult.OAuthError)
            assertEquals("invalid_state", (result as LoopbackCallbackResult.OAuthError).error)
        } finally {
            server.close()
            executor.shutdownNow()
        }
    }
}
