package com.straangli.shaarli.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OfflineSyncInstanceTest {
    private val instanceA = "https://a.example.test"
    private val instanceB = "https://b.example.test"

    private fun link(title: String = "titre") = ShaarliLink(
        id = 1,
        title = title,
        url = "https://example.test/lien",
        description = "description",
        tags = emptyList(),
        isPrivate = false,
        created = "created"
    )

    private fun operation(
        id: String,
        link: ShaarliLink = link(),
        revision: Long = 1L,
        instanceUrl: String? = null
    ) = PendingLinkOperation(
        opId = id,
        type = PendingActionType.EDIT,
        link = link,
        createdAtMs = 10L,
        revision = revision,
        instanceUrl = instanceUrl
    )

    @Test
    fun instanceUrlsAreNormalizedForStableStorageKeys() {
        assertEquals(
            "https://a.example.test/shaarli",
            normalizeInstanceUrl("  HTTPS://A.EXAMPLE.TEST:443/shaarli/  ")
        )
        assertEquals("http://a.example.test", normalizeInstanceUrl("HTTP://A.EXAMPLE.TEST:80/"))
        assertEquals(
            instanceStorageSuffix(instanceA),
            instanceStorageSuffix(" HTTPS://A.EXAMPLE.TEST:443/ ")
        )
        assertNotEquals(instanceStorageSuffix(instanceA), instanceStorageSuffix(instanceB))
        assertFalse(instanceStorageSuffix(instanceA).contains('/'))
    }

    @Test
    fun coalescenceDoesNotMergeOperationsFromAnotherInstance() {
        val operationA = operation("a", instanceUrl = instanceA)
        val operationB = operation("b", link = link("ancien"), instanceUrl = instanceB)

        val result = coalescePendingOperation(
            queue = listOf(operationA, operationB),
            type = PendingActionType.EDIT,
            link = link("nouveau"),
            opId = "nouvel-id",
            instanceUrl = instanceB
        )

        assertEquals(listOf("a", "b"), result.map { it.opId })
        assertEquals(operationA, result.first())
        assertEquals("nouveau", result.last().link.title)
        assertEquals(2L, result.last().revision)
        assertEquals(instanceB, result.last().instanceUrl)
    }

    @Test
    fun legacyOperationIsNotCoalescedIntoAnInstanceQueue() {
        val legacy = operation("legacy")

        val result = coalescePendingOperation(
            queue = listOf(legacy),
            type = PendingActionType.EDIT,
            link = link("nouveau"),
            opId = "instance-op",
            instanceUrl = instanceA
        )

        assertEquals(2, result.size)
        assertEquals(legacy, result.first())
        assertEquals(instanceA, result.last().instanceUrl)
    }

    @Test
    fun directSuccessRemovesOnlyTheExactSentSnapshot() {
        val original = link("version envoyée")
        val snapshot = operation("op", link = original, revision = 2L, instanceUrl = instanceA)
        val foreign = operation("foreign", link = original, instanceUrl = instanceB)

        val result = reconcileDirectlySyncedOperations(
            currentQueue = listOf(snapshot, foreign),
            original = original,
            instanceUrl = instanceA,
            snapshots = listOf(snapshot)
        )

        assertEquals(listOf(foreign), result)
    }

    @Test
    fun directSuccessPreservesNewerRevisionAndDifferentLinkVersion() {
        val original = link("version envoyée")
        val snapshot = operation("op", link = original, revision = 2L, instanceUrl = instanceA)
        val newerRevision = snapshot.copy(revision = 3L, link = link("édition concurrente"))
        val differentVersion = snapshot.copy(link = link("autre version"))

        assertEquals(
            listOf(newerRevision),
            reconcileDirectlySyncedOperations(
                currentQueue = listOf(newerRevision),
                original = original,
                instanceUrl = instanceA,
                snapshots = listOf(snapshot)
            )
        )
        assertEquals(
            listOf(differentVersion),
            reconcileDirectlySyncedOperations(
                currentQueue = listOf(differentVersion),
                original = original,
                instanceUrl = instanceA,
                snapshots = listOf(snapshot)
            )
        )
    }

    @Test
    fun flushReconciliationNeverRemovesAnotherInstanceWithSameOperationId() {
        val snapshot = operation("same-id", instanceUrl = instanceA)
        val foreign = snapshot.copy(instanceUrl = instanceB)

        assertEquals(
            listOf(foreign),
            reconcileFlushedOperation(listOf(foreign), snapshot, completed = true)
        )
    }
}
