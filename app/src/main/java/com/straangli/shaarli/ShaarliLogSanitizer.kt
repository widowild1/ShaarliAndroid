package com.straangli.shaarli

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** Supprime les secrets des messages de diagnostic avant leur journalisation. */
object ShaarliLogSanitizer {
    private val bearerRegex = Regex("(?i)(bearer\\s+)[^\\s]+")
    private val secretPrefixRegex = Regex("(?i)(secretPrefix=)[^\\s]+")
    private val urlRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)

    /* Les valeurs JSON entre guillemets peuvent contenir des espaces et des échappements. */
    private val jsonAssignmentRegex = Regex(
        "([\"']?[A-Za-z_][A-Za-z0-9_.-]*[\"']?\\s*:\\s*)" +
            "(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|[^,\\s{}\\[\\]]+)"
    )

    /* Reconnaît aussi les paramètres en début de chaîne, après &, ; ou un espace. */
    private val queryAssignmentRegex = Regex(
        "(^|[&?;\\s])([^&?=;\\s]+)\\s*=\\s*([^&?;\\s]*)",
        RegexOption.MULTILINE
    )

    private val sensitiveKeys = setOf(
        "token",
        "apitoken",
        "accesstoken",
        "refreshtoken",
        "idtoken",
        "authtoken",
        "authorization",
        "secret",
        "clientsecret",
        "apisecret",
        "password",
        "passwd",
        "apikey",
        "secretprefix"
    )

    fun sanitize(message: String): String {
        var sanitized = redactJsonAssignments(message)
        sanitized = redactQueryAssignments(sanitized)
        sanitized = sanitized
            .replace(bearerRegex) { "${it.groupValues[1]}[TOKEN expurgé]" }
            .replace(secretPrefixRegex) { "${it.groupValues[1]}[EXPURGÉ]" }
        return sanitized.replace(urlRegex, "[URL expurgée]")
    }

    private fun redactJsonAssignments(message: String): String = message.replace(jsonAssignmentRegex) { match ->
        val prefix = match.groupValues[1]
        val key = prefix.substringBefore(':').trim().trim('"', '\'')
        if (!isSensitiveKey(key)) {
            match.value
        } else {
            val rawValue = match.groupValues[2]
            val quote = when {
                rawValue.startsWith("\"") -> "\""
                rawValue.startsWith("'") -> "'"
                else -> ""
            }
            "$prefix$quote[EXPURGÉ]$quote"
        }
    }

    private fun redactQueryAssignments(message: String): String = message.replace(queryAssignmentRegex) { match ->
        val delimiter = match.groupValues[1]
        val key = match.groupValues[2]
        if (isSensitiveKey(key)) {
            "$delimiter$key=[EXPURGÉ]"
        } else {
            match.value
        }
    }

    private fun isSensitiveKey(rawKey: String): Boolean {
        val decoded = runCatching {
            URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
        }.getOrDefault(rawKey)
        val normalized = decoded.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[-_\\s]"), "")
        return normalized in sensitiveKeys
    }
}
