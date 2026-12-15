package com.noyorin.balanceisland.providers.openai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthTokenBundleTest {
    @Test
    fun roundTripsBundleThroughJson() {
        val bundle = OAuthTokenBundle(
            accessToken = "at_123",
            refreshToken = "rt_456",
            idToken = "id_789",
            accountId = "acct_abcd9999",
            email = "alice@example.com",
            planType = "plus",
            expiresAtEpochMillis = 1_750_000_000_000L
        )
        val parsed = OAuthTokenBundle.fromJson(bundle.toJson())
        assertEquals(bundle, parsed)
        assertEquals("9999", bundle.safeSuffix())
    }

    @Test
    fun evaluatesExpiryBufferAndEmailMasking() {
        val bundle = OAuthTokenBundle(
            accessToken = "at",
            refreshToken = "rt",
            idToken = "",
            accountId = null,
            email = "noyorin@example.com",
            planType = null,
            expiresAtEpochMillis = 1_000_000L
        )
        assertFalse(bundle.isExpiringSoon(nowMillis = 600_000L, bufferMillis = 300_000L))
        assertTrue(bundle.isExpiringSoon(nowMillis = 700_000L, bufferMillis = 300_000L))
        assertEquals("no***@example.com", OAuthTokenBundle.maskEmail("noyorin@example.com"))
        assertEquals("no***@example.com", bundle.safeSuffix())
        assertNull(OAuthTokenBundle.maskEmail("not-an-email"))
        assertNull(OAuthTokenBundle.fromJson("{}"))
    }
}
