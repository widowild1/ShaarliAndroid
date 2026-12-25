package com.straangli.shaarli

import org.junit.Assert.assertEquals
import org.junit.Test

class ShaarliJwtSignerTest {
    @Test
    fun tokenIsDeterministicForSameTimestamp() {
        val first = ShaarliJwtSigner.createHs512Token("secret", 1_700_000_000L)
        val second = ShaarliJwtSigner.createHs512Token("secret", 1_700_000_000L)

        assertEquals(3, first.split('.').size)
        assertEquals(first, second)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankSecretIsRejected() {
        ShaarliJwtSigner.createHs512Token("  ")
    }
}
