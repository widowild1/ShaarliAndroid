package com.straangli.shaarli

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliLogSanitizerSecretsTest {
    @Test
    fun redactsJsonSecretsIncludingEscapedValues() {
        val sanitized = ShaarliLogSanitizer.sanitize(
            "{\"api_token\":\"abc def\",\"nested\":{\"accessToken\":\"xyz\"},\"password\":\"p\\\"ass\",\"safe\":\"visible\"}"
        )

        assertFalse(sanitized.contains("abc def"))
        assertFalse(sanitized.contains("xyz"))
        assertFalse(sanitized.contains("p\\\"ass"))
        assertTrue(sanitized.contains("\"safe\":\"visible\""))
    }

    @Test
    fun redactsEncodedQuerySecretsButKeepsOrdinaryParameters() {
        val sanitized = ShaarliLogSanitizer.sanitize(
            "requête ?api%5Ftoken=query-secret&page=2&tokenizer=visible api_token = spaced-secret"
        )

        assertFalse(sanitized.contains("query-secret"))
        assertFalse(sanitized.contains("spaced-secret"))
        assertTrue(sanitized.contains("page=2"))
        assertTrue(sanitized.contains("tokenizer=visible"))
    }
}
