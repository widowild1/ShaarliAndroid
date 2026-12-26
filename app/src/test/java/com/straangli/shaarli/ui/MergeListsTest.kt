package com.straangli.shaarli.ui

import com.straangli.shaarli.data.ShaarliLink
import org.junit.Assert.assertEquals
import org.junit.Test

class MergeListsTest {
    private fun link(id: Int, localId: String, url: String = "") = ShaarliLink(
        id = id,
        title = "Note",
        url = url,
        description = "",
        tags = emptyList(),
        isPrivate = false,
        created = "",
        localId = localId
    )

    @Test
    fun temporaryAndServerCopiesWithSameLocalIdAreDeduplicated() {
        val temporary = link(id = -1, localId = "local-uuid")
        val server = temporary.copy(id = 42, url = "https://example.test/note")

        assertEquals(listOf(server), mergeListsFast(listOf(temporary), listOf(server)))
        assertEquals(listOf(server), mergeListsFast(listOf(temporary, server), emptyList()))
    }

    @Test
    fun distinctLocalNotesArePreserved() {
        val first = link(id = 0, localId = "first")
        val second = link(id = 0, localId = "second")

        assertEquals(2, mergeListsFast(listOf(first), listOf(second)).size)
    }
}
