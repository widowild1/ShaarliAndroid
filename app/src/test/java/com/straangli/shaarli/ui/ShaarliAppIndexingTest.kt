package com.straangli.shaarli.ui

import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.data.ShaarliLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaarliAppIndexingTest {
    private fun link(id: Int, title: String = "Lien $id") = ShaarliLink(
        id = id,
        title = title,
        url = "https://example.test/$id",
        description = "Description $id",
        tags = listOf("tag$id"),
        isPrivate = false,
        created = "created"
    )

    @Test
    fun rebuildReusesUnchangedIndexedEntries() {
        val first = link(1, "un")
        val second = link(2, "deux")
        val previous = buildIndexedLinks(listOf(first, second))
        val updatedSecond = second.copy(title = "nouveau")

        val rebuilt = buildIndexedLinks(listOf(first, updatedSecond), previous)

        assertSame(previous[0], rebuilt[0])
        assertNotSame(previous[1], rebuilt[1])
        assertEquals("nouveau", rebuilt[1].link.title)
        assertEquals(previous[0].searchableText, rebuilt[0].searchableText)
    }

    @Test
    fun pageKeepsOnlyRequestedPageAndExactTotal() {
        val indexed = buildIndexedLinks((1..5).map { link(it) })

        val (total, page) = pageIndexedLinks(
            indexedSource = indexed,
            query = "",
            visibility = LinkVisibility.ALL,
            tags = emptyList(),
            pageOffset = 1,
            limit = 2
        )

        assertEquals(5, total)
        assertEquals(listOf(2, 3), page.map { it.id })
    }

    @Test
    fun pageBeyondTotalReturnsEmptyWithoutLosingTotal() {
        val indexed = buildIndexedLinks((1..5).map { link(it) })

        val (total, page) = pageIndexedLinks(
            indexedSource = indexed,
            query = "",
            visibility = LinkVisibility.ALL,
            tags = emptyList(),
            pageOffset = 10,
            limit = 20
        )

        assertEquals(5, total)
        assertTrue(page.isEmpty())
    }
}
