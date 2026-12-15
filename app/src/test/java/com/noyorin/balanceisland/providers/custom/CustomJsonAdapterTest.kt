package com.noyorin.balanceisland.providers.custom

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.AuthType
import com.noyorin.balanceisland.data.BalanceSnapshot
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.QuotaWindow
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.providers.ProviderApiException
import com.noyorin.balanceisland.providers.ProviderHttpClient
import com.noyorin.balanceisland.providers.impl.CustomJsonAdapter
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CustomJsonAdapterTest {
    private val fixedClock = object : AppClock {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtimeMillis(): Long = 5_000L
        override fun currentLocalDate(): LocalDate = LocalDate.of(2026, 12, 15)
    }

    @Test
    fun configValidationAllowsHttpsAndPrivateHttpOnly() {
        assertTrue(CustomJsonConfig.parseAndValidate("https://api.example.com/usage.json", null) is CustomJsonParseResult.Valid)
        assertTrue(CustomJsonConfig.parseAndValidate("http://127.0.0.1:8787/agy", null) is CustomJsonParseResult.Valid)
        assertTrue(CustomJsonConfig.parseAndValidate("http://192.168.1.10:3000/q", null) is CustomJsonParseResult.Valid)
        assertTrue(CustomJsonConfig.parseAndValidate("http://100.88.12.5:8080/q", null) is CustomJsonParseResult.Valid)
        assertTrue(CustomJsonConfig.parseAndValidate("http://macbook.ts.net/q", null) is CustomJsonParseResult.Valid)

        val publicHttp = CustomJsonConfig.parseAndValidate("http://example.com/usage.json", null)
        assertEquals(CustomJsonValidationError.PUBLIC_HTTP_NOT_ALLOWED, (publicHttp as CustomJsonParseResult.Invalid).error)

        val empty = CustomJsonConfig.parseAndValidate("   ", null)
        assertEquals(CustomJsonValidationError.EMPTY_URL, (empty as CustomJsonParseResult.Invalid).error)

        val invalidScheme = CustomJsonConfig.parseAndValidate("ftp://127.0.0.1/file", null)
        assertEquals(CustomJsonValidationError.INVALID_URL, (invalidScheme as CustomJsonParseResult.Invalid).error)
    }

    @Test
    fun configNormalizesBearerAndCustomHeadersAndRoundTripsJson() {
        val rawToken = CustomJsonConfig.parseAndValidate("https://api.example.com/v1/q", "secret-123")
            as CustomJsonParseResult.Valid
        assertEquals("Authorization", rawToken.config.authHeaderName)
        assertEquals("Bearer secret-123", rawToken.config.authHeaderValue)

        val customHeader = CustomJsonConfig.parseAndValidate("http://127.0.0.1:8080/q", "X-Api-Key: abc")
            as CustomJsonParseResult.Valid
        assertEquals("X-Api-Key", customHeader.config.authHeaderName)
        assertEquals("abc", customHeader.config.authHeaderValue)
        assertEquals("127.0.0.1:8080", customHeader.hostSuffix)

        val decoded = CustomJsonConfig.fromJson(customHeader.config.toJson())
        assertEquals(customHeader.config, decoded)
    }

    @Test
    fun parsesPlanQuotaWindowsWithCustomLabelsIsoTimestampsAndResetDetection() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "plan_type": "AGY Pro",
                  "windows": [
                    {"label": "Gemini", "remaining_percent": 12, "reset_at": "2023-11-15T00:00:00Z", "window_seconds": 18000},
                    {"label": "Claude", "remaining_percent": 80, "reset_after_seconds": 3600}
                  ]
                }
                """.trimIndent()
            )
        )
        server.start()
        try {
            val previousSnapshot = BalanceSnapshot(
                provider = Provider.CUSTOM_JSON,
                credentialId = "json1",
                accountLabel = "AGY",
                keySuffix = "127.0.0.1",
                detail = SnapshotDetail.PlanQuota(
                    planType = "AGY Pro",
                    primary = QuotaWindow(5, 1_699_999_900L, 18_000L, customLabel = "Gemini"),
                    secondary = null
                ),
                balanceAmount = null,
                currencyCode = "",
                isManualBalance = false,
                status = SnapshotStatus.CRITICAL,
                updatedAtEpochMillis = 1_699_999_000_000L
            )
            val adapter = CustomJsonAdapter(
                http = ProviderHttpClient(OkHttpClient(), fixedClock),
                previousSnapshotProvider = { previousSnapshot },
                clock = fixedClock
            )
            val config = CustomJsonConfig(url = server.url("/agy").toString())
            val outcome = adapter.fetch(
                ApiCredential("json1", Provider.CUSTOM_JSON, "AGY", config.toJson(), "localhost", AuthType.CUSTOM_JSON)
            )
            val detail = outcome.snapshot.detail as SnapshotDetail.PlanQuota
            assertEquals("AGY Pro", detail.planType)
            assertEquals("Gemini", detail.primary?.customLabel)
            assertEquals(12, detail.primary?.remainingPercent)
            assertEquals(1_700_006_400L, detail.primary?.resetAtEpochSeconds)
            assertEquals("Claude", detail.secondary?.customLabel)
            assertEquals(80, detail.secondary?.remainingPercent)
            assertEquals(1_700_003_600L, detail.secondary?.resetAtEpochSeconds)
            assertEquals(SnapshotStatus.WARNING, outcome.snapshot.status)
            assertEquals(1, outcome.planResetEvents.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parsesRateLimitPlanShape() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "plan": "team",
                  "rate_limit": {
                    "primary_window": {"used_percent": 96, "reset_after_seconds": 1200, "limit_window_seconds": 18000}
                  }
                }
                """.trimIndent()
            )
        )
        server.start()
        try {
            val adapter = CustomJsonAdapter(ProviderHttpClient(OkHttpClient(), fixedClock), clock = fixedClock)
            val config = CustomJsonConfig(url = server.url("/wham").toString())
            val outcome = adapter.fetch(
                ApiCredential("json2", Provider.CUSTOM_JSON, "Team", config.toJson(), "localhost", AuthType.CUSTOM_JSON)
            )
            val detail = outcome.snapshot.detail as SnapshotDetail.PlanQuota
            assertEquals("team", detail.planType)
            assertEquals(4, detail.primary?.remainingPercent)
            assertEquals(SnapshotStatus.CRITICAL, outcome.snapshot.status)
            assertNull(detail.secondary)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parsesBalancePayloadAndSendsCustomAuthHeader() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"balance": 45.67, "currency": "cny", "today_used": 3.21, "note": "Bridge healthy"}"""
            )
        )
        server.start()
        try {
            val adapter = CustomJsonAdapter(ProviderHttpClient(OkHttpClient(), fixedClock), clock = fixedClock)
            val config = CustomJsonConfig(
                url = server.url("/balance").toString(),
                authHeaderName = "X-Bridge-Token",
                authHeaderValue = "tok-999"
            )
            val outcome = adapter.fetch(
                ApiCredential("json3", Provider.CUSTOM_JSON, "Relay", config.toJson(), "localhost", AuthType.CUSTOM_JSON)
            )
            val recorded = server.takeRequest()
            assertEquals("tok-999", recorded.getHeader("X-Bridge-Token"))
            assertEquals(45.67, outcome.snapshot.balanceAmount!!, 0.001)
            assertEquals("CNY", outcome.snapshot.currencyCode)
            assertEquals(3.21, outcome.snapshot.todayUsedAmount!!, 0.001)
            val detail = outcome.snapshot.detail as SnapshotDetail.Balance
            assertEquals("Bridge healthy", detail.subtitle)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun parsesBudgetPayloadAndRejectsUnrecognizedJson() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"spent": 12.5, "limit": 50.0, "currency": "USD"}"""))
        server.enqueue(MockResponse().setBody("""{"hello": "world"}"""))
        server.start()
        try {
            val adapter = CustomJsonAdapter(ProviderHttpClient(OkHttpClient(), fixedClock), clock = fixedClock)
            val cred = ApiCredential(
                "json4",
                Provider.CUSTOM_JSON,
                "Budget",
                CustomJsonConfig(url = server.url("/budget").toString()).toJson(),
                "localhost",
                AuthType.CUSTOM_JSON
            )
            val budgetOutcome = adapter.fetch(cred)
            assertEquals(37.5, budgetOutcome.snapshot.balanceAmount!!, 0.001)
            assertTrue(budgetOutcome.snapshot.detail is SnapshotDetail.Budget)

            var caught: ProviderApiException? = null
            try {
                adapter.fetch(cred)
            } catch (ex: ProviderApiException) {
                caught = ex
            }
            assertNotNull(caught)
            assertEquals(SnapshotErrorKind.MISSING_RECOGNIZABLE_BALANCE, caught?.errorKind)
        } finally {
            server.shutdown()
        }
    }
}
