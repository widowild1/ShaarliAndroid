package com.straangli.shaarli

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliLogSanitizerTest {
    @Test
    fun redactsSecretsAndUrls() {
        val sanitized = ShaarliLogSanitizer.sanitize(
            "Bearer abcdef secretPrefix=abcd api_token=xyz https://user:pass@example.com/path?token=secret"
        )

        assertFalse(sanitized.contains("abcdef"))
        assertFalse(sanitized.contains("abcd"))
        assertFalse(sanitized.contains("xyz"))
        assertFalse(sanitized.contains("https://"))
        assertTrue(sanitized.contains("[TOKEN expurgé]"))
        assertTrue(sanitized.contains("[URL expurgée]"))
    }

    @Test
    fun keepsOrdinaryDiagnosticMessage() {
        val message = "Synchronisation terminée : 3 liens"
        assertTrue(ShaarliLogSanitizer.sanitize(message).contains("3 liens"))
    }
}
