import java.time.LocalDate
import java.time.format.DateTimeFormatter

object DateTagHelper {
    private val formatter: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE // AAAAMMJJ

    fun todayTag(date: LocalDate = LocalDate.now()): String {
        return date.format(formatter)
    }

    fun ensureDateTag(
        tags: List<String>,
        date: LocalDate = LocalDate.now()
    ): List<String> {
        val tag = todayTag(date).removePrefix("#").trim()
        val normalized = tags
            .flatMap { it.split(',', ' ') }
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }

        return if (normalized.any { it.equals(tag, ignoreCase = true) }) {
            normalized
        } else {
            normalized + tag
        }
    }

    fun ensureDateTagInRawInput(
        rawTags: String,
        date: LocalDate = LocalDate.now()
    ): String {
        val parts = rawTags
            .split(',', ' ')
            .map { it.trim().removePrefix("#").trim() }
            .filter { it.isNotEmpty() }
        return ensureDateTag(parts, date).joinToString(" ")
    }
}