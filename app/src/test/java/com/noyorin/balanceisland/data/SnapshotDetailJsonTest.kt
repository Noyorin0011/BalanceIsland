package com.noyorin.balanceisland.data

import com.noyorin.balanceisland.providers.openai.OpenAiOAuthClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotDetailJsonTest {
    @Test
    fun roundTripsStructuredDetailsAndLegacyFallback() {
        val details = listOf(
            SnapshotDetail.Waiting,
            SnapshotDetail.Balance(toppedUp = 10.5, granted = 2.0, subtitle = "Custom bridge"),
            SnapshotDetail.Budget(spent = 12.0, limit = 50.0),
            SnapshotDetail.MonthSpend(spent = 8.25),
            SnapshotDetail.KeyValid,
            SnapshotDetail.PlanQuota(
                planType = "plus",
                primary = QuotaWindow(85, 1700000000L, 18000L, customLabel = "Gemini"),
                secondary = QuotaWindow(60, 1700500000L, 604800L),
                accountHandle = "Noyorin"
            ),
            SnapshotDetail.RateLimited(
                retryAtEpochMillis = 999999L,
                previousDetail = SnapshotDetail.Balance(purchased = 20.0, used = 5.0)
            ),
            SnapshotDetail.AuthExpired("revoked"),
            SnapshotDetail.Error(SnapshotErrorKind.MISSING_FIELD, fieldName = "data"),
            SnapshotDetail.ManualOverride(SnapshotDetail.KeyValid),
            SnapshotDetail.LegacyText("¥12.34", "legacy secondary")
        )

        details.forEach { detail ->
            val decoded = SnapshotDetailJson.decode(SnapshotDetailJson.encode(detail))
            assertEquals(detail, decoded)
        }
    }

    @Test
    fun openAiOAuthDefaultConstantsMatchCodexCli() {
        assertEquals("https://auth.openai.com", OpenAiOAuthClient.DEFAULT_ISSUER)
        assertEquals("app_EMoamEEZ73f0CkXaXp7hrann", OpenAiOAuthClient.DEFAULT_CLIENT_ID)
        assertEquals(1455, OpenAiOAuthClient.DEFAULT_CALLBACK_PORT)
        assertEquals(1457, OpenAiOAuthClient.FALLBACK_CALLBACK_PORT)
        assertNull(SnapshotDetailJson.decode(SnapshotDetailJson.encode(SnapshotDetail.Waiting)).let {
            if (it is SnapshotDetail.Waiting) null else it
        })
    }
}
