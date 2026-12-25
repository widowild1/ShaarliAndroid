package com.straangli.shaarli.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliFullSyncPaginationTest {

    @Test
    fun emptyPageBeforeKnownTotalIsPartialAndDoesNotAdvance() {
        val decision = fullSyncPageDecision(
            currentOffset = 40,
            pageSize = 50,
            itemCount = 0,
            totalCount = 100
        )

        assertEquals(40, decision.nextOffset)
        assertFalse(decision.completedAllPages)
        assertTrue(decision.shouldStop)
    }

    @Test
    fun emptyPageAtKnownTotalCompletes() {
        val decision = fullSyncPageDecision(
            currentOffset = 100,
            pageSize = 50,
            itemCount = 0,
            totalCount = 100
        )

        assertEquals(100, decision.nextOffset)
        assertTrue(decision.completedAllPages)
        assertTrue(decision.shouldStop)
    }

    @Test
    fun shortPageBeforeKnownTotalIsNotComplete() {
        val decision = fullSyncPageDecision(
            currentOffset = 0,
            pageSize = 50,
            itemCount = 20,
            totalCount = 100
        )

        assertEquals(20, decision.nextOffset)
        assertFalse(decision.completedAllPages)
        assertTrue(decision.shouldStop)
    }

    @Test
    fun failedPageKeepsCurrentOffset() {
        val decision = fullSyncPageDecision(
            currentOffset = 50,
            pageSize = 50,
            itemCount = null,
            totalCount = 100
        )

        assertEquals(50, decision.nextOffset)
        assertFalse(decision.completedAllPages)
        assertTrue(decision.shouldStop)
    }

    @Test
    fun fullPageContinuesWhileKnownTotalRemains() {
        val decision = fullSyncPageDecision(
            currentOffset = 0,
            pageSize = 50,
            itemCount = 50,
            totalCount = 100
        )

        assertEquals(50, decision.nextOffset)
        assertFalse(decision.completedAllPages)
        assertFalse(decision.shouldStop)
    }

    @Test
    fun shortPageWithoutKnownTotalCanComplete() {
        val decision = fullSyncPageDecision(
            currentOffset = 0,
            pageSize = 50,
            itemCount = 20,
            totalCount = null
        )

        assertEquals(20, decision.nextOffset)
        assertTrue(decision.completedAllPages)
        assertTrue(decision.shouldStop)
    }
}
