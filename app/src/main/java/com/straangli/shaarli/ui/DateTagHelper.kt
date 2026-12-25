package com.straangli.shaarli.ui

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

object DateTagHelper {
    private val formatter: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE // AAAAMMJJ

    fun todayUtcTag(date: LocalDate = LocalDate.now(ZoneOffset.UTC)): String {
        return date.format(formatter)
    }

    fun ensureTodayUtcTag(
        tags: List<String>,
        date: LocalDate = LocalDate.now(ZoneOffset.UTC)
    ): List<String> {
        val dateTag = todayUtcTag(date)
        val cleaned = tags
            .flatMap { it.split(',', ' ') }
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }

        return if (cleaned.any { it.equals(dateTag, ignoreCase = true) }) {
            cleaned
        } else {
            cleaned + dateTag
        }
    }
}