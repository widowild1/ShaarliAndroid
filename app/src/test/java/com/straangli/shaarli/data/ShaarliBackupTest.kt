package com.straangli.shaarli.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliBackupTest {
    private fun link() = ShaarliLink(
        id = 7,
        title = "Titre",
        url = "https://example.com/article?a=1&b=2",
        description = "Description",
        tags = listOf("un", "deux"),
        isPrivate = true,
        created = "2024-01-01T00:00:00Z"
    )

    @Test
    fun jsonExportCanBeImported() {
        val original = link()
        val imported = ShaarliBackup.parseImportJson(
            ShaarliBackup.exportToJson(listOf(original))
        )

        assertEquals(1, imported.size)
        assertEquals(original.url, imported[0].url)
        assertEquals(original.title, imported[0].title)
        assertEquals(original.tags, imported[0].tags)
        assertTrue(imported[0].isPrivate)
    }

    @Test
    fun htmlExportEscapesAndCanBeImported() {
        val original = link()
        val html = ShaarliBackup.exportToNetscapeHtml(listOf(original))

        assertFalse(html.contains("https://example.com/article?a=1&b=2"))
        val imported = ShaarliBackup.parseImportHtml(html)
        assertEquals(1, imported.size)
        assertEquals(original.url, imported[0].url)
    }
}
