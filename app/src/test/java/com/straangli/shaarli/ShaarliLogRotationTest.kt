package com.straangli.shaarli

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliLogRotationTest {
    @Test
    fun everyTailIsBoundedAndValidUtf8() {
        val bytes = "aé🙂z".toByteArray(StandardCharsets.UTF_8)
        for (maxBytes in 1 until bytes.size) {
            val tail = utf8TailBytes(bytes, maxBytes)
            assertTrue(tail.size <= maxBytes)
            assertArrayEquals(tail, String(tail, StandardCharsets.UTF_8).toByteArray(StandardCharsets.UTF_8))
        }
    }

    @Test
    fun rotationKeepsIncomingLineWithinByteLimit() {
        val current = "é".repeat(100).toByteArray(StandardCharsets.UTF_8)
        val incoming = "nouvelle ligne\n".toByteArray(StandardCharsets.UTF_8)
        val result = rotateLogBytes(current, incoming, maxBytes = 64, retainedBytes = 40)

        assertTrue(result.size <= 64)
        assertTrue(String(result, StandardCharsets.UTF_8).endsWith(String(incoming, StandardCharsets.UTF_8)))
        assertArrayEquals(result, String(result, StandardCharsets.UTF_8).toByteArray(StandardCharsets.UTF_8))
    }

    @Test
    fun malformedInputStillProducesValidUtf8() {
        val malformed = byteArrayOf(0xC3.toByte(), 0x28)
        val tail = utf8TailBytes(malformed, malformed.size)
        assertArrayEquals("(".toByteArray(), tail)
    }

    @Test
    fun contentThatFitsIsNotChanged() {
        val current = "avant\n".toByteArray()
        val incoming = "après\n".toByteArray()
        assertArrayEquals(current + incoming, rotateLogBytes(current, incoming, 100, 20))
        assertEquals(13, (current + incoming).size)
    }
}
