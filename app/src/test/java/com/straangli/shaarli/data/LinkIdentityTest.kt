package com.straangli.shaarli.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkIdentityTest {
    private fun link(id: Int, url: String, title: String) = ShaarliLink(
        id = id,
        title = title,
        url = url,
        description = "",
        tags = emptyList(),
        isPrivate = false,
        created = ""
    )

    @Test
    fun blankLocalNotesAreNotConfusedDuringBulkActions() {
        val first = link(id = 0, url = "", title = "Première")
        val second = link(id = 0, url = "", title = "Deuxième")

        assertFalse(linksHaveSameIdentity(first, second))
    }

    @Test
    fun localIdSurvivesMutableNoteChanges() {
        val original = ensureLocalIdentity(link(id = 0, url = "", title = "Note"))
        val edited = original.copy(title = "Titre modifié", tags = listOf("nouveau"))

        assertTrue(linksHaveSameIdentity(original, edited))
    }

    @Test
    fun distinctServerNotesWithSameContentRemainDistinct() {
        val first = link(id = 1, url = "", title = "Note")
        val second = link(id = 2, url = "", title = "Note")

        assertFalse(linksHaveSameIdentity(first, second))
    }

    @Test
    fun pendingDeleteIsAppliedToExportResults() {
        val server = link(id = 7, url = "https://example.test/note", title = "Note")
        val operation = PendingLinkOperation(
            opId = "delete-1",
            type = PendingActionType.DELETE,
            link = server
        )

        assertTrue(applyPendingOperationsToLinks(listOf(server), listOf(operation)).isEmpty())
    }

    @Test
    fun sharedLocalIdReconcilesTemporaryAndServerLinks() {
        val temporary = link(id = -1, url = "", title = "Note").copy(localId = "local-uuid")
        val synced = temporary.copy(id = 42, url = "https://example.test/note")

        assertTrue(linksHaveSameIdentity(temporary, synced))
    }

    @Test
    fun positiveServerIdRemainsTheIdentityAfterAnUrlEdit() {
        val original = link(id = 7, url = "https://example.test/old", title = "Titre")
        val edited = original.copy(url = "https://example.test/new")

        assertTrue(linksHaveSameIdentity(original, edited))
    }
}
