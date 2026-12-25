package com.straangli.shaarli

/** Supprime les secrets des messages de diagnostic avant leur journalisation. */
object ShaarliLogSanitizer {
    private val bearerRegex = Regex("(?i)(bearer\\s+)[^\\s]+")
    private val secretPrefixRegex = Regex("(?i)(secretPrefix=)[^\\s]+")
    private val secretAssignmentRegex = Regex("(?i)(api[_-]?token|access[_-]?token|token)=[^\\s&]+")
    private val urlRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)

    fun sanitize(message: String): String = message
        .replace(bearerRegex) { "${it.groupValues[1]}[TOKEN expurgé]" }
        .replace(secretPrefixRegex) { "${it.groupValues[1]}[EXPURGÉ]" }
        .replace(secretAssignmentRegex) { "${it.groupValues[1]}=[EXPURGÉ]" }
        .replace(urlRegex, "[URL expurgée]")
}
