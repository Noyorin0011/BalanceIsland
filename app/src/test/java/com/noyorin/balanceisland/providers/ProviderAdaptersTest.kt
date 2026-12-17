package com.noyorin.balanceisland.providers

import com.noyorin.balanceisland.core.clock.AppClock
import com.noyorin.balanceisland.data.ApiCredential
import com.noyorin.balanceisland.data.AuthType
import com.noyorin.balanceisland.data.CredentialSummary
import com.noyorin.balanceisland.data.CredentialVault
import com.noyorin.balanceisland.data.Provider
import com.noyorin.balanceisland.data.SnapshotDetail
import com.noyorin.balanceisland.data.SnapshotErrorKind
import com.noyorin.balanceisland.data.SnapshotStatus
import com.noyorin.balanceisland.providers.impl.ChatGptCodexAdapter
import com.noyorin.balanceisland.providers.impl.DeepSeekAdapter
import com.noyorin.balanceisland.providers.impl.KeyCheckAdapter
import com.noyorin.balanceisland.providers.impl.MoonshotAdapter
import com.noyorin.balanceisland.providers.impl.OpenAiApiAdapter
import com.noyorin.balanceisland.providers.impl.OpenRouterAdapter
import com.noyorin.balanceisland.providers.impl.SiliconFlowAdapter
import com.noyorin.balanceisland.providers.openai.OAuthTokenBundle
import com.noyorin.balanceisland.providers.openai.OpenAiOAuthClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class ProviderAdaptersTest {
    private lateinit var server: MockWebServer
    private lateinit var http: ProviderHttpClient
    private val fixedClock = object : AppClock {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtimeMillis(): Long = 10_000L
        override fun currentLocalDate(): LocalDate = LocalDate.of(2026, 12, 14)
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        http = ProviderHttpClient(OkHttpClient(), fixedClock)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun deepSeekPrefersCnyCurrencyAndParsesBreakdown() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "is_available": true,
                  "balance_infos": [
                    {"currency":"USD","total_balance":"5.00","granted_balance":"1.00","topped_up_balance":"4.00"},
                    {"currency":"CNY","total_balance":"42.50","granted_balance":"2.50","topped_up_balance":"40.00"}
                  ]
                }
                """.trimIndent()
            )
        )
        val adapter = DeepSeekAdapter(http, fixedClock, baseUrl())
        val snapshot = adapter.fetch(cred(Provider.DEEPSEEK, "sk-ds")).snapshot
        assertEquals(42.50, snapshot.balanceAmount!!, 0.001)
        assertEquals("CNY", snapshot.currencyCode)
        assertEquals(SnapshotDetail.Balance(toppedUp = 40.00, granted = 2.50), snapshot.detail)
        assertEquals(SnapshotStatus.OK, snapshot.status)
    }

    @Test
    fun openAiAdminComputesRemainingBudgetAndProjectKeyValidatesOnly() {
        server.enqueue(
            MockResponse().setBody(
                """{"data":[{"start_time":1699920000,"results":[{"amount":{"value":12.5}}]}]}"""
            )
        )
        server.enqueue(MockResponse().setBody("""{"threshold_amount":5000}"""))

        val adapter = OpenAiApiAdapter(http, fixedClock, baseUrl())
        val adminSnapshot = adapter.fetch(cred(Provider.OPENAI, "sk-admin-xyz")).snapshot
        assertEquals(37.5, adminSnapshot.balanceAmount!!, 0.001)
        assertEquals(SnapshotDetail.Budget(spent = 12.5, limit = 50.0), adminSnapshot.detail)

        server.enqueue(MockResponse().setBody("""{"data":[]}"""))
        val projSnapshot = adapter.fetch(cred(Provider.OPENAI, "sk-proj-xyz")).snapshot
        assertNull(projSnapshot.balanceAmount)
        assertEquals(SnapshotDetail.KeyValid, projSnapshot.detail)
    }

    @Test
    fun openRouterSiliconFlowAndMoonshotFallbackParseCorrectly() {
        server.enqueue(MockResponse().setBody("""{"data":{"total_credits":25.0,"total_usage":5.5}}"""))
        server.enqueue(MockResponse().setBody("""{"data":[{"usage_daily":1.2},{"usage_daily":0.8}]}"""))
        val orSnapshot = OpenRouterAdapter(http, fixedClock, baseUrl()).fetch(cred(Provider.OPENROUTER, "sk-or")).snapshot
        assertEquals(19.5, orSnapshot.balanceAmount!!, 0.001)
        assertEquals(2.0, orSnapshot.todayUsedAmount!!, 0.001)

        server.enqueue(MockResponse().setBody("""{"data":{"totalBalance":15.25,"chargeBalance":10.0,"balance":5.25}}"""))
        val sfSnapshot = SiliconFlowAdapter(http, fixedClock, baseUrl()).fetch(cred(Provider.SILICONFLOW, "sk-sf")).snapshot
        assertEquals(15.25, sfSnapshot.balanceAmount!!, 0.001)

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("""{"data":{"available_balance":8.0,"cash_balance":6.0,"voucher_balance":2.0}}"""))
        val msSnapshot = MoonshotAdapter(http, fixedClock, baseUrl(), baseUrl()).fetch(cred(Provider.MOONSHOT, "sk-ms")).snapshot
        assertEquals("USD", msSnapshot.currencyCode)
        assertEquals(8.0, msSnapshot.balanceAmount!!, 0.001)
    }

    @Test
    fun mimoRejectsTokenPlanAndKeyCheckSendsExpectedHeaders() {
        val mimo = KeyCheckAdapter(Provider.MIMO, http, fixedClock, baseUrl())
        val ex = runCatching { mimo.fetch(cred(Provider.MIMO, "tp-12345")) }.exceptionOrNull() as ProviderApiException
        assertEquals(SnapshotErrorKind.MIMO_TOKEN_PLAN_UNSUPPORTED, ex.errorKind)

        server.enqueue(MockResponse().setBody("""{"data":[]}"""))
        val anthropic = KeyCheckAdapter(Provider.ANTHROPIC, http, fixedClock, baseUrl())
        val snapshot = anthropic.fetch(cred(Provider.ANTHROPIC, "sk-ant-123")).snapshot
        assertEquals(SnapshotDetail.KeyValid, snapshot.detail)
        val req = server.takeRequest()
        assertEquals("sk-ant-123", req.getHeader("x-api-key"))
        assertEquals("2023-06-01", req.getHeader("anthropic-version"))
    }

    @Test
    fun chatGptCodexRefreshesOn401PersistsTokenAndParsesWindows() {
        val vault = FakeCredentialVault()
        val bundle = OAuthTokenBundle(
            accessToken = "expired_at",
            refreshToken = "valid_rt",
            idToken = "id_1",
            accountId = "acct_999",
            email = null,
            planType = "plus",
            expiresAtEpochMillis = fixedClock.nowEpochMillis() + 60 * 60_000L
        )
        val credential = vault.addOrUpdateOAuthCredential(
            provider = Provider.CHATGPT_CODEX,
            subjectKey = "acct_999",
            label = "Main",
            secretJson = bundle.toJson(),
            keySuffix = "999"
        )
        // First wham/usage returns 401 -> triggers refresh -> retry succeeds.
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"access_token":"fresh_at","refresh_token":"rotated_rt","expires_in":3600}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "plan_type": "plus",
                  "rate_limit": {
                    "primary_window": { "used_percent": 20, "reset_after_seconds": 3600, "limit_window_seconds": 18000 },
                    "secondary_window": { "used_percent": 90, "reset_after_seconds": 86400, "limit_window_seconds": 604800 }
                  }
                }
                """.trimIndent()
            )
        )

        val oauthClient = OpenAiOAuthClient(OkHttpClient(), fixedClock, baseUrl())
        val adapter = ChatGptCodexAdapter(http, oauthClient, vault, { null }, fixedClock, baseUrl())
        val outcome = adapter.fetch(credential)
        val detail = outcome.snapshot.detail as SnapshotDetail.PlanQuota
        assertEquals("plus", detail.planType)
        assertEquals(80, detail.primary!!.remainingPercent)
        assertEquals(10, detail.secondary!!.remainingPercent)
        assertEquals(SnapshotStatus.WARNING, outcome.snapshot.status)

        val updatedBundle = OAuthTokenBundle.fromJson(vault.credentials().single().apiKey)!!
        assertEquals("fresh_at", updatedBundle.accessToken)
        assertEquals("rotated_rt", updatedBundle.refreshToken)

        // Verify wham request carried ChatGPT-Account-Id header.
        server.takeRequest() // initial 401
        server.takeRequest() // refresh
        val retryReq = server.takeRequest()
        assertEquals("Bearer fresh_at", retryReq.getHeader("Authorization"))
        assertEquals("acct_999", retryReq.getHeader("ChatGPT-Account-Id"))
    }

    @Test
    fun chatGptCodexPopulatesAccountHandleFromDisplayNameAndEmailFallback() {
        val vault = FakeCredentialVault()
        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256"}""".toByteArray(Charsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"name":"Noyorin","email":"noyorin@example.com"}""".toByteArray(Charsets.UTF_8))
        val withNameBundle = OAuthTokenBundle(
            accessToken = "at_named",
            refreshToken = "rt_named",
            idToken = "$header.$payload.sig",
            accountId = "acct_named",
            email = "noyorin@example.com",
            planType = "plus",
            expiresAtEpochMillis = fixedClock.nowEpochMillis() + 60 * 60_000L
        )
        val namedCred = vault.addOrUpdateOAuthCredential(
            provider = Provider.CHATGPT_CODEX,
            subjectKey = "acct_named",
            label = "",
            secretJson = withNameBundle.toJson(),
            keySuffix = "name"
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"plan_type":"plus","rate_limit":{"primary_window":{"used_percent":10,"limit_window_seconds":18000}}}"""
            )
        )
        val oauthClient = OpenAiOAuthClient(OkHttpClient(), fixedClock, baseUrl())
        val adapter = ChatGptCodexAdapter(http, oauthClient, vault, { null }, fixedClock, baseUrl())
        val namedDetail = adapter.fetch(namedCred).snapshot.detail as SnapshotDetail.PlanQuota
        assertEquals("Noyorin", namedDetail.accountHandle)

        // When no display name or username is available, fallback truncates unmasked email local-part to 4 chars.
        val emailOnlyBundle = OAuthTokenBundle(
            accessToken = "at_email",
            refreshToken = "rt_email",
            idToken = "",
            accountId = "acct_email",
            email = "workaccount@example.com",
            planType = "plus",
            expiresAtEpochMillis = fixedClock.nowEpochMillis() + 60 * 60_000L
        )
        val emailCred = vault.addOrUpdateOAuthCredential(
            provider = Provider.CHATGPT_CODEX,
            subjectKey = "acct_email",
            label = "",
            secretJson = emailOnlyBundle.toJson(),
            keySuffix = "mail"
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"plan_type":"plus","rate_limit":{"primary_window":{"used_percent":15,"limit_window_seconds":18000}}}"""
            )
        )
        val emailDetail = adapter.fetch(emailCred).snapshot.detail as SnapshotDetail.PlanQuota
        assertEquals("work", emailDetail.accountHandle)
    }

    @Test
    fun chatGptCodexReturnsAuthExpiredOnPermanentRefreshFailure() {
        val vault = FakeCredentialVault()
        val bundle = OAuthTokenBundle(
            accessToken = "soon_expired",
            refreshToken = "bad_rt",
            idToken = "",
            accountId = "acct_1",
            email = null,
            planType = "plus",
            expiresAtEpochMillis = fixedClock.nowEpochMillis() + 30_000L
        )
        val credential = vault.addOrUpdateOAuthCredential(
            provider = Provider.CHATGPT_CODEX,
            subjectKey = "acct_1",
            label = "",
            secretJson = bundle.toJson(),
            keySuffix = "1"
        )
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))

        val oauthClient = OpenAiOAuthClient(OkHttpClient(), fixedClock, baseUrl())
        val adapter = ChatGptCodexAdapter(http, oauthClient, vault, { null }, fixedClock, baseUrl())
        val outcome = adapter.fetch(credential)
        assertTrue(outcome.snapshot.detail is SnapshotDetail.AuthExpired)
        assertEquals(SnapshotStatus.ERROR, outcome.snapshot.status)
    }

    private fun baseUrl() = server.url("/").toString().trimEnd('/')

    private fun cred(provider: Provider, key: String) = ApiCredential(
        id = "id_${provider.name}",
        provider = provider,
        label = "Test",
        apiKey = key,
        keySuffix = key.takeLast(4)
    )

    private class FakeCredentialVault : CredentialVault {
        private val map = linkedMapOf<String, ApiCredential>()
        private val flow = MutableStateFlow<List<CredentialSummary>>(emptyList())
        override val credentialsFlow: StateFlow<List<CredentialSummary>> = flow
        override fun credentials() = map.values.toList()
        override fun summaries() = map.values.map {
            CredentialSummary(it.id, it.provider, it.label, it.keySuffix, it.authType)
        }
        override fun addCredential(provider: Provider, label: String, apiKey: String): ApiCredential {
            val c = ApiCredential("1", provider, label, apiKey, apiKey.takeLast(4))
            map[c.id] = c
            flow.value = summaries()
            return c
        }
        override fun addOrUpdateOAuthCredential(
            provider: Provider,
            subjectKey: String?,
            label: String,
            secretJson: String,
            keySuffix: String
        ): ApiCredential {
            val id = subjectKey ?: "oauth_1"
            val c = ApiCredential(id, provider, label, secretJson, keySuffix, AuthType.OAUTH_OPENAI)
            map[id] = c
            flow.value = summaries()
            return c
        }
        override fun addOrUpdateCustomJsonCredential(
            label: String,
            configJson: String,
            urlKey: String,
            hostSuffix: String
        ): ApiCredential {
            val id = "json_${map.size + 1}"
            val c = ApiCredential(id, Provider.CUSTOM_JSON, label, configJson, hostSuffix, AuthType.CUSTOM_JSON)
            map[id] = c
            flow.value = summaries()
            return c
        }
        override fun updateCredentialSecret(id: String, newSecret: String): Boolean {
            val existing = map[id] ?: return false
            map[id] = existing.copy(apiKey = newSecret)
            return true
        }
        override fun removeCredential(id: String) {
            map.remove(id)
            flow.value = summaries()
        }
    }
}
