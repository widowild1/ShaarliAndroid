package com.straangli.shaarli.ui

import com.straangli.shaarli.data.ShaarliLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingLinkTest {
    private fun link(
        id: Int = 1,
        url: String = "https://example.test/$id",
        tags: List<String> = emptyList()
    ) = ShaarliLink(
        id = id,
        title = "Lien $id",
        url = url,
        description = "",
        tags = tags,
        isPrivate = false,
        created = "created"
    )

    @Test
    fun pendingDetectionCoversIdsAndTrimmedUrls() {
        val item = link(id = 7, url = "  https://example.test/7  ")

        assertTrue(isPendingListingLink(item, pendingSyncIds = setOf(7), pendingSyncUrls = emptySet()))
        assertTrue(
            isPendingListingLink(
                item,
                pendingSyncIds = emptySet(),
                pendingSyncUrls = setOf("https://example.test/7")
            )
        )
        assertFalse(isPendingListingLink(item, pendingSyncIds = emptySet(), pendingSyncUrls = emptySet()))
    }

    @Test
    fun nonPositiveIdsAreAlwaysPending() {
        assertTrue(isPendingListingLink(link(id = -1), emptySet(), emptySet()))
        assertTrue(isPendingListingLink(link(id = 0), emptySet(), emptySet()))
        assertFalse(isPendingListingLink(link(id = 1), emptySet(), emptySet()))
    }

    @Test
    fun hiddenTagFilteringIsCaseInsensitiveAndOptional() {
        val visible = link(id = 1, tags = listOf("actualite"))
        val hidden = link(id = 2, tags = listOf("#Privé"))
        val source = listOf(visible, hidden)

        assertEquals(source, filterHiddenTagLinks(source, hiddenTagEnabled = false, hiddenTagName = "privé"))
        assertEquals(
            listOf(visible),
            filterHiddenTagLinks(source, hiddenTagEnabled = true, hiddenTagName = "#PRIVÉ")
        )
    }

    @Test
    fun hiddenTagNameDetectionRespectsConfiguration() {
        assertTrue(isHiddenTagName("#Privé", hiddenTagEnabled = true, hiddenTagName = "privé"))
        assertFalse(isHiddenTagName("Privé", hiddenTagEnabled = false, hiddenTagName = "privé"))
        assertFalse(isHiddenTagName("Autre", hiddenTagEnabled = true, hiddenTagName = "privé"))
        assertFalse(isHiddenTagName("Privé", hiddenTagEnabled = true, hiddenTagName = " "))
    }
}
