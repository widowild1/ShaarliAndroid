package com.straangli.shaarli.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicFileStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun writesAndReplacesFileWithoutTemporaryRemains() {
        val file = File(temporaryFolder.root, "nested/data.json")

        AtomicFileStore.writeTextAtomic(file, "premier")
        assertEquals("premier", file.readText())

        AtomicFileStore.writeTextAtomic(file, "second")
        assertEquals("second", file.readText())
        assertEquals(1, file.parentFile.listFiles()!!.size)
    }
}
