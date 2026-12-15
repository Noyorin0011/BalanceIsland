package com.noyorin.balanceisland.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiKeySanitizerTest {
    @Test
    fun stripsBearerQuotesWhitespaceAndSurroundingText() {
        assertEquals("sk-proj-abc12345", ApiKeySanitizer.clean("Bearer sk-proj-abc12345"))
        assertEquals("sk-abcdefgh1234", ApiKeySanitizer.clean("  \"sk-abcdefgh1234\"  "))
        assertEquals("sk-ant-api03-xyz999", ApiKeySanitizer.clean("key: `sk-ant-api03-xyz999`"))
        assertEquals("tp-tokenplan123", ApiKeySanitizer.clean("Bearer tp-tokenplan123"))
        assertEquals("AQ.AbCdEf123456", ApiKeySanitizer.clean("gemini key AQ.AbCdEf123456 ok"))
        assertEquals("AIzaSyD1234567890", ApiKeySanitizer.clean("  AIzaSyD1234567890  "))
        assertEquals("xai-1234567890ab", ApiKeySanitizer.clean("Bearer xai-1234567890ab"))
    }

    @Test
    fun preservesUnknownFormatsAfterTrimmingWrappers() {
        assertEquals("custom_token_value", ApiKeySanitizer.clean("  Bearer 'custom_token_value' "))
    }
}
