package com.straangli.shaarli.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal data class ShaarliPage<T>(
    val items: List<T>,
    val totalCount: Int? = null
)

internal data class ShaarliPaginated<T>(
    val items: List<T>,
    val totalCount: Int?
)

/**
 * Collecte toutes les pages en ne terminant que sur une fin explicite.
 * Une erreur ou une absence de progression annule la collecte : jamais de
 * résultat partiel présenté comme une sauvegarde complète.
 */
internal suspend fun <T> collectAllPages(
    pageSize: Int,
    initialOffset: Int = 0,
    maxPages: Int = 2_000,
    pageSpacingMs: Long = 0L,
    keySelector: (T) -> String,
    deduplicate: Boolean = true,
    fetchPage: suspend (offset: Int, limit: Int) -> ShaarliPage<T>,
    onPageLoaded: (fetchedCount: Int, pageNumber: Int, totalCount: Int?) -> Unit = { _, _, _ -> }
): ShaarliPaginated<T> {
    require(pageSize in 1..500) { "La taille de page doit être comprise entre 1 et 500" }
    require(initialOffset >= 0) { "L'offset doit être positif ou nul" }
    require(maxPages > 0) { "Le nombre maximal de pages doit être positif" }
    require(pageSpacingMs >= 0L) { "Le délai entre pages doit être positif ou nul" }

    val all = mutableListOf<T>()
    val seenKeys = HashSet<String>()
    var offset = initialOffset
    var pageNumber = 0
    var knownTotal: Int? = null

    while (pageNumber < maxPages) {
        currentCoroutineContext().ensureActive()
        if (pageNumber > 0 && pageSpacingMs > 0L) delay(pageSpacingMs)

        val page = fetchPage(offset, pageSize)
        currentCoroutineContext().ensureActive()
        if (page.totalCount != null) knownTotal = page.totalCount
        val total = page.totalCount ?: knownTotal

        if (page.items.isEmpty()) {
            if (total != null && offset < total) {
                error("Pagination incomplète à l'offset $offset : total annoncé $total")
            }
            return ShaarliPaginated(all, total)
        }

        var newCount = 0
        for (item in page.items) {
            val shouldAdd = !deduplicate || seenKeys.add(keySelector(item))
            if (shouldAdd) {
                all.add(item)
                newCount++
            }
        }

        pageNumber++
        offset += page.items.size
        onPageLoaded(all.size, pageNumber, total)

        val reachedTotal = total != null && offset >= total
        // Sans total annoncé, une page courte peut être plafonnée par le serveur.
        // On continue donc jusqu'à une page vide explicite pour ne pas tronquer l'export.
        if (reachedTotal) return ShaarliPaginated(all, total)
        if (newCount == 0) {
            error("Pagination sans progression à l'offset $offset")
        }
    }

    error("Pagination incomplète après $maxPages pages")
}
