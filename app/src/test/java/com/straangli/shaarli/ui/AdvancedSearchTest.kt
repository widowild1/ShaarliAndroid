package com.straangli.shaarli.ui

import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.data.ShaarliLink
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedSearchTest {
    private fun link(
        id: Int = 1,
        url: String = "https://www.example.com/article",
        updated: String = "2024-01-02T11:00:00Z",
        created: String = "2024-01-01T10:00:00Z"
    ) = ShaarliLink(
        id = id,
        title = "Lien",
        url = url,
        description = "",
        tags = emptyList(),
        isPrivate = false,
        created = created,
        updated = updated
    )

    @Test
    fun domainMatchesExactAndSubdomainsButNotLookalikes() {
        assertTrue(linkMatchesAdvancedFilters(link(), "example.com", null, null))
        assertTrue(linkMatchesAdvancedFilters(link(url = "https://blog.example.com/a"), "www.example.com", null, null))
        assertFalse(linkMatchesAdvancedFilters(link(url = "https://notexample.com/a"), "example.com", null, null))
        assertFalse(linkMatchesAdvancedFilters(link(url = "https://example.com.evil.test/a"), "example.com", null, null))
    }

    @Test
    fun domainAcceptsAFullUrlAndIgnoresCase() {
        assertTrue(
            linkMatchesAdvancedFilters(
                link(url = "https://Example.COM/article"),
                " HTTPS://WWW.EXAMPLE.COM/path ",
                null,
                null
            )
        )
    }

    @Test
    fun domainSupportsInternationalHosts() {
        assertTrue(
            linkMatchesAdvancedFilters(
                link(url = "https://démo.example.com/article"),
                "démo.example.com",
                null,
                null
            )
        )
    }

    @Test
    fun datesAcceptIsoAndCompactShaarliValues() {
        assertEquals(LocalDate.of(2024, 1, 2), parseListingDate("2024-01-02T11:00:00Z"))
        assertEquals(LocalDate.of(2024, 1, 2), parseListingDate("20240102T110000Z"))
        assertEquals(LocalDate.of(2024, 1, 2), parseListingDate("20240102"))
    }

    @Test
    fun dateRangeIsInclusiveAndUsesUpdatedBeforeCreated() {
        val dated = link(updated = "20240102", created = "20230101")
        assertTrue(linkMatchesAdvancedFilters(dated, "", LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 2)))
        assertFalse(linkMatchesAdvancedFilters(dated, "", LocalDate.of(2024, 1, 3), null))
        assertFalse(linkMatchesAdvancedFilters(dated, "", null, LocalDate.of(2024, 1, 1)))
    }

    @Test
    fun undatedLinkDoesNotMatchARequestedDateRange() {
        val undated = link(updated = "", created = "")
        assertFalse(linkMatchesAdvancedFilters(undated, "", LocalDate.of(2024, 1, 1), null))
        assertTrue(linkMatchesAdvancedFilters(undated, "", null, null))
    }

    @Test
    fun invalidDateFilterMatchesNothingAndIsReportedInvalid() {
        assertFalse(isListingDateFilterValid("date-invalide"))
        assertFalse(isListingDateFilterValid("2024-01-01junk"))
        assertFalse(isListingDateFilterValid("20240101junk"))
        val (total, page) = pageIndexedLinks(
            indexedSource = buildIndexedLinks(listOf(link())),
            query = "",
            visibility = LinkVisibility.ALL,
            tags = emptyList(),
            pageOffset = 0,
            limit = 20,
            advancedDateFrom = "date-invalide"
        )

        assertEquals(0, total)
        assertTrue(page.isEmpty())
    }

    @Test
    fun advancedFiltersAreAppliedBeforePaginationAndExport() {
        val source = listOf(
            link(id = 1, url = "https://example.com/first"),
            link(id = 2, url = "https://other.test/second"),
            link(id = 3, url = "https://blog.example.com/third")
        )
        val indexed = buildIndexedLinks(source)

        val (total, page) = pageIndexedLinks(
            indexedSource = indexed,
            query = "",
            visibility = LinkVisibility.ALL,
            tags = emptyList(),
            pageOffset = 0,
            limit = 1,
            advancedDomain = "example.com"
        )
        val export = filterLinksForListing(
            source = source,
            query = "",
            visibility = LinkVisibility.ALL,
            tags = emptyList(),
            advancedDomain = "example.com"
        )

        assertEquals(2, total)
        assertEquals(listOf(source[0]), page)
        assertEquals(listOf(source[0], source[2]), export)
    }
}
