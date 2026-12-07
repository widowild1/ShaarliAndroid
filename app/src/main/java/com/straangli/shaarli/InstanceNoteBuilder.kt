package com.straangli.shaarli

object InstanceNoteBuilder {

    fun normalizeInstanceUrl(baseUrl: String): String {
        return baseUrl.trim().trimEnd('/')
    }

    /**
     * Construit un bloc de note à insérer dans la description d'un lien,
     * incluant l'URL de l'instance Shaarli (et éventuellement un chemin ou ID de lien).
     */
    fun buildNoteBlock(
        noteText: String,
        instanceBaseUrl: String,
        targetPathOrId: String? = null,
        label: String = "Instance Shaarli"
    ): String {
        val cleanBase = normalizeInstanceUrl(instanceBaseUrl)
        val cleanNote = noteText.trim()
        val targetUrl = buildTargetUrl(cleanBase, targetPathOrId)

        return buildString {
            if (cleanNote.isNotEmpty()) {
                appendLine("Note : $cleanNote")
            }
            if (targetUrl.isNotEmpty()) {
                append("$label : $targetUrl")
            }
        }.trim()
    }

    fun buildTargetUrl(cleanBaseUrl: String, targetPathOrId: String?): String {
        if (cleanBaseUrl.isEmpty()) return ""
        val rawTarget = targetPathOrId?.trim().orEmpty()
        if (rawTarget.isEmpty()) return cleanBaseUrl

        return when {
            rawTarget.startsWith("http://") || rawTarget.startsWith("https://") -> rawTarget
            rawTarget.startsWith("?") || rawTarget.startsWith("#") -> "$cleanBaseUrl/$rawTarget"
            rawTarget.startsWith("/") -> "$cleanBaseUrl$rawTarget"
            rawTarget.all { it.isDigit() } -> "$cleanBaseUrl/?$rawTarget"
            else -> "$cleanBaseUrl/$rawTarget"
        }
    }

    /**
     * Ajoute le bloc de note à une description existante sans doublon immédiat.
     */
    fun appendNoteToDescription(
        existingDescription: String,
        noteBlock: String
    ): String {
        val cleanBlock = noteBlock.trim()
        if (cleanBlock.isEmpty()) return existingDescription

        val current = existingDescription.trimEnd()
        if (current.isEmpty()) return cleanBlock
        if (current.endsWith(cleanBlock)) return current

        return "$current\n\n$cleanBlock"
    }
}