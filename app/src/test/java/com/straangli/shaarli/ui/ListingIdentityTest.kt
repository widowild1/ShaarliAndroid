package com.straangli.shaarli.ui

import com.straangli.shaarli.data.ShaarliLink
import org.junit.Assert.assertEquals
import org.junit.Test

class ListingIdentityTest {
    private fun note(title: String) = ShaarliLink(
        id = 0,
        title = title,
        url = "",
        description = "",
        tags = emptyList(),
        isPrivate = false,
        created = ""
    )

    @Test
    fun blankLocalNotesHaveUniqueComposeAndSelectionKeys() {
        val keys = listingSelectionKeys(listOf(note("Première"), note("Deuxième")))

        assertEquals(2, keys.distinct().size)
    }

    @Test
    fun selectionKeySurvivesTemporaryToServerReconciliation() {
        val temporary = note("Titre").copy(id = -1, localId = "local-uuid")
        val server = temporary.copy(id = 42, url = "https://example.test/note")

        assertEquals(listingSelectionKeys(listOf(temporary)), listingSelectionKeys(listOf(server)))
    }

    @Test
    fun serverIdentityDoesNotDependOnTheCurrentUrl() {
        val original = note("Titre").copy(id = 42, url = "https://example.test/old")
        val edited = original.copy(url = "https://example.test/new")

        assertEquals(listingSelectionKeys(listOf(original)), listingSelectionKeys(listOf(edited)))
    }
}
