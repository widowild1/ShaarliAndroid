package com.straangli.shaarli.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicFileStoreRecoveryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun corruptRecoveryPreservesOriginalBytes() {
        val file = File(temporaryFolder.root, "queue.json")
        val content = "{corrompu".toByteArray()
        file.writeBytes(content)

        val recovered = AtomicFileStore.moveToCorrupt(file)

        assertFalse(file.exists())
        assertTrue(recovered.name.contains(".corrupt-"))
        assertEquals(content.toList(), recovered.readBytes().toList())
    }

    @Test
    fun atomicBytesSupportShortFileNames() {
        val file = File(temporaryFolder.root, "x")
        AtomicFileStore.writeBytesAtomic(file, "utf8:é".toByteArray())
        assertEquals("utf8:é", file.readText())
    }
}
