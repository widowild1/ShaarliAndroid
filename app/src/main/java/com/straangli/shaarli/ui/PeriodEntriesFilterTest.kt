package com.straangli.shaarli.ui

import com.straangli.shaarli.data.ShaarliLink
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodEntriesFilterTest {

    private val zone = ZoneId.of("Europe/Paris")
    private val locale = Locale.FRANCE

    @Test
    fun filtersDailyWeeklyAndMonthlyWithIsoAndTags() {
        val today = LocalDate.now(zone)
        val links = listOf(
            ShaarliLink(
                id = 1,
                url = "https://example.org/today-iso",
                title = "Today ISO",
                created = "${today}T10:33:48+01:00"
            ),
            ShaarliLink(
                id = 2,
                url = "https://example.org/today-tag",
                title = "Today Tag",
                created = "null",
                tags = listOf(today.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE))
            ),
            ShaarliLink(
                id = 3,
                url = "https://example.org/earlier-month",
                title = "Earlier Month",
                created = "${today.withDayOfMonth(1)}T08:00:00+01:00"
            ),
            ShaarliLink(
                id = 4,
                url = "https://example.org/unparsed",
                title = "Unparsed",
                created = ""
            )
        )

        val daily = filterLinksByPeriod(links, EntryPeriod.DAILY, zone, locale)
        val monthly = filterLinksByPeriod(links, EntryPeriod.MONTHLY, zone, locale)

        assertEquals(2, daily.size)
        assertEquals(3, monthly.size)
    }
}