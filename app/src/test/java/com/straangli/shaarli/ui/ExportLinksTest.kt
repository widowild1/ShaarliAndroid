package com.straangli.shaarli.ui

import com.straangli.shaarli.data.ShaarliLink
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportLinksTest {
    private fun link() = ShaarliLink(
        id = 42,
        title = "Un lien",
        url = "https://example.com/article",
        description = "Description",
        tags = listOf("actualités", "kotlin"),
        isPrivate = true,
        created = "2024-01-01T10:00:00Z",
        updated = "2024-01-02T11:00:00Z"
    )

    @Test
    fun jsonContainsAllLinkFields() {
        val exported = JSONArray(linksToJson(listOf(link())))

        assertEquals(1, exported.length())
        val item = exported.getJSONObject(0)
        assertEquals(42, item.getInt("id"))
        assertEquals("Un lien", item.getString("title"))
        assertEquals("https://example.com/article", item.getString("url"))
        assertEquals("Description", item.getString("description"))
        assertEquals("actualités", item.getJSONArray("tags").getString(0))
        assertEquals("kotlin", item.getJSONArray("tags").getString(1))
        assertTrue(item.getBoolean("isPrivate"))
        assertEquals("2024-01-01T10:00:00Z", item.getString("created"))
        assertEquals("2024-01-02T11:00:00Z", item.getString("updated"))
    }

    @Test
    fun jsonEscapesSpecialCharacters() {
        val original = link().copy(
            title = "Titre \"spécial\"",
            description = "Première ligne\nDeuxième ligne \\ terminée"
        )

        val item = JSONArray(linksToJson(listOf(original))).getJSONObject(0)

        assertEquals(original.title, item.getString("title"))
        assertEquals(original.description, item.getString("description"))
    }

    @Test
    fun csvEscapesCommasQuotesAndLineBreaks() {
        val original = link().copy(
            title = "Titre, \"spécial\"",
            description = "Première ligne\r\nDeuxième, \"ligne\""
        )

        val expectedRow = buildString {
            append("42,\"Titre, \"\"spécial\"\"\",https://example.com/article,")
            append("\"Première ligne\r\nDeuxième, \"\"ligne\"\"\",")
            append("\"actualités,kotlin\",true,2024-01-01T10:00:00Z,2024-01-02T11:00:00Z\r\n")
        }

        assertEquals(
            "id,title,url,description,tags,isPrivate,created,updated\r\n$expectedRow",
            linksToCsv(listOf(original))
        )
    }

    @Test
    fun csvHandlesEmptyList() {
        assertEquals(
            "id,title,url,description,tags,isPrivate,created,updated\r\n",
            linksToCsv(emptyList())
        )
    }

    @Test
    fun exportFileNamesMatchTheirFormat() {
        assertEquals("shaarli-links.json", exportFileName(LinkExportFormat.JSON))
        assertEquals("shaarli-links.csv", exportFileName(LinkExportFormat.CSV))
    }
}
