package com.noyorin.balanceisland.providers.openai

import com.noyorin.balanceisland.core.clock.AppClock
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64

class OpenAiOAuthClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OpenAiOAuthClient
    private val fixedClock = object : AppClock {
        override fun nowEpochMillis(): Long = 1_700_000_000_000L
        override fun elapsedRealtimeMillis(): Long = 10_000L
        override fun currentLocalDate(): LocalDate = LocalDate.of(2026, 12, 14)
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OpenAiOAuthClient(
            httpClient = OkHttpClient(),
            clock = fixedClock,
            issuerUrl = server.url("/").toString().trimEnd('/')
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun pkceUsesRfc7636S256Encoding() {
        val pkce = client.generatePkce()
        val expectedChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256")
                .digest(pkce.verifier.toByteArray(Charsets.US_ASCII))
        )
        assertEquals(expectedChallenge, pkce.challenge)
        assertFalse(pkce.challenge.contains("="))
    }

    @Test
    fun authorizeUrlContainsExpectedCodexOAuthParameters() {
        val pkce = PkcePair(verifier = "ver-123", challenge = "chal-456")
        val url = client.buildAuthorizeUrl(
            redirectUri = "http://127.0.0.1:1455/auth/callback",
            pkce = pkce,
            state = "state-789"
        )
        assertTrue(url.contains("/oauth/authorize"))
        assertTrue(url.contains("client_id=${OpenAiOAuthClient.DEFAULT_CLIENT_ID}"))
        assertTrue(url.contains("code_challenge=chal-456"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("state=state-789"))
        assertTrue(url.contains("codex_cli_simplified_flow=true"))
        assertTrue(url.contains("id_token_add_organizations=true"))
        assertTrue(url.contains("offline_access"))
    }

    @Test
    fun exchangesAuthorizationCodeAndParsesJwtClaims() {
        val idToken = fakeJwt("""{"email":"alice@example.com","https://api.openai.com/auth":{"chatgpt_account_id":"acct_xyz9","chatgpt_plan_type":"pro"}}""")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"at_1","refresh_token":"rt_1","id_token":"$idToken","expires_in":3600}""")
        )

        val bundle = client.exchangeAuthorizationCode(
            code = "auth_code_1",
            redirectUri = "http://127.0.0.1:1455/auth/callback",
            codeVerifier = "verifier_1"
        )
        val recorded = server.takeRequest()
        val body = URLDecoder.decode(recorded.body.readUtf8(), "UTF-8")
        assertTrue(body.contains("grant_type=authorization_code"))
        assertTrue(body.contains("code=auth_code_1"))
        assertTrue(body.contains("code_verifier=verifier_1"))

        assertEquals("at_1", bundle.accessToken)
        assertEquals("rt_1", bundle.refreshToken)
        assertEquals("acct_xyz9", bundle.accountId)
        assertEquals("alice@example.com", bundle.email)
        assertEquals("pro", bundle.planType)
        assertEquals(1_700_003_600_000L, bundle.expiresAtEpochMillis)
    }

    @Test
    fun refreshesTokensAndFlagsPermanentInvalidGrant() {
        val previous = OAuthTokenBundle(
            accessToken = "old_at",
            refreshToken = "old_rt",
            idToken = "old_id",
            accountId = "acct_1",
            email = "a@b.com",
            planType = "plus",
            expiresAtEpochMillis = 1L
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"new_at","refresh_token":"new_rt","expires_in":1800}""")
        )
        val refreshed = client.refreshTokens(previous)
        assertEquals("new_at", refreshed.accessToken)
        assertEquals("new_rt", refreshed.refreshToken)
        assertEquals("acct_1", refreshed.accountId)
        assertEquals("a@b.com", refreshed.email)

        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"invalid_grant","error_description":"Token revoked"}""")
        )
        val error = runCatching { client.refreshTokens(refreshed) }.exceptionOrNull() as OAuthException
        assertTrue(error.isPermanentReauth)
        assertEquals("invalid_grant", error.errorCode)
    }

    @Test
    fun deviceCodeFlowRequestsPollsAndExchangesTokens() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"device_auth_id":"dev-1","user_code":"ABCD-EFGH","interval":"5"}""")
        )
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"authorization_code":"dev_code","code_challenge":"c","code_verifier":"dev_ver"}""")
        )
        val idToken = fakeJwt("""{"https://api.openai.com/auth":{"chatgpt_account_id":"acct_dev","chatgpt_plan_type":"plus"}}""")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"dev_at","refresh_token":"dev_rt","id_token":"$idToken","expires_in":3600}""")
        )

        val challenge = client.requestDeviceCode()
        assertEquals("ABCD-EFGH", challenge.userCode)
        assertEquals(5L, challenge.intervalSeconds)
        assertTrue(challenge.verificationUrl.endsWith("/codex/device"))

        assertEquals(DeviceCodePollResult.Pending, client.pollDeviceCodeOnce(challenge.deviceAuthId, challenge.userCode))
        val authorized = client.pollDeviceCodeOnce(challenge.deviceAuthId, challenge.userCode) as DeviceCodePollResult.Authorized
        val bundle = client.completeDeviceCodeExchange(authorized.authorizationCode, authorized.codeVerifier)
        assertEquals("dev_at", bundle.accessToken)
        assertEquals("acct_dev", bundle.accountId)
    }

    private fun fakeJwt(payloadJson: String): String {
        val h = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"none"}""".toByteArray())
        val p = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.toByteArray())
        return "$h.$p.s"
    }
}
