package com.straangli.shaarli.data

import java.util.UUID

/** Identifiant persisté pour les notes locales qui n'ont pas d'identifiant serveur. */
fun ensureLocalIdentity(link: ShaarliLink): ShaarliLink =
    if (link.id <= 0 && link.localId.isBlank()) {
        link.copy(localId = UUID.randomUUID().toString())
    } else {
        link
    }

/** Migration déterministe des anciennes notes, afin que les deux caches partagent la même identité. */
fun migrateLocalIdentity(link: ShaarliLink): ShaarliLink {
    if (link.id < 0) return ensureLocalIdentity(link)
    if (link.id > 0 || link.localId.isNotBlank()) return link
    val fields = listOf(
        link.url.trim(), link.title, link.description, link.created, link.updated,
        link.shorturl, link.isPrivate.toString(), link.tags.joinToString("\u0001")
    )
    val id = UUID.nameUUIDFromBytes(fields.joinToString("\u0002").toByteArray(Charsets.UTF_8))
    return link.copy(localId = id.toString())
}

/** Identité utilisée pour ne jamais confondre deux notes locales. */
internal fun linksHaveSameIdentity(first: ShaarliLink, second: ShaarliLink): Boolean {
    if (first.localId.isNotBlank() && second.localId.isNotBlank()) {
        return first.localId == second.localId
    }
    val sameUrl = first.url.isNotBlank() && second.url.isNotBlank() &&
        first.url.equals(second.url, ignoreCase = true)
    val sameBlankNoteContent = first.url.isBlank() && second.url.isBlank() &&
        first.title == second.title && first.description == second.description
    if (first.id > 0 && second.id > 0) {
        return first.id == second.id || sameUrl
    }
    if (first.id != 0 && second.id != 0) {
        return first.id == second.id || sameUrl || sameBlankNoteContent
    }
    if (sameUrl || sameBlankNoteContent) return true
    if (first.localId.isBlank() || second.localId.isBlank()) {
        val firstWithoutLocalId = first.copy(localId = "")
        val secondWithoutLocalId = second.copy(localId = "")
        if (firstWithoutLocalId == secondWithoutLocalId) return true
    }
    return first == second
}

/** Base stable pour un favori ou une sélection. */
internal fun linkIdentityBase(link: ShaarliLink): String {
    if (link.id > 0) return "id:${link.id}"
    if (link.localId.isNotBlank()) return "local-id:${link.localId}"
    if (link.url.isNotBlank()) return "url:${link.url.trim().lowercase()}"
    val legacyFields = listOf(
        link.title,
        link.description,
        link.created,
        link.updated,
        link.shorturl,
        link.isPrivate.toString(),
        link.tags.joinToString("\u0001")
    )
    return "legacy:${legacyFields.joinToString("\u0002")}"
}

internal fun applyPendingOperationsToLinks(
    links: List<ShaarliLink>,
    operations: List<PendingLinkOperation>
): List<ShaarliLink> {
    var result = links
    for (operation in operations) {
        when (operation.type) {
            PendingActionType.DELETE -> {
                result = result.filterNot { linksHaveSameIdentity(it, operation.link) }
            }
            PendingActionType.EDIT -> {
                result = result.map {
                    if (linksHaveSameIdentity(it, operation.link)) operation.link else it
                }
            }
            PendingActionType.ADD -> {
                if (result.none { linksHaveSameIdentity(it, operation.link) }) {
                    result = listOf(operation.link) + result
                }
            }
        }
    }
    return result
}

private fun favoriteInstancePrefix(instanceUrl: String): String =
    instanceUrl.trim().trimEnd('/').lowercase()

/** Les identifiants serveur ne sont valides que dans l'instance qui les a créés. */
fun linkFavoriteKeys(link: ShaarliLink, instanceUrl: String = ""): Set<String> = buildSet {
    val prefix = "instance:${favoriteInstancePrefix(instanceUrl)}|"
    add(prefix + linkIdentityBase(link))
    if (link.localId.isNotBlank()) {
        add(prefix + "local-id:${link.localId}")
    }
}
