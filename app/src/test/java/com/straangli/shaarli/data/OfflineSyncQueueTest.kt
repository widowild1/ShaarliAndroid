package com.straangli.shaarli.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSyncQueueTest {
    private fun link(id: Int = 1, url: String = "https://example.test/lien", title: String = "titre") =
        ShaarliLink(
            id = id,
            title = title,
            url = url,
            description = "description",
            tags = emptyList(),
            isPrivate = false,
            created = "created"
        )

    private fun operation(
        id: String,
        type: PendingActionType = PendingActionType.EDIT,
        link: ShaarliLink = link(),
        revision: Long = 1L,
        createdAtMs: Long = 10L
    ) = PendingLinkOperation(id, type, link, createdAtMs, revision)

    @Test
    fun coalescenceKeepsPositionIdentityAndRevision() {
        val original = operation("stable", revision = 3L)
        val other = operation("other", PendingActionType.DELETE, link(2, "https://example.test/autre"))
        val updatedLink = link(title = "nouveau titre")

        val result = coalescePendingOperation(
            listOf(original, other),
            PendingActionType.EDIT,
            updatedLink,
            "nouvel-id",
            createdAtMs = 99L
        )

        assertEquals(listOf("stable", "other"), result.map { it.opId })
        assertEquals(4L, result.first().revision)
        assertEquals(10L, result.first().createdAtMs)
        assertEquals("nouveau titre", result.first().link.title)
    }

    @Test
    fun addThenDeleteCancelsUnsyncedOperation() {
        val add = operation("add", PendingActionType.ADD, link(id = -1), revision = 2L)
        val result = coalescePendingOperation(
            listOf(add),
            PendingActionType.DELETE,
            link(id = -1),
            "delete"
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun flushDoesNotRemoveOrOverwriteConcurrentRevision() {
        val snapshot = operation("op", revision = 2L)
        val concurrent = snapshot.copy(revision = 3L, link = link(title = "modification"))
        val other = operation("other", PendingActionType.ADD, link(2, "https://example.test/autre"))
        val current = listOf(concurrent, other)

        assertEquals(current, reconcileFlushedOperation(current, snapshot, completed = true))
    }

    @Test
    fun flushRemovesOnlyTheUnchangedSnapshot() {
        val snapshot = operation("op")
        val other = operation("other", PendingActionType.ADD, link(2, "https://example.test/autre"))
        val result = reconcileFlushedOperation(listOf(snapshot, other), snapshot, completed = true)
        assertEquals(listOf(other), result)
    }

    @Test
    fun directSuccessReplacesTheStaleOfflineCacheWithoutAnotherRequest() {
        val original = link(title = "ancienne version")
        val synced = link(title = "version serveur")
        val other = link(id = 2, url = "https://example.test/autre", title = "autre")
        val confirmed = operation("confirmed", link = original)
        val pendingOther = operation("other", link = other)

        val result = applyDirectlySyncedLinkState(
            currentLinks = listOf(original, other),
            currentQueue = listOf(confirmed, pendingOther),
            original = original,
            synced = synced
        )

        assertEquals(listOf(synced, other), result.links)
        assertEquals(listOf(pendingOther), result.queue)
    }

    @Test
    fun directSuccessMatchesByIdentityWhenMetadataDiffer() {
        val original = link(title = "avant")
        val cached = original.copy(created = "ancienne date locale")
        val synced = original.copy(title = "après", updated = "nouvelle date")

        val result = applyDirectlySyncedLinkState(
            currentLinks = listOf(cached),
            currentQueue = emptyList(),
            original = original,
            synced = synced
        )

        assertEquals(listOf(synced), result.links)
    }

    @Test
    fun directSuccessPreservesAConcurrentPendingEdit() {
        val original = link(title = "version envoyée")
        val synced = link(title = "version serveur")
        val concurrent = link(title = "édition concurrente")
        val confirmed = operation("confirmed", link = original)
        val newer = operation("newer", link = concurrent, revision = 2L)
        val currentLinks = listOf(original)
        val currentQueue = listOf(confirmed, newer)

        val result = applyDirectlySyncedLinkState(
            currentLinks = currentLinks,
            currentQueue = currentQueue,
            original = original,
            synced = synced
        )

        assertEquals(currentLinks, result.links)
        assertEquals(currentQueue, result.queue)
    }

    @Test
    fun readsTypedAndMessageHttpErrors() {
        assertEquals(401, extractHttpStatusCode(TypedHttpException(401)))
        assertEquals(404, extractHttpStatusCode(IOException("Erreur HTTP 404")))
    }

    private class TypedHttpException(val statusCode: Int) : Exception()
}
