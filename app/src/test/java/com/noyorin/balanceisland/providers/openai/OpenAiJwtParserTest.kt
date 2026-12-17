package com.noyorin.balanceisland.providers.openai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class OpenAiJwtParserTest {
    @Test
    fun parsesTopLevelEmailAndAuthClaims() {
        val jwt = buildJwt(
            """
            {
              "email": "user@example.com",
              "exp": 1760000000,
              "https://api.openai.com/auth": {
                "chatgpt_account_id": "acct-12345",
                "chatgpt_user_id": "user-999",
                "chatgpt_plan_type": "plus"
              }
            }
            """.trimIndent()
        )
        val claims = OpenAiJwtParser.parse(jwt)
        assertEquals("user@example.com", claims.email)
        assertEquals("acct-12345", claims.chatgptAccountId)
        assertEquals("user-999", claims.chatgptUserId)
        assertEquals("plus", claims.planType)
        assertEquals(1_760_000_000_000L, claims.expiresAtEpochMillis)
    }

    @Test
    fun fallsBackToProfileEmailAndSubUserId() {
        val jwt = buildJwt(
            """
            {
              "sub": "sub-abc",
              "https://api.openai.com/profile": { "email": "profile@example.com" },
              "https://api.openai.com/auth": { "chatgpt_account_id": "acct-777" }
            }
            """.trimIndent()
        )
        val claims = OpenAiJwtParser.parse(jwt)
        assertEquals("profile@example.com", claims.email)
        assertEquals("sub-abc", claims.chatgptUserId)
        assertEquals("acct-777", claims.chatgptAccountId)
        assertNull(claims.expiresAtEpochMillis)
    }

    @Test
    fun extractsDisplayNameByPriorityAndSkipsEmailLikeName() {
        val jwt = buildJwt(
            """
            {
              "email": "alice@example.com",
              "name": "alice@example.com",
              "https://api.openai.com/profile": {
                "nickname": "AliceDev",
                "given_name": "Alice"
              }
            }
            """.trimIndent()
        )
        val claims = OpenAiJwtParser.parse(jwt)
        assertEquals("AliceDev", claims.displayName)

        val topNameJwt = buildJwt(
            """
            {
              "name": "Noyorin",
              "preferred_username": "noyo_user",
              "nickname": "Noyo"
            }
            """.trimIndent()
        )
        assertEquals("Noyorin", OpenAiJwtParser.parse(topNameJwt).displayName)

        val prefUsernameJwt = buildJwt(
            """
            {
              "preferred_username": "codex_pro",
              "given_name": "Codex"
            }
            """.trimIndent()
        )
        assertEquals("codex_pro", OpenAiJwtParser.parse(prefUsernameJwt).displayName)
    }

    @Test
    fun returnsEmptyClaimsForNullOrMalformedJwt() {
        assertEquals(OpenAiJwtClaims(), OpenAiJwtParser.parse(null))
        assertEquals(OpenAiJwtClaims(), OpenAiJwtParser.parse("not-a-jwt"))
        assertEquals(OpenAiJwtClaims(), OpenAiJwtParser.parse("a.!!!invalid!!!.c"))
    }

    private fun buildJwt(payloadJson: String): String {
        val header = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("""{"alg":"RS256"}""".toByteArray(Charsets.UTF_8))
        val payload = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payloadJson.toByteArray(Charsets.UTF_8))
        return "$header.$payload.sig"
    }
}
