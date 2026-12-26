package com.straangli.shaarli.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.straangli.shaarli.AboutDialog
import com.straangli.shaarli.AddLinkDialog
import com.straangli.shaarli.EditableLink
import com.straangli.shaarli.EditLinkDialog
import com.straangli.shaarli.InstanceNoteBuilder
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliDiagLog
import com.straangli.shaarli.ShaarliJwtSigner
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliRestLinkUpdater
import com.straangli.shaarli.SharedPayload
import com.straangli.shaarli.applyAppLanguage
import com.straangli.shaarli.data.ClientBookmarkCache
import com.straangli.shaarli.data.ConfigRepository
import com.straangli.shaarli.data.applyPendingOperationsToLinks
import com.straangli.shaarli.data.FavoriteLinkStore
import com.straangli.shaarli.data.OfflineSyncManager
import com.straangli.shaarli.data.linkFavoriteKeys
import com.straangli.shaarli.data.linksHaveSameIdentity
import com.straangli.shaarli.data.migrateLocalIdentity
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliConfig
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val FULL_SYNC_PREFS_NAME = "shaarli_full_sync_checkpoint"
private const val KEY_RESUME_OFFSET = "resume_offset"
private const val KEY_RESUME_BASE_URL = "resume_base_url"

private fun editableLinkFromSaved(values: List<*>): EditableLink? {
    if (values.size !in 10..11) return null
    return EditableLink(
        id = (values[0] as? Number)?.toLong() ?: return null,
        url = values[1] as? String ?: return null,
        title = values[2] as? String ?: return null,
        description = values[3] as? String ?: return null,
        tags = (values[4] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        isPrivate = values[5] as? Boolean ?: return null,
        instanceUrl = values[6] as? String ?: return null,
        shorturl = values[7] as? String ?: return null,
        created = values[8] as? String ?: return null,
        updated = values[9] as? String ?: return null,
        localId = (values.getOrNull(10) as? String).orEmpty()
    )
}

private val editableLinkSaver = Saver<EditableLink?, List<Any?>>(
    save = { link ->
        link?.let {
            arrayListOf(
                it.id,
                it.url,
                it.title,
                it.description,
                ArrayList(it.tags),
                it.isPrivate,
                it.instanceUrl,
                it.shorturl,
                it.created,
                it.updated,
                it.localId
            )
        }
    },
    restore = { saved -> (saved as? List<*>)?.let(::editableLinkFromSaved) }
)

internal data class IndexedLink(
    val link: ShaarliLink,
    val normalizedUrl: String,
    val searchableText: String,
    val lowerTags: Set<String>
)

private fun loadResumeOffset(context: Context, baseUrl: String): Int {
    val prefs = context.applicationContext.getSharedPreferences(FULL_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    val savedBase = prefs.getString(KEY_RESUME_BASE_URL, "").orEmpty()
    if (!savedBase.equals(baseUrl.trim().trimEnd('/'), ignoreCase = true)) {
        return 0
    }
    return prefs.getInt(KEY_RESUME_OFFSET, 0).coerceAtLeast(0)
}

private fun saveResumeOffset(context: Context, baseUrl: String, offsetValue: Int) {
    val prefs = context.applicationContext.getSharedPreferences(FULL_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putString(KEY_RESUME_BASE_URL, baseUrl.trim().trimEnd('/'))
        .putInt(KEY_RESUME_OFFSET, offsetValue.coerceAtLeast(0))
        .apply()
}

private fun clearResumeOffset(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences(FULL_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .remove(KEY_RESUME_OFFSET)
        .remove(KEY_RESUME_BASE_URL)
        .apply()
}

private fun lastSyncPreferenceKey(baseUrl: String): String =
    "last_links_sync_at_${baseUrl.trim().trimEnd('/')}"

private fun loadLastLinksSyncAt(context: Context, baseUrl: String): Long {
    if (baseUrl.isBlank()) return 0L
    return context.applicationContext
        .getSharedPreferences(FULL_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        .getLong(lastSyncPreferenceKey(baseUrl), 0L)
        .coerceAtLeast(0L)
}

private fun saveLastLinksSyncAt(context: Context, baseUrl: String, timestampMs: Long) {
    if (baseUrl.isBlank()) return
    context.applicationContext
        .getSharedPreferences(FULL_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putLong(lastSyncPreferenceKey(baseUrl), timestampMs.coerceAtLeast(0L))
        .apply()
}

private fun isNoteTitle(title: String): Boolean {
    val trimmed = title.trim()
    return trimmed.startsWith("Note:", ignoreCase = true) ||
        trimmed.startsWith("Note :", ignoreCase = true)
}

private fun isShaarliNoteUrl(rawUrl: String, instanceBaseUrl: String = ""): Boolean {
    val clean = rawUrl.trim().trimEnd('/').lowercase()
    if (clean.isEmpty()) return true
    if (clean.contains("/shaare/")) return true
    val cleanBase = instanceBaseUrl.trim().trimEnd('/').lowercase()
    return cleanBase.isNotEmpty() && clean == cleanBase
}

private fun ShaarliLink.toEditableLink(instanceUrl: String = ""): EditableLink = EditableLink(
    id = id.toLong(),
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate,
    instanceUrl = instanceUrl,
    shorturl = shorturl,
    created = created,
    updated = updated,
    localId = localId
)

private fun EditableLink.toShaarliLink(original: ShaarliLink): ShaarliLink {
    val resolvedCreated = created.trim()
        .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
        ?: updated.trim().takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
        ?: original.created
    val resolvedUpdated = updated.trim()
        .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
        ?: original.updated
    return original.copy(
        url = url.ifBlank { original.url },
        title = title,
        description = description,
        tags = tags,
        isPrivate = isPrivate,
        created = resolvedCreated,
        updated = resolvedUpdated,
        localId = localId.ifBlank { original.localId }
    )
}

private fun EditableLink.toDomainLink(
    originalId: Int = id.toInt(),
    createdLabel: String = created.trim()
        .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
        ?: updated.trim().takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }.orEmpty(),
    updatedLabel: String = updated.trim()
        .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }.orEmpty(),
    localId: String = this.localId
): ShaarliLink = migrateLocalIdentity(
    ShaarliLink(
        id = originalId,
        url = url,
        title = title,
        description = description,
        tags = tags,
        isPrivate = isPrivate,
        created = createdLabel,
        updated = updatedLabel,
        localId = localId
    )
)

private fun preserveLocalIdentities(
    fetched: List<ShaarliLink>,
    existing: List<ShaarliLink>
): List<ShaarliLink> = fetched.map { incoming ->
    val match = existing.firstOrNull { candidate ->
        (incoming.localId.isNotBlank() && candidate.localId == incoming.localId) ||
            (incoming.id != 0 && candidate.id == incoming.id) ||
            (incoming.url.isNotBlank() && candidate.url.equals(incoming.url, ignoreCase = true))
    } ?: existing.firstOrNull { candidate ->
        incoming.url.isBlank() && candidate.url.isBlank() &&
            incoming.title == candidate.title && incoming.description == candidate.description
    }
    if (match == null) {
        incoming
    } else {
        incoming.copy(localId = incoming.localId.ifBlank { match.localId })
    }
}

private fun normalizeComparableUrl(rawUrl: String): String =
    rawUrl.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')
        .lowercase()

internal data class FullSyncPageDecision(
    val nextOffset: Int,
    val completedAllPages: Boolean,
    val shouldStop: Boolean
)

/**
 * Décide si une page réussie permet de poursuivre ou de terminer la synchro.
 * Un total connu prime sur la taille de page : une page courte ou vide avant
 * ce total est une pagination partielle, pas une fin de synchronisation.
 */
internal fun fullSyncPageDecision(
    currentOffset: Int,
    pageSize: Int,
    itemCount: Int?,
    totalCount: Int?
): FullSyncPageDecision {
    val safeOffset = currentOffset.coerceAtLeast(0)
    if (itemCount == null) {
        // Aucun avancement n'est autorisé après un échec ou une réponse invalide.
        return FullSyncPageDecision(
            nextOffset = safeOffset,
            completedAllPages = false,
            shouldStop = true
        )
    }

    val safePageSize = pageSize.coerceAtLeast(1)
    val safeItemCount = itemCount.coerceAtLeast(0)
    val nextOffset = (safeOffset.toLong() + safeItemCount)
        .coerceAtMost(Int.MAX_VALUE.toLong())
        .toInt()
    val completedAllPages = when {
        totalCount != null -> nextOffset >= totalCount
        safeItemCount < safePageSize -> true
        else -> false
    }
    val shouldStop = completedAllPages || safeItemCount == 0 ||
        (totalCount != null && safeItemCount < safePageSize)
    return FullSyncPageDecision(
        nextOffset = nextOffset,
        completedAllPages = completedAllPages,
        shouldStop = shouldStop
    )
}

internal fun buildIndexedLinks(
    source: List<ShaarliLink>,
    previous: List<IndexedLink> = emptyList()
): List<IndexedLink> {
    val previousByLink = previous.associateBy { it.link }
    return source.map { item ->
        previousByLink[item] ?: run {
            val searchable = buildString(item.title.length + item.url.length + item.description.length + 32) {
                append(item.title.lowercase())
                append(' ')
                append(item.url.lowercase())
                append(' ')
                append(item.description.lowercase())
                item.tags.forEach { tag ->
                    append(' ')
                    append(tag.lowercase())
                }
            }
            IndexedLink(
                link = item,
                normalizedUrl = normalizeComparableUrl(item.url),
                searchableText = searchable,
                lowerTags = item.tags.map { it.lowercase() }.toSet()
            )
        }
    }
}

internal fun mergeListsFast(
    primary: List<ShaarliLink>,
    secondary: List<ShaarliLink>
): List<ShaarliLink> {
    val seenIds = HashSet<Int>(primary.size + secondary.size)
    val seenUrls = HashSet<String>(primary.size + secondary.size)
    val localIdIndices = mutableMapOf<String, Int>()
    val out = ArrayList<ShaarliLink>(primary.size + secondary.size)

    fun addItem(item: ShaarliLink) {
        val isNoteEntry = isNoteTitle(item.title) || isShaarliNoteUrl(item.url)
        val normUrl = if (item.url.isNotBlank() && !isNoteEntry) {
            normalizeComparableUrl(item.url)
        } else {
            ""
        }
        val localId = item.localId.trim()
        val existingLocalIndex = localIdIndices[localId]
        if (localId.isNotEmpty() && existingLocalIndex != null) {
            val existing = out[existingLocalIndex]
            if (existing.id <= 0 && item.id > 0) {
                out[existingLocalIndex] = item
                seenIds.add(item.id)
                if (normUrl.isNotEmpty()) seenUrls.add(normUrl)
            }
            return
        }

        val idOk = item.id == 0 || seenIds.add(item.id)
        val urlOk = normUrl.isEmpty() || seenUrls.add(normUrl)
        if (!idOk || !urlOk) return
        out.add(item)
        if (localId.isNotEmpty()) {
            localIdIndices[localId] = out.lastIndex
        }
    }

    primary.forEach(::addItem)
    secondary.forEach(::addItem)
    return out
}

private fun matchesIndexedLink(
    entry: IndexedLink,
    cleanQuery: String,
    cleanTags: List<String>,
    cleanHiddenTag: String,
    shouldHideTag: Boolean,
    visibility: LinkVisibility
): Boolean {
    val item = entry.link
    if (shouldHideTag && cleanHiddenTag in entry.lowerTags) return false
    val matchesVisibility = when (visibility) {
        LinkVisibility.ALL -> true
        LinkVisibility.PUBLIC -> !item.isPrivate
        LinkVisibility.PRIVATE -> item.isPrivate
    }
    val matchesQuery = cleanQuery.isEmpty() || entry.searchableText.contains(cleanQuery)
    val matchesTags = cleanTags.isEmpty() || cleanTags.all { it in entry.lowerTags }
    return matchesVisibility && matchesQuery && matchesTags
}

private fun filterIndexedLinks(
    indexedSource: List<IndexedLink>,
    query: String,
    visibility: LinkVisibility,
    tags: List<String>,
    hiddenTagEnabled: Boolean = false,
    hiddenTag: String = ""
): List<ShaarliLink> {
    val cleanQuery = query.trim().lowercase()
    val cleanTags = tags.map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }
    val cleanHiddenTag = hiddenTag.trim().removePrefix("#").lowercase()
    val shouldHideTag = hiddenTagEnabled && cleanHiddenTag.isNotEmpty()

    return indexedSource.asSequence()
        .filter { entry ->
            matchesIndexedLink(
                entry = entry,
                cleanQuery = cleanQuery,
                cleanTags = cleanTags,
                cleanHiddenTag = cleanHiddenTag,
                shouldHideTag = shouldHideTag,
                visibility = visibility
            )
        }
        .map { it.link }
        .toList()
}

internal fun pageIndexedLinks(
    indexedSource: List<IndexedLink>,
    query: String,
    visibility: LinkVisibility,
    tags: List<String>,
    pageOffset: Int,
    limit: Int,
    hiddenTagEnabled: Boolean = false,
    hiddenTag: String = "",
    advancedDomain: String = "",
    advancedDateFrom: String = "",
    advancedDateTo: String = ""
): Pair<Int, List<ShaarliLink>> {
    val cleanQuery = query.trim().lowercase()
    val cleanTags = tags.map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }
    val cleanHiddenTag = hiddenTag.trim().removePrefix("#").lowercase()
    val shouldHideTag = hiddenTagEnabled && cleanHiddenTag.isNotEmpty()
    val advancedFrom = parseListingFilterDate(advancedDateFrom)
    val advancedTo = parseListingFilterDate(advancedDateTo)
    val safeOffset = pageOffset.coerceAtLeast(0)
    val safeLimit = limit.coerceAtLeast(0)
    if (!isListingDateFilterValid(advancedDateFrom) || !isListingDateFilterValid(advancedDateTo)) {
        return 0 to emptyList()
    }
    val page = ArrayList<ShaarliLink>(safeLimit)
    var total = 0

    for (entry in indexedSource) {
        if (!linkMatchesAdvancedFilters(
                link = entry.link,
                domain = advancedDomain,
                dateFrom = advancedFrom,
                dateTo = advancedTo
            )
        ) {
            continue
        }
        if (!matchesIndexedLink(
                entry = entry,
                cleanQuery = cleanQuery,
                cleanTags = cleanTags,
                cleanHiddenTag = cleanHiddenTag,
                shouldHideTag = shouldHideTag,
                visibility = visibility
            )
        ) {
            continue
        }
        val matchIndex = total
        total++
        if (matchIndex >= safeOffset && matchIndex - safeOffset < safeLimit) {
            page.add(entry.link)
        }
    }
    return total to page
}

private fun filterCachedLinks(
    source: List<ShaarliLink>,
    query: String,
    visibility: LinkVisibility,
    tags: List<String>,
    hiddenTagEnabled: Boolean = false,
    hiddenTag: String = ""
): List<ShaarliLink> = filterIndexedLinks(
    indexedSource = buildIndexedLinks(source),
    query = query,
    visibility = visibility,
    tags = tags,
    hiddenTagEnabled = hiddenTagEnabled,
    hiddenTag = hiddenTag
)

internal fun filterLinksForListing(
    source: List<ShaarliLink>,
    query: String,
    visibility: LinkVisibility,
    tags: List<String>,
    hiddenTagEnabled: Boolean = false,
    hiddenTag: String = "",
    advancedDomain: String = "",
    advancedDateFrom: String = "",
    advancedDateTo: String = ""
): List<ShaarliLink> {
    if (!isListingDateFilterValid(advancedDateFrom) || !isListingDateFilterValid(advancedDateTo)) {
        return emptyList()
    }
    val base = filterIndexedLinks(
        indexedSource = buildIndexedLinks(source),
        query = query,
        visibility = visibility,
        tags = tags,
        hiddenTagEnabled = hiddenTagEnabled,
        hiddenTag = hiddenTag
    )
    val from = parseListingFilterDate(advancedDateFrom)
    val to = parseListingFilterDate(advancedDateTo)
    return base.filter { item ->
        linkMatchesAdvancedFilters(item, advancedDomain, from, to)
    }
}

private suspend fun checkAutotagDatePluginEnabled(
    baseUrl: String,
    apiSecret: String
): Boolean? {
    if (baseUrl.isBlank() || apiSecret.isBlank()) return null
    return try {
        val info = ShaarliRestApiV1(baseUrl, apiSecret).fetchInfo().getOrThrow()
        info.settings.enabledPlugins.any { it.equals("autotag_date", ignoreCase = true) }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ShaarliApp(
    configRepository: ConfigRepository,
    incomingShare: SharedPayload?,
    onConsumeShare: () -> Unit,
    backupViewModel: ShaarliBackupViewModel = viewModel()
) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(configRepository.loadConfig()) }
    val cache = remember(context) { ClientBookmarkCache(context) }
    val favoriteStore = remember(context, config.baseUrl) {
        FavoriteLinkStore(context, config.baseUrl)
    }
    val syncNotifications = remember(context) { SyncNotificationManager(context) }
    var favoriteLinks by remember(config.baseUrl) { mutableStateOf(favoriteStore.loadFavorites()) }
    val legacyApiClient = remember { ShaarliApiClient() }

    fun isLinkFavorite(link: ShaarliLink): Boolean =
        linkFavoriteKeys(link, config.baseUrl).any { it in favoriteLinks }

    fun toggleLinkFavorite(link: ShaarliLink) {
        val nextValue = !isLinkFavorite(link)
        favoriteStore.setFavorite(link, nextValue)
        favoriteLinks = favoriteStore.loadFavorites()
    }
    val baseScope = rememberCoroutineScope()
    val exceptionHandler = remember {
        CoroutineExceptionHandler { _, throwable ->
            ShaarliDiagLog.diag(
                "APP_SCOPE_ERR ${throwable.javaClass.simpleName}:${throwable.message.orEmpty().take(160)}"
            )
        }
    }
    val scope = remember(baseScope, exceptionHandler) {
        CoroutineScope(baseScope.coroutineContext + exceptionHandler)
    }
    val snackbarHostState = remember { SnackbarHostState() }

    val initialCachedLinks = remember { cache.loadLinks() }
    val initialCachedTags = remember { cache.loadTags() }

    var allCachedLinksState by remember { mutableStateOf(initialCachedLinks) }
    var currentScreen by remember { mutableStateOf("links") }
    var activeYouTubeTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var links by remember { mutableStateOf(initialCachedLinks.take(20)) }
    var availableTags by remember { mutableStateOf(initialCachedTags) }
    var autotagDateEnabled by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchDomain by rememberSaveable { mutableStateOf("") }
    var searchDateFrom by rememberSaveable { mutableStateOf("") }
    var searchDateTo by rememberSaveable { mutableStateOf("") }
    var advancedSearchActive by remember { mutableStateOf(false) }
    var advancedSearchSource by remember { mutableStateOf<List<ShaarliLink>?>(null) }
    var selectedVisibility by remember { mutableStateOf(LinkVisibility.ALL) }
    var selectedTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var tagFilterInput by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var pageSize by rememberSaveable { mutableIntStateOf(20) }
    val limit = pageSize
    var totalCount by remember {
        mutableStateOf<Int?>(initialCachedLinks.size.takeIf { it > 0 })
    }

    var isLoading by remember { mutableStateOf(false) }
    var isFullSyncing by remember { mutableStateOf(false) }
    var isRefreshingRecentLinks by remember { mutableStateOf(false) }
    var isSyncingSyncThumbnails by remember { mutableStateOf(false) }
    var fullSyncProgressText by remember { mutableStateOf<String?>(null) }
    var globalThumbRefreshTick by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isInstanceViable by remember { mutableStateOf<Boolean?>(null) }
    var isCheckingViability by remember { mutableStateOf(false) }
    var isShowingCachedFallback by remember {
        mutableStateOf(initialCachedLinks.isNotEmpty() || config.cacheAllMode)
    }

    var showSettings by remember { mutableStateOf(config.apiSecret.isBlank()) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showAiConfigDialog by remember { mutableStateOf(false) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var isCreatingLink by remember { mutableStateOf(false) }
    var addLinkError by remember { mutableStateOf<String?>(null) }
    var lastWarnedDuplicateUrl by remember { mutableStateOf<String?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var editingLink by rememberSaveable(stateSaver = editableLinkSaver) {
        mutableStateOf<EditableLink?>(null)
    }
    var deletingLink by remember { mutableStateOf<ShaarliLink?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var draftUrl by rememberSaveable { mutableStateOf("") }
    var draftTitle by rememberSaveable { mutableStateOf("") }

    var linksJob by remember { mutableStateOf<Job?>(null) }
    var tagsJob by remember { mutableStateOf<Job?>(null) }
    var fullSyncJob by remember { mutableStateOf<Job?>(null) }
    var searchDebounceJob by remember { mutableStateOf<Job?>(null) }

    val shareChooserTitle = stringResource(R.string.app_share_link_chooser)
    val aiConfigSavedMsg = stringResource(R.string.ai_config_saved)
    val linkAddedOnlineMsg = stringResource(R.string.app_link_added_online)
    val linkSavedOfflineMsg = stringResource(R.string.app_link_saved_offline)
    val linkUpdatedOnlineMsg = stringResource(R.string.app_link_updated_online)
    val linkUpdatedOfflineMsg = stringResource(R.string.app_link_updated_offline)
    val linkDeletedOnlineMsg = stringResource(R.string.app_link_deleted_online)
    val linkDeletedOfflineMsg = stringResource(R.string.app_link_deleted_offline)
    val duplicateUrlWarningMsg = stringResource(R.string.links_duplicate_url_warning)
    val thumbnailsSyncedMsg = stringResource(R.string.links_thumbnails_synced)

    val cleanBaseUrl = config.baseUrl.trim().trimEnd('/')
    val cleanSecret = config.apiSecret.trim()
    val useCacheEverything = config.cacheAllMode
    var lastLinksSyncAtMs by remember(cleanBaseUrl) {
        mutableStateOf(loadLastLinksSyncAt(context, cleanBaseUrl))
    }

    fun markLinksSynced() {
        if (cleanBaseUrl.isBlank()) return
        val timestamp = System.currentTimeMillis()
        lastLinksSyncAtMs = timestamp
        saveLastLinksSyncAt(context, cleanBaseUrl, timestamp)
    }

    val pluginAlreadyHandlesDate = autotagDateEnabled

    val restApi = remember(cleanBaseUrl, cleanSecret) {
        ShaarliRestApiV1(
            baseUrl = cleanBaseUrl,
            apiSecret = cleanSecret
        )
    }

    val linkUpdater = remember(cleanBaseUrl, cleanSecret) {
        ShaarliRestLinkUpdater(
            baseUrl = cleanBaseUrl,
            apiSecret = cleanSecret
        )
    }

    val offlineSyncManager = remember(context, cleanBaseUrl, cleanSecret) {
        OfflineSyncManager(
            context = context,
            instanceUrl = cleanBaseUrl,
            remoteAddLink = { link ->
                if (cleanBaseUrl.isBlank() || cleanSecret.isBlank()) {
                    Result.failure(IllegalStateException("Configuration Shaarli incomplète"))
                } else {
                    restApi.createLink(link.toEditableLink(instanceUrl = cleanBaseUrl)).map { created ->
                        created.toDomainLink(
                            originalId = created.id.toInt().takeIf { it != 0 } ?: link.id,
                            createdLabel = created.created.ifBlank { created.updated }.ifBlank { link.created },
                            updatedLabel = created.updated.ifBlank { link.updated },
                            localId = link.localId
                        )
                    }
                }
            },
            remoteEditLink = { link ->
                if (cleanBaseUrl.isBlank() || cleanSecret.isBlank()) {
                    Result.failure(IllegalStateException("Configuration Shaarli incomplète"))
                } else {
                    linkUpdater.updateLink(link.toEditableLink(instanceUrl = cleanBaseUrl)).map { saved ->
                        saved.toShaarliLink(link)
                    }
                }
            },
            remoteDeleteLink = { link ->
                if (cleanBaseUrl.isBlank() || cleanSecret.isBlank()) {
                    Result.failure(IllegalStateException("Configuration Shaarli incomplète"))
                } else {
                    linkUpdater.deleteLink(link.id.toLong())
                }
            },
            remoteFetchAllLinks = {
                if (cleanBaseUrl.isBlank() || cleanSecret.isBlank()) {
                    Result.failure(IllegalStateException("Configuration Shaarli incomplète"))
                } else {
                    restApi.fetchAllLinks(
                        pageSize = 100,
                        visibility = LinkVisibility.ALL
                    ).map { editables ->
                        val mapped = editables.mapIndexed { idx, editable ->
                            editable.toDomainLink(
                                originalId = editable.id.toInt().takeIf { it != 0 } ?: (idx + 1),
                                createdLabel = editable.created.ifBlank { editable.updated },
                                updatedLabel = editable.updated
                            )
                        }
                        preserveLocalIdentities(
                            fetched = mapped,
                            existing = allCachedLinksState.ifEmpty { cache.loadLinks() }
                        )
                    }
                }
            }
        )
    }

    val syncedOfflineLinks by offlineSyncManager.cachedLinks.collectAsState()
    val pendingOperations by offlineSyncManager.pendingOperations.collectAsState()
    val isSyncOperationRunning by offlineSyncManager.isSyncing.collectAsState()
    val isOnline by offlineSyncManager.isOnline.collectAsState()

    suspend fun flushQueueOrReportError(notify: Boolean = true): Boolean {
        val result = try {
            offlineSyncManager.flushQueueAndRefresh(refreshRemote = false)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
        val hasPending = offlineSyncManager.pendingOperations.value.isNotEmpty()
        if (result.isSuccess && !hasPending) return true

        val message = result.exceptionOrNull()?.message
            ?: context.getString(R.string.links_sync_pending_error)
        errorMessage = message
        if (notify) {
            snackbarHostState.showSnackbar(message)
            syncNotifications.notifySyncError(message)
        }
        return false
    }

    var mergedCachedSource by remember { mutableStateOf(initialCachedLinks) }
    var indexedCachedSource by remember { mutableStateOf(buildIndexedLinks(initialCachedLinks)) }
    LaunchedEffect(allCachedLinksState, syncedOfflineLinks) {
        delay(120L)
        val computed = withContext(Dispatchers.Default) {
            val merged = mergeListsFast(syncedOfflineLinks, allCachedLinksState)
            val indexed = buildIndexedLinks(merged, indexedCachedSource)
            merged to indexed
        }
        if (computed.first != mergedCachedSource) {
            mergedCachedSource = computed.first
            indexedCachedSource = computed.second
        }
    }

    val cachedLinksCount by remember(mergedCachedSource, isShowingCachedFallback) {
        mutableStateOf(if (isShowingCachedFallback) mergedCachedSource.size else 0)
    }

    val pendingSyncIds = remember(pendingOperations) {
        pendingOperations.map { it.link.id }.filter { it != 0 }.toSet()
    }
    val pendingSyncUrls = remember(pendingOperations) {
        pendingOperations.map { it.link.url.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    DisposableEffect(offlineSyncManager) {
        onDispose {
            offlineSyncManager.unregisterNetworkCallback()
        }
    }

    LaunchedEffect(context, cleanBaseUrl, cleanSecret) {
        EntryThumbnailResolver.configureDiskCache(context)
        EntryThumbnailResolver.configureInstanceBaseUrl(cleanBaseUrl)
        EntryThumbnailResolver.configureBearerTokenProvider {
            if (cleanSecret.isBlank()) {
                null
            } else {
                runCatching { ShaarliJwtSigner.createHs512Token(cleanSecret) }.getOrNull()
            }
        }
    }

    LaunchedEffect(cleanBaseUrl, cleanSecret) {
        if (cleanBaseUrl.isNotBlank() && cleanSecret.isNotBlank()) {
            isCheckingViability = true
            val hasNet = offlineSyncManager.checkCurrentConnectivity()
            val pluginEnabled = checkAutotagDatePluginEnabled(cleanBaseUrl, cleanSecret)
            if (pluginEnabled != null) {
                autotagDateEnabled = pluginEnabled
                isInstanceViable = true
            } else {
                isInstanceViable = if (hasNet) true else false
            }
            isCheckingViability = false
        } else {
            autotagDateEnabled = false
            isInstanceViable = null
            isCheckingViability = false
        }
    }

    suspend fun applyLocalCacheFallback(
        query: String,
        visibility: LinkVisibility,
        tags: List<String>,
        pageOffset: Int,
        requestedLimit: Int = limit
    ): Boolean {
        val currentIndexed = if (advancedSearchActive) {
            buildIndexedLinks(advancedSearchSource ?: mergedCachedSource)
        } else {
            indexedCachedSource
        }
        if (currentIndexed.isEmpty()) {
            if (advancedSearchActive) {
                totalCount = 0
                links = emptyList()
            }
            isShowingCachedFallback = useCacheEverything
            return false
        }
        val pageItems = withContext(Dispatchers.Default) {
            pageIndexedLinks(
                indexedSource = currentIndexed,
                query = query,
                visibility = visibility,
                tags = tags,
                pageOffset = pageOffset,
                limit = requestedLimit,
                hiddenTagEnabled = config.hiddenTagEnabled,
                hiddenTag = config.hiddenTagName,
                advancedDomain = searchDomain,
                advancedDateFrom = searchDateFrom,
                advancedDateTo = searchDateTo
            )
        }
        totalCount = pageItems.first
        links = pageItems.second
        isShowingCachedFallback = true
        return true
    }

    fun formatFullSyncProgress(
        collectedCount: Int,
        currentOffset: Int,
        expectedTotal: Int?,
        retrying: Boolean = false
    ): String {
        val base = if (expectedTotal != null && expectedTotal > 0) {
            val pct = ((collectedCount.toFloat() / expectedTotal.toFloat()) * 100f)
                .toInt()
                .coerceIn(0, 100)
            context.getString(
                R.string.links_full_sync_progress_known,
                collectedCount,
                expectedTotal,
                pct,
                currentOffset
            )
        } else {
            context.getString(
                R.string.links_full_sync_progress_unknown,
                collectedCount,
                currentOffset
            )
        }
        return if (retrying) {
            context.getString(R.string.links_full_sync_retry_401, base)
        } else {
            base
        }
    }

    fun formatThumbnailSyncProgress(done: Int, total: Int): String {
        val pct = if (total > 0) {
            ((done.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        } else {
            100
        }
        return context.getString(
            R.string.links_full_sync_thumbnails_progress,
            done,
            total,
            pct
        )
    }

    suspend fun triggerRecentLinksRefresh(
        recentLimit: Int = 30,
        notifyOnCompletion: Boolean = true
    ) {
        if (cleanBaseUrl.isBlank() || cleanSecret.isBlank() || isFullSyncing) return
        if (!offlineSyncManager.checkCurrentConnectivity()) {
            isInstanceViable = false
            if (notifyOnCompletion) {
                val message = context.getString(R.string.links_offline_recent_refresh)
                snackbarHostState.showSnackbar(message)
                syncNotifications.notifySyncError(message)
            }
            return
        }
        isLoading = true
        errorMessage = null
        try {
            if (!flushQueueOrReportError(notify = notifyOnCompletion)) return
            val res = restApi.fetchLinks(
                offset = 0,
                limit = recentLimit.coerceIn(1, 100),
                searchTerm = "",
                searchTags = emptyList(),
                visibility = LinkVisibility.ALL
            )
            res.onSuccess { page ->
                markLinksSynced()
                val mapped = page.items.mapIndexed { idx, editable ->
                    editable.toDomainLink(
                        originalId = editable.id.toInt().takeIf { it != 0 } ?: (idx + 1),
                        createdLabel = editable.created.ifBlank { editable.updated },
                        updatedLabel = editable.updated
                    )
                }
                if (mapped.isNotEmpty()) {
                    val merged = withContext(Dispatchers.Default) {
                        mergeListsFast(mapped, allCachedLinksState)
                    }
                    allCachedLinksState = merged
                    mergedCachedSource = merged
                    indexedCachedSource = withContext(Dispatchers.Default) {
                        buildIndexedLinks(merged, indexedCachedSource)
                    }
                    withContext(Dispatchers.IO) {
                        cache.saveLinks(merged)
                    }
                    if (currentScreen == "links" && activeYouTubeTarget == null) {
                        applyLocalCacheFallback(
                            query = searchQuery,
                            visibility = selectedVisibility,
                            tags = selectedTags,
                            pageOffset = offset
                        )
                    }
                }
                isInstanceViable = true
                if (notifyOnCompletion) {
                    snackbarHostState.showSnackbar(context.getString(R.string.links_recent_refreshed, mapped.size))
                    syncNotifications.notifySyncCompleted(mapped.size)
                }
            }.onFailure { err ->
                val msg = err.message ?: "Erreur lors du rafraîchissement"
                errorMessage = msg
                if (notifyOnCompletion) {
                    snackbarHostState.showSnackbar(msg)
                    syncNotifications.notifySyncError(msg)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            val message = err.message ?: context.getString(R.string.links_sync_error_generic)
            errorMessage = message
            if (notifyOnCompletion) {
                snackbarHostState.showSnackbar(message)
                syncNotifications.notifySyncError(message)
            }
        } finally {
            isLoading = false
        }
    }

    fun triggerAllCachedThumbnailsSync() {
        if (isFullSyncing) return
        fullSyncJob?.cancel()
        fullSyncJob = scope.launch {
            if (!offlineSyncManager.checkCurrentConnectivity()) {
                isInstanceViable = false
                return@launch
            }
            val allTargets = withContext(Dispatchers.Default) {
                mergedCachedSource.filter {
                    it.url.isNotBlank() && !EntryThumbnailResolver.isKnownWithoutThumbnail(it.url)
                }
            }
            if (allTargets.isEmpty()) return@launch

            isFullSyncing = true
            isSyncingSyncThumbnails = true
            fullSyncProgressText = formatThumbnailSyncProgress(done = 0, total = allTargets.size)
            try {
                EntryThumbnailResolver.syncThumbnailsForLinks(
                    items = allTargets.map { it.url to it.description },
                    concurrency = 3,
                    forceReload = false
                ) { done, total ->
                    fullSyncProgressText = formatThumbnailSyncProgress(done = done, total = total)
                }
                globalThumbRefreshTick += 1
                snackbarHostState.showSnackbar(thumbnailsSyncedMsg)
            } finally {
                isSyncingSyncThumbnails = false
                isFullSyncing = false
                fullSyncProgressText = null
            }
        }
    }

    fun cancelFullSync() {
        fullSyncJob?.cancel()
        fullSyncJob = null
        isFullSyncing = false
        isSyncingSyncThumbnails = false
        fullSyncProgressText = null
    }

    fun triggerFullLinksCacheSync(
        notifyOnCompletion: Boolean = true,
        incremental: Boolean = false,
        forceFullScan: Boolean = true,
        pageSize: Int = 50,
        pageSpacingMs: Long = 500L
    ) {
        if (cleanBaseUrl.isBlank() || cleanSecret.isBlank() || isFullSyncing) return
        fullSyncJob?.cancel()
        fullSyncJob = scope.launch {
            if (!offlineSyncManager.checkCurrentConnectivity()) {
                isInstanceViable = false
                if (notifyOnCompletion) {
                    syncNotifications.notifySyncError(context.getString(R.string.links_offline_recent_refresh))
                }
                return@launch
            }
            val existingBeforeSync = allCachedLinksState.ifEmpty {
                withContext(Dispatchers.IO) { cache.loadLinks() }
            }
            val resumeOffset = if (forceFullScan && !incremental) {
                loadResumeOffset(context, cleanBaseUrl)
            } else {
                0
            }

            isFullSyncing = true
            isSyncingSyncThumbnails = false
            fullSyncProgressText = formatFullSyncProgress(
                collectedCount = 0,
                currentOffset = resumeOffset,
                expectedTotal = existingBeforeSync.size.takeIf { it > 0 }
            )
            try {
                val safePageSize = pageSize.coerceIn(1, 100)
                val safeSpacingMs = pageSpacingMs.coerceAtLeast(0L)
                var currentOffset = resumeOffset
                val collected = ArrayList<ShaarliLink>()
                var expectedTotal: Int? = null
                var completedAllPages = false
                var lastPageError: String? = null
                val retryDelays = listOf(800L, 1_800L, 3_500L, 6_000L)

                while (true) {
                    var pageLoaded = false
                    var reachedEnd = false
                    var hadRetryOnPage = false
                    var pageHad401 = false

                    fullSyncProgressText = formatFullSyncProgress(
                        collectedCount = collected.size,
                        currentOffset = currentOffset,
                        expectedTotal = expectedTotal,
                        retrying = false
                    )

                    for (attempt in 0..retryDelays.size) {
                        if (attempt > 0) {
                            hadRetryOnPage = true
                            fullSyncProgressText = formatFullSyncProgress(
                                collectedCount = collected.size,
                                currentOffset = currentOffset,
                                expectedTotal = expectedTotal,
                                retrying = true
                            )
                        }
                        val res = restApi.fetchLinks(
                            offset = currentOffset,
                            limit = safePageSize,
                            searchTerm = "",
                            searchTags = emptyList(),
                            visibility = LinkVisibility.ALL
                        )
                        if (res.isSuccess) {
                            pageHad401 = false
                            lastPageError = null
                            errorMessage = null
                            val pageData = res.getOrNull()
                            if (pageData == null) {
                                ShaarliDiagLog.diag(
                                    "FULL_SYNC_PAGE_INVALID offset=$currentOffset collected=${collected.size}"
                                )
                                break
                            }
                            expectedTotal = pageData.totalCount
                            val decision = fullSyncPageDecision(
                                currentOffset = currentOffset,
                                pageSize = safePageSize,
                                itemCount = pageData.items.size,
                                totalCount = pageData.totalCount
                            )
                            if (pageData.items.isEmpty()) {
                                // Une page vide avant totalCount ne termine pas la synchro.
                                reachedEnd = true
                                completedAllPages = decision.completedAllPages
                                pageLoaded = true
                                if (!completedAllPages) {
                                    ShaarliDiagLog.diag(
                                        "FULL_SYNC_PAGE_EMPTY_BEFORE_TOTAL offset=$currentOffset total=$expectedTotal"
                                    )
                                }
                                break
                            }
                            isInstanceViable = true
                            val mapped = pageData.items.mapIndexed { idx, editable ->
                                editable.toDomainLink(
                                    originalId = editable.id.toInt().takeIf { it != 0 } ?: (currentOffset + idx + 1),
                                    createdLabel = editable.created.ifBlank { editable.updated },
                                    updatedLabel = editable.updated
                                )
                            }
                            collected.addAll(mapped)
                            currentOffset = decision.nextOffset
                            fullSyncProgressText = formatFullSyncProgress(
                                collectedCount = collected.size,
                                currentOffset = currentOffset,
                                expectedTotal = expectedTotal,
                                retrying = false
                            )
                            reachedEnd = decision.shouldStop
                            completedAllPages = decision.completedAllPages
                            pageLoaded = true
                            break
                        }

                        val errMsg = res.exceptionOrNull()?.message.orEmpty()
                        lastPageError = errMsg.ifBlank { context.getString(R.string.links_sync_error_generic) }
                        pageHad401 = errMsg.contains("401", ignoreCase = true) ||
                            errMsg.contains("Not authorized", ignoreCase = true)

                        if (attempt < retryDelays.size) {
                            delay(retryDelays[attempt])
                        }
                    }

                    if (reachedEnd) break
                    if (!pageLoaded) {
                        ShaarliDiagLog.diag(
                            "FULL_SYNC_PAGE_FAILED offset=$currentOffset was401=$pageHad401 collected=${collected.size}"
                        )
                        // Ne jamais avancer l'offset après une page en échec : la reprise
                        // doit repartir de la dernière page réellement persistée.
                        break
                    }

                    val nextStepDelay = maxOf(safeSpacingMs, if (hadRetryOnPage) 600L else 250L)
                    if (nextStepDelay > 0L) {
                        delay(nextStepDelay)
                    }
                }

                var finalCount = existingBeforeSync.size
                if (collected.isNotEmpty()) {
                    val merged = withContext(Dispatchers.Default) {
                        mergeListsFast(collected, existingBeforeSync)
                    }
                    val finalList = if (!completedAllPages && existingBeforeSync.size > merged.size) {
                        existingBeforeSync
                    } else {
                        merged
                    }
                    finalCount = finalList.size
                    allCachedLinksState = finalList
                    isInstanceViable = true
                    if (currentScreen == "links" && activeYouTubeTarget == null) {
                        applyLocalCacheFallback(
                            query = searchQuery,
                            visibility = selectedVisibility,
                            tags = selectedTags,
                            pageOffset = offset
                        )
                    }
                    withContext(Dispatchers.IO) {
                        cache.saveLinks(finalList)
                    }

                    val cachedCandidates = withContext(Dispatchers.Default) {
                        finalList
                            .filter {
                                it.url.isNotBlank() &&
                                    !EntryThumbnailResolver.isKnownWithoutThumbnail(it.url) &&
                                    EntryThumbnailResolver.resolveThumbnailUrl(it.url, it.description) == null
                            }
                            .take(150)
                    }
                    val syncTargets = if (cachedCandidates.isNotEmpty()) {
                        cachedCandidates
                    } else {
                        links.filter { it.url.isNotBlank() && !EntryThumbnailResolver.isKnownWithoutThumbnail(it.url) }
                    }
                    if (syncTargets.isNotEmpty() && offlineSyncManager.checkCurrentConnectivity()) {
                        isSyncingSyncThumbnails = true
                        fullSyncProgressText = formatThumbnailSyncProgress(
                            done = 0,
                            total = syncTargets.size
                        )
                        EntryThumbnailResolver.syncThumbnailsForLinks(
                            items = syncTargets.map { it.url to it.description },
                            concurrency = 3,
                            forceReload = false
                        ) { done, total ->
                            fullSyncProgressText = formatThumbnailSyncProgress(done = done, total = total)
                        }
                        globalThumbRefreshTick += 1
                    }
                }

                if (completedAllPages) {
                    markLinksSynced()
                    clearResumeOffset(context)
                } else {
                    saveResumeOffset(context, cleanBaseUrl, currentOffset)
                    ShaarliDiagLog.diag("FULL_SYNC_CHECKPOINT_SAVED resumeOffset=$currentOffset collected=${collected.size}")
                }

                if (notifyOnCompletion) {
                    if (completedAllPages) {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.links_full_cache_synced, finalCount)
                        )
                        syncNotifications.notifySyncCompleted(finalCount)
                    } else {
                        snackbarHostState.showSnackbar(context.getString(R.string.links_partial_sync_resume, currentOffset))
                        lastPageError?.let(syncNotifications::notifySyncError)
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                if (notifyOnCompletion) {
                    syncNotifications.notifySyncError(err.message ?: context.getString(R.string.links_sync_error_generic))
                }
            } finally {
                isSyncingSyncThumbnails = false
                isFullSyncing = false
                fullSyncProgressText = null
            }
        }
    }

    fun triggerTagsRefresh(
        delayMs: Long = 0L,
        reportErrorIfUnavailable: Boolean = false
    ) {
        if (cleanBaseUrl.isBlank() || cleanSecret.isBlank()) {
            tagsJob?.cancel()
            availableTags = if (useCacheEverything) cache.loadTags() else emptyList()
            isInstanceViable = null
            return
        }
        if (useCacheEverything) {
            val cachedTags = cache.loadTags()
            if (cachedTags.isNotEmpty()) {
                availableTags = cachedTags
            }
        }
        tagsJob?.cancel()
        tagsJob = scope.launch {
            if (delayMs > 0L) {
                delay(delayMs)
            }
            restApi.fetchTags(fetchAllLimit = true)
                .onSuccess { fetchedTags ->
                    availableTags = fetchedTags
                    withContext(Dispatchers.IO) {
                        cache.saveTags(fetchedTags)
                    }
                    isInstanceViable = true
                    if (errorMessage?.contains("401", ignoreCase = true) == true) {
                        errorMessage = null
                    }
                }
                .onFailure { err ->
                    val hasNet = offlineSyncManager.checkCurrentConnectivity()
                    if (!hasNet) {
                        isInstanceViable = false
                    }
                    val errMsg = err.message ?: "Erreur réseau"
                    if (errMsg.contains("401", ignoreCase = true) && !useCacheEverything) {
                        errorMessage = errMsg
                    }
                    val cachedTags = withContext(Dispatchers.IO) { cache.loadTags() }
                    if (cachedTags.isNotEmpty()) {
                        availableTags = cachedTags
                    } else if (reportErrorIfUnavailable && links.isEmpty() && hasNet) {
                        errorMessage = errMsg
                    }
                }
        }
    }

    fun triggerLinksLoad(
        query: String = searchQuery,
        visibility: LinkVisibility = selectedVisibility,
        tags: List<String> = selectedTags,
        pageOffset: Int = offset,
        preferCacheFirst: Boolean = true,
        requestedLimit: Int = limit
    ) {
        linksJob?.cancel()
        linksJob = scope.launch {
            val hasCache = if (preferCacheFirst || useCacheEverything) {
                applyLocalCacheFallback(
                    query = query,
                    visibility = visibility,
                    tags = tags,
                    pageOffset = pageOffset,
                    requestedLimit = requestedLimit
                )
            } else {
                false
            }

            isLoading = !hasCache && !useCacheEverything
            errorMessage = null

            if (cleanBaseUrl.isNotBlank() && cleanSecret.isNotBlank()) {
                val fetchAllForAdvanced = advancedSearchActive
                restApi.fetchLinks(
                    offset = if (fetchAllForAdvanced) 0 else pageOffset,
                    limit = if (fetchAllForAdvanced) 500 else requestedLimit,
                    searchTerm = query,
                    searchTags = tags,
                    visibility = visibility,
                    fetchAllLimit = fetchAllForAdvanced
                ).onSuccess { page ->
                    markLinksSynced()
                    val mapped = page.items.mapIndexed { idx, editable ->
                        editable.toDomainLink(
                            originalId = editable.id.toInt().takeIf { it != 0 } ?:
                                (if (fetchAllForAdvanced) idx + 1 else pageOffset + idx + 1),
                            createdLabel = editable.created.ifBlank { editable.updated },
                            updatedLabel = editable.updated
                        )
                    }
                    if (fetchAllForAdvanced) {
                        advancedSearchSource = mapped
                        applyLocalCacheFallback(
                            query = query,
                            visibility = visibility,
                            tags = tags,
                            pageOffset = pageOffset,
                            requestedLimit = requestedLimit
                        )
                        isShowingCachedFallback = useCacheEverything
                    } else {
                    if (pageOffset == 0 && query.isBlank() && tags.isEmpty() && visibility == LinkVisibility.ALL && mapped.isNotEmpty()) {
                        val merged = withContext(Dispatchers.Default) {
                            mergeListsFast(mapped, allCachedLinksState)
                        }
                        allCachedLinksState = merged
                        scope.launch(Dispatchers.IO) {
                            cache.saveLinks(merged)
                        }
                    }
                    if (!useCacheEverything) {
                        val cleanHiddenTag = if (config.hiddenTagEnabled) {
                            config.hiddenTagName.trim().removePrefix("#").lowercase()
                        } else {
                            ""
                        }
                        val filteredPage = if (cleanHiddenTag.isNotEmpty()) {
                            mapped.filterNot { item ->
                                item.tags.any { it.trim().removePrefix("#").equals(cleanHiddenTag, ignoreCase = true) }
                            }
                        } else {
                            mapped
                        }
                        links = filteredPage
                        totalCount = if (cleanHiddenTag.isNotEmpty() && page.totalCount != null) {
                            (page.totalCount - (mapped.size - filteredPage.size)).coerceAtLeast(filteredPage.size)
                        } else {
                            page.totalCount
                        }
                        isShowingCachedFallback = false
                    } else if (currentScreen == "links" && activeYouTubeTarget == null) {
                        applyLocalCacheFallback(
                            query = query,
                            visibility = visibility,
                            tags = tags,
                            pageOffset = pageOffset,
                            requestedLimit = requestedLimit
                        )
                    }
                    }
                    errorMessage = null
                    isInstanceViable = true
                }.onFailure { err ->
                    val hasNet = offlineSyncManager.checkCurrentConnectivity()
                    if (!hasNet) {
                        isInstanceViable = false
                    }
                    val errMsg = err.message ?: "Erreur réseau"
                    val restored = applyLocalCacheFallback(
                        query = query,
                        visibility = visibility,
                        tags = tags,
                        pageOffset = pageOffset,
                        requestedLimit = requestedLimit
                    )
                    if (!useCacheEverything && (errMsg.contains("401", ignoreCase = true) || (!restored && links.isEmpty() && hasNet))) {
                        errorMessage = errMsg
                    }
                }
            } else {
                legacyApiClient.fetchLinks(config, query = query)
                    .onSuccess { fetched ->
                        if (cleanBaseUrl.isNotBlank()) markLinksSynced()
                        allCachedLinksState = fetched
                        scope.launch(Dispatchers.IO) {
                            cache.saveLinks(fetched)
                        }
                        if (advancedSearchActive) {
                            advancedSearchSource = fetched
                        }
                        val pageItems = withContext(Dispatchers.Default) {
                            pageIndexedLinks(
                                indexedSource = buildIndexedLinks(fetched),
                                query = query,
                                visibility = visibility,
                                tags = tags,
                                pageOffset = pageOffset,
                                limit = requestedLimit,
                                hiddenTagEnabled = config.hiddenTagEnabled,
                                hiddenTag = config.hiddenTagName,
                                advancedDomain = searchDomain,
                                advancedDateFrom = searchDateFrom,
                                advancedDateTo = searchDateTo
                            )
                        }
                        totalCount = pageItems.first
                        links = pageItems.second
                        errorMessage = null
                        isShowingCachedFallback = useCacheEverything
                        if (cleanBaseUrl.isNotBlank()) {
                            isInstanceViable = true
                        }
                    }
                    .onFailure { err ->
                        val hasNet = offlineSyncManager.checkCurrentConnectivity()
                        if (cleanBaseUrl.isNotBlank() && !hasNet) {
                            isInstanceViable = false
                        }
                        val restored = applyLocalCacheFallback(
                            query = query,
                            visibility = visibility,
                            tags = tags,
                            pageOffset = pageOffset,
                            requestedLimit = requestedLimit
                        )
                        if (!useCacheEverything && !restored && links.isEmpty() && hasNet) {
                            errorMessage = err.message ?: "Erreur réseau"
                        }
                    }
            }

            isLoading = false
        }
    }

    fun onAdvancedFiltersChanged(domain: String, dateFrom: String, dateTo: String) {
        val wasActive = advancedSearchActive
        val isActive = domain.isNotBlank() || dateFrom.isNotBlank() || dateTo.isNotBlank()
        searchDomain = domain
        searchDateFrom = dateFrom
        searchDateTo = dateTo
        advancedSearchActive = isActive
        if (wasActive || isActive) {
            advancedSearchSource = null
            offset = 0
            triggerLinksLoad(pageOffset = 0, preferCacheFirst = true)
        }
    }

    suspend fun loadAllLinksForExport(): List<ShaarliLink> {
        fun cachedLinks(): List<ShaarliLink> = mergeListsFast(
            offlineSyncManager.cachedLinks.value,
            allCachedLinksState.ifEmpty { cache.loadLinks() }
        )

        if (cleanBaseUrl.isNotBlank() && cleanSecret.isNotBlank()) {
            val flushResult = offlineSyncManager.flushQueueAndRefresh(refreshRemote = false)
            val cached = cachedLinks()
            val remoteResult = restApi.fetchLinks(
                offset = 0,
                limit = 500,
                searchTerm = searchQuery,
                searchTags = selectedTags,
                visibility = selectedVisibility,
                fetchAllLimit = true
            )
            if (remoteResult.isSuccess) {
                val mapped = remoteResult.getOrThrow().items.mapIndexed { index, editable ->
                    editable.toDomainLink(
                        originalId = editable.id.toInt().takeIf { it != 0 } ?: (index + 1)
                    )
                }
                val pending = offlineSyncManager.pendingOperations.value
                val exportLinks = if (flushResult.isFailure || pending.isNotEmpty()) {
                    mergeListsFast(cached, mapped)
                } else {
                    mapped
                }
                return applyPendingOperationsToLinks(exportLinks, pending)
            }
            if (cached.isNotEmpty()) {
                return applyPendingOperationsToLinks(cached, offlineSyncManager.pendingOperations.value)
            }
            val error = remoteResult.exceptionOrNull()
            if (error != null) throw error
            return emptyList()
        }

        val legacyResult = legacyApiClient.fetchLinks(
            config = config,
            query = searchQuery,
            limit = 500,
            searchTags = selectedTags,
            visibility = selectedVisibility,
            fetchAllLimit = true
        )
        if (legacyResult.isSuccess) {
            val fetched = legacyResult.getOrThrow()
            val pending = offlineSyncManager.pendingOperations.value
            val exportLinks = if (pending.isNotEmpty()) {
                mergeListsFast(cachedLinks(), fetched)
            } else {
                fetched
            }
            return applyPendingOperationsToLinks(exportLinks, pending)
        }
        val cached = cachedLinks()
        if (cached.isNotEmpty()) {
                return applyPendingOperationsToLinks(cached, offlineSyncManager.pendingOperations.value)
            }
        return legacyResult.getOrThrow()
    }

    fun scheduleDebouncedSearch(newQuery: String) {
        searchDebounceJob?.cancel()
        searchDebounceJob = scope.launch {
            applyLocalCacheFallback(
                query = newQuery,
                visibility = selectedVisibility,
                tags = selectedTags,
                pageOffset = 0
            )
            if (newQuery.isBlank()) {
                delay(300L)
                triggerLinksLoad(
                    query = newQuery,
                    visibility = selectedVisibility,
                    tags = selectedTags,
                    pageOffset = 0,
                    preferCacheFirst = false
                )
            }
        }
    }

    LaunchedEffect(syncedOfflineLinks, pendingOperations, useCacheEverything, currentScreen, activeYouTubeTarget) {
        if (currentScreen == "links" && activeYouTubeTarget == null && (syncedOfflineLinks.isNotEmpty() || useCacheEverything) && !isLoading) {
            delay(120L)
            applyLocalCacheFallback(
                query = searchQuery,
                visibility = selectedVisibility,
                tags = selectedTags,
                pageOffset = offset
            )
        }
    }

    LaunchedEffect(config.hiddenTagEnabled, config.hiddenTagName) {
        if (config.hiddenTagEnabled) {
            val filteredTags = selectedTags.filterNot {
                isHiddenTagName(it, true, config.hiddenTagName)
            }
            if (filteredTags != selectedTags) {
                selectedTags = filteredTags
                offset = 0
            }
        }
        if (currentScreen == "links" && activeYouTubeTarget == null && !isLoading) {
            applyLocalCacheFallback(
                query = searchQuery,
                visibility = selectedVisibility,
                tags = selectedTags,
                pageOffset = offset
            )
        }
    }

    LaunchedEffect(cleanBaseUrl, cleanSecret, useCacheEverything) {
        if (cleanBaseUrl.isNotBlank() && cleanSecret.isNotBlank()) {
            isInstanceViable = offlineSyncManager.checkCurrentConnectivity()
            offset = 0
            triggerLinksLoad(
                query = searchQuery,
                visibility = selectedVisibility,
                tags = selectedTags,
                pageOffset = 0,
                preferCacheFirst = true
            )
            delay(1_500L)
            triggerTagsRefresh(delayMs = 0L, reportErrorIfUnavailable = !useCacheEverything)
            if (useCacheEverything && allCachedLinksState.size < 200) {
                triggerFullLinksCacheSync(
                    notifyOnCompletion = false,
                    incremental = false,
                    forceFullScan = true,
                    pageSize = 50,
                    pageSpacingMs = 500L
                )
            }
        } else {
            availableTags = if (useCacheEverything) cache.loadTags() else emptyList()
            isInstanceViable = null
        }
    }

    LaunchedEffect(incomingShare) {
        if (incomingShare != null) {
            currentScreen = "links"
            draftUrl = incomingShare.url
            draftTitle = incomingShare.title
            addLinkError = null
            lastWarnedDuplicateUrl = null
            if (availableTags.isEmpty()) {
                triggerTagsRefresh(delayMs = 200L)
            }
            showAddDialog = true
            onConsumeShare()
        }
    }

    activeYouTubeTarget?.let { (ytTitle, ytId) ->
        YouTubePlayerScreen(
            title = ytTitle,
            videoId = ytId,
            onBack = { activeYouTubeTarget = null },
            onOpenExternal = {
                val watchUrl = "https://www.youtube.com/watch?v=$ytId"
                activeYouTubeTarget = null
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            }
        )
        return
    }

    fun bulkTagLinks(targets: List<ShaarliLink>, rawTag: String) {
        val cleanTag = rawTag.trim().removePrefix("#").trim()
        if (cleanTag.isBlank() || targets.isEmpty()) return
        scope.launch {
            var updatedCount = 0
            targets.forEach { target ->
                val updated = target.copy(
                    tags = (target.tags + cleanTag).distinctBy { it.trim().lowercase() }
                )
                runCatching {
                    offlineSyncManager.updateLinkOfflineFirst(updated, original = target)
                }.onSuccess { saved ->
                    val savedWithIdentity = saved.copy(
                        localId = target.localId.ifBlank { saved.localId }
                    )
                    cache.upsertLink(savedWithIdentity, original = target)
                    links = links.map { current ->
                        if (linksHaveSameIdentity(current, target)) savedWithIdentity else current
                    }
                    allCachedLinksState = allCachedLinksState.map { current ->
                        if (linksHaveSameIdentity(current, target)) savedWithIdentity else current
                    }
                    updatedCount += 1
                }
            }
            snackbarHostState.showSnackbar(
                context.getString(R.string.links_bulk_tag_done, updatedCount)
            )
        }
    }

    fun bulkDeleteLinks(targets: List<ShaarliLink>) {
        if (targets.isEmpty()) return
        scope.launch {
            var deletedCount = 0
            targets.forEach { target ->
                runCatching {
                    offlineSyncManager.deleteLinkOfflineFirst(target)
                }.onSuccess {
                    cache.removeLink(target)
                    links = links.filterNot { current ->
                        linksHaveSameIdentity(current, target)
                    }
                    allCachedLinksState = allCachedLinksState.filterNot { current ->
                        linksHaveSameIdentity(current, target)
                    }
                    deletedCount += 1
                }
            }
            snackbarHostState.showSnackbar(
                context.getString(R.string.links_bulk_delete_done, deletedCount)
            )
        }
    }

    when (currentScreen) {
        "tags" -> {
            TagsScreen(
                api = restApi,
                onBack = {
                    if (availableTags.isEmpty()) {
                        triggerTagsRefresh(delayMs = 200L)
                    }
                    currentScreen = "links"
                },
                onFilterLinksByTag = { tagName ->
                    val cleanTag = tagName.trim().removePrefix("#")
                    val updatedTags = if (
                        cleanTag.isNotEmpty() &&
                        selectedTags.none { it.equals(cleanTag, ignoreCase = true) }
                    ) {
                        selectedTags + cleanTag
                    } else {
                        selectedTags
                    }
                    selectedTags = updatedTags
                    tagFilterInput = ""
                    offset = 0
                    currentScreen = "links"
                    triggerLinksLoad(
                        query = searchQuery,
                        visibility = selectedVisibility,
                        tags = updatedTags,
                        pageOffset = 0
                    )
                },
                onTagsMutated = {
                    triggerLinksLoad(pageOffset = offset, preferCacheFirst = false)
                    triggerTagsRefresh(delayMs = 1_500L)
                }
            )
        }
        "activity" -> {
            ActivityScreen(
                api = restApi,
                onBack = { currentScreen = "links" }
            )
        }
        "daily" -> {
            val allPeriodSourceLinks = remember(links, mergedCachedSource, isFullSyncing, currentScreen) {
                val merged = mergeListsFast(mergedCachedSource, links)
                Log.d(
                    "ShaarliPeriodDiag",
                    "period_source cache=${mergedCachedSource.size} page=${links.size} total=${merged.size} syncing=$isFullSyncing"
                )
                merged
            }
            PeriodEntriesScreen(
                links = allPeriodSourceLinks,
                initialPeriod = EntryPeriod.DAILY,
                autoDateTagPattern = config.autoDateTagPattern,
                isRefreshing = isFullSyncing,
                thumbRefreshKey = globalThumbRefreshTick,
                onRefresh = {
                    triggerFullLinksCacheSync(
                        notifyOnCompletion = false,
                        incremental = false,
                        forceFullScan = true,
                        pageSize = 50,
                        pageSpacingMs = 500L
                    )
                },
                onBack = { currentScreen = "links" },
                onShareLink = { link ->
                    val shareText = if (link.title.isNotBlank()) "${link.title} - ${link.url}" else link.url
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        if (link.title.isNotBlank()) {
                            putExtra(Intent.EXTRA_SUBJECT, link.title)
                        }
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    val chooser = Intent.createChooser(sendIntent, shareChooserTitle).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
            )
        }
        "debug" -> {
            DebugLogScreen(
                onBack = { currentScreen = "links" }
            )
        }
        else -> {
            LinksScreen(
                instanceLabel = cleanBaseUrl,
                isInstanceViable = isInstanceViable,
                isCheckingViability = isCheckingViability,
                isShowingCachedFallback = isShowingCachedFallback,
                cachedLinksCount = cachedLinksCount,
                lastSyncAtMs = lastLinksSyncAtMs,
                pendingSyncCount = pendingOperations.size,
                isSyncOperationRunning = isSyncOperationRunning,
                isOnline = isOnline,
                isFullSyncing = isFullSyncing,
                isRefreshingRecent = isRefreshingRecentLinks,
                isSyncingSyncThumbnails = isSyncingSyncThumbnails,
                fullSyncProgressText = fullSyncProgressText,
                externalThumbRefreshTick = globalThumbRefreshTick,
                links = links,
                favoriteLinks = favoriteLinks,
                favoriteInstanceUrl = cleanBaseUrl,
                onToggleFavorite = ::toggleLinkFavorite,
                availableTags = availableTags,
                pendingSyncIds = pendingSyncIds,
                pendingSyncUrls = pendingSyncUrls,
                hiddenTagEnabled = config.hiddenTagEnabled,
                hiddenTagName = config.hiddenTagName,
                searchQuery = searchQuery,
                selectedVisibility = selectedVisibility,
                selectedTags = selectedTags,
                tagFilterInput = tagFilterInput,
                offset = offset,
                limit = limit,
                onPageSizeChange = { newLimit ->
                    if (newLimit != limit) {
                        pageSize = newLimit
                        offset = 0
                        triggerLinksLoad(pageOffset = 0, requestedLimit = newLimit)
                    }
                },
                totalCount = totalCount,
                isLoading = isLoading,
                errorMessage = errorMessage,
                snackbarHostState = snackbarHostState,
                bearerToken = cleanSecret.takeIf { it.isNotBlank() },
                onSearchQueryChange = { newQuery ->
                    searchQuery = newQuery
                    offset = 0
                    scheduleDebouncedSearch(newQuery)
                },
                onSearchSubmit = {
                    searchDebounceJob?.cancel()
                    offset = 0
                    triggerLinksLoad(pageOffset = 0, preferCacheFirst = false)
                },
                onAdvancedFiltersChange = ::onAdvancedFiltersChanged,
                onLoadExportLinks = ::loadAllLinksForExport,
                onVisibilityChange = { newVisibility ->
                    selectedVisibility = newVisibility
                    offset = 0
                    triggerLinksLoad(visibility = newVisibility, pageOffset = 0)
                },
                onTagFilterInputChange = { tagFilterInput = it },
                onAddTagFilter = { rawTag ->
                    val cleanTag = rawTag.trim().removePrefix("#")
                    if (cleanTag.isNotEmpty() && selectedTags.none { it.equals(cleanTag, ignoreCase = true) }) {
                        val updatedTags = selectedTags + cleanTag
                        selectedTags = updatedTags
                        tagFilterInput = ""
                        offset = 0
                        triggerLinksLoad(tags = updatedTags, pageOffset = 0)
                    }
                },
                onRemoveTagFilter = { tagToRemove ->
                    val updatedTags = selectedTags.filterNot { it.equals(tagToRemove, ignoreCase = true) }
                    selectedTags = updatedTags
                    offset = 0
                    triggerLinksLoad(tags = updatedTags, pageOffset = 0)
                },
                onClearAllFilters = {
                    searchDebounceJob?.cancel()
                    searchQuery = ""
                    selectedVisibility = LinkVisibility.ALL
                    selectedTags = emptyList()
                    tagFilterInput = ""
                    offset = 0
                    triggerLinksLoad(
                        query = "",
                        visibility = LinkVisibility.ALL,
                        tags = emptyList(),
                        pageOffset = 0
                    )
                },
                onPreviousPage = {
                    val prevOffset = (offset - limit).coerceAtLeast(0)
                    offset = prevOffset
                    triggerLinksLoad(pageOffset = prevOffset)
                },
                onNextPage = {
                    val nextOffset = offset + limit
                    offset = nextOffset
                    triggerLinksLoad(pageOffset = nextOffset)
                },
                onCancelFullSync = ::cancelFullSync,
                onRefresh = {
                    scope.launch {
                        val hasNet = offlineSyncManager.checkCurrentConnectivity()
                        if (hasNet) {
                            isInstanceViable = true
                            if (!flushQueueOrReportError()) return@launch
                        } else {
                            isInstanceViable = false
                        }
                        if (useCacheEverything) {
                            triggerFullLinksCacheSync(
                                notifyOnCompletion = true,
                                incremental = false,
                                forceFullScan = true,
                                pageSize = 50,
                                pageSpacingMs = 500L
                            )
                        } else {
                            triggerLinksLoad(pageOffset = offset, preferCacheFirst = false)
                        }
                        linksJob?.join()
                        delay(1_200L)
                        triggerTagsRefresh(delayMs = 0L)
                    }
                },
                onRefreshRecentLinks = {
                    if (!isRefreshingRecentLinks && !isFullSyncing) {
                        isRefreshingRecentLinks = true
                        scope.launch {
                            try {
                                triggerRecentLinksRefresh(recentLimit = 30, notifyOnCompletion = true)
                                delay(300L)
                                triggerTagsRefresh(delayMs = 0L)
                            } finally {
                                isRefreshingRecentLinks = false
                            }
                        }
                    }
                },
                onRefreshLast20Links = {
                    if (!isRefreshingRecentLinks && !isFullSyncing) {
                        isRefreshingRecentLinks = true
                        scope.launch {
                            try {
                                triggerRecentLinksRefresh(recentLimit = 20, notifyOnCompletion = true)
                                delay(300L)
                                triggerTagsRefresh(delayMs = 0L)
                            } finally {
                                isRefreshingRecentLinks = false
                            }
                        }
                    }
                },
                onForceFullSync = {
                    scope.launch {
                        val hasNet = offlineSyncManager.checkCurrentConnectivity()
                        if (hasNet) {
                            isInstanceViable = true
                            if (!flushQueueOrReportError()) return@launch
                        } else {
                            isInstanceViable = false
                        }
                        triggerFullLinksCacheSync(
                            notifyOnCompletion = true,
                            incremental = false,
                            forceFullScan = true,
                            pageSize = 50,
                            pageSpacingMs = 500L
                        )
                        fullSyncJob?.join()
                        delay(1_200L)
                        triggerTagsRefresh(delayMs = 0L)
                    }
                },
                onSyncAllThumbnails = ::triggerAllCachedThumbnailsSync,
                onCheckViability = {
                    scope.launch {
                        if (cleanBaseUrl.isNotBlank() && cleanSecret.isNotBlank()) {
                            isCheckingViability = true
                            val hasNet = offlineSyncManager.checkCurrentConnectivity()
                            val pluginResult = checkAutotagDatePluginEnabled(cleanBaseUrl, cleanSecret)
                            if (pluginResult != null) {
                                autotagDateEnabled = pluginResult
                                isInstanceViable = true
                            } else {
                                isInstanceViable = hasNet
                            }
                            if (hasNet) {
                                if (!flushQueueOrReportError()) {
                                    isCheckingViability = false
                                    return@launch
                                }
                                triggerLinksLoad(pageOffset = offset, preferCacheFirst = false)
                                linksJob?.join()
                                delay(1_200L)
                                triggerTagsRefresh(delayMs = 0L)
                                tagsJob?.join()
                            }
                            isCheckingViability = false
                        }
                    }
                },
                onOpenTagsScreen = { currentScreen = "tags" },
                onOpenActivityScreen = { currentScreen = "activity" },
                onOpenDailyScreen = { currentScreen = "daily" },
                onOpenDebug = { currentScreen = "debug" },
                onOpenYouTube = { ytTitle, ytId ->
                    activeYouTubeTarget = ytTitle to ytId
                },
                onOpenBackupDialog = {
                    backupViewModel.clearMessage()
                    showBackupDialog = true
                },
                onOpenAddDialog = {
                    draftUrl = ""
                    draftTitle = ""
                    addLinkError = null
                    lastWarnedDuplicateUrl = null
                    if (availableTags.isEmpty()) {
                        triggerTagsRefresh(delayMs = 0L)
                    }
                    showAddDialog = true
                },
                onOpenSettingsDialog = { showSettings = true },
                onOpenAboutDialog = { showAboutDialog = true },
                onOpenAiConfigDialog = { showAiConfigDialog = true },
                onEditLink = { link ->
                    if (availableTags.isEmpty()) {
                        triggerTagsRefresh(delayMs = 0L)
                    }
                    editingLink = link.toEditableLink(instanceUrl = cleanBaseUrl)
                },
                onApplySummaryOfflineFirst = { summaryUpdatedLink ->
                    val isNoteEntry = isNoteTitle(summaryUpdatedLink.title) ||
                        isShaarliNoteUrl(summaryUpdatedLink.url, cleanBaseUrl)
                    ShaarliDiagLog.diag(
                        "AI_SUMMARY_CACHE_FIRST id=${summaryUpdatedLink.id} url=${summaryUpdatedLink.url}"
                    )
                    allCachedLinksState = listOf(summaryUpdatedLink) + allCachedLinksState.filterNot {
                        it.id == summaryUpdatedLink.id ||
                            (!isNoteEntry && summaryUpdatedLink.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizeComparableUrl(summaryUpdatedLink.url))
                    }
                    links = links.map { existing ->
                        if (
                            (existing.id != 0 && existing.id == summaryUpdatedLink.id) ||
                            (!isNoteEntry && summaryUpdatedLink.url.isNotBlank() && normalizeComparableUrl(existing.url) == normalizeComparableUrl(summaryUpdatedLink.url))
                        ) {
                            summaryUpdatedLink
                        } else {
                            existing
                        }
                    }
                    isShowingCachedFallback = true
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            cache.upsertLink(summaryUpdatedLink)
                        }
                        val syncedDomain = offlineSyncManager.updateLinkOfflineFirst(summaryUpdatedLink)
                        withContext(Dispatchers.IO) {
                            cache.upsertLink(syncedDomain)
                        }
                        val syncedIsNote = isNoteTitle(syncedDomain.title) ||
                            isShaarliNoteUrl(syncedDomain.url, cleanBaseUrl)
                        allCachedLinksState = listOf(syncedDomain) + allCachedLinksState.filterNot {
                            it.id == syncedDomain.id ||
                                (!syncedIsNote && syncedDomain.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizeComparableUrl(syncedDomain.url))
                        }
                        links = links.map { existing ->
                            if (
                                (existing.id != 0 && existing.id == syncedDomain.id) ||
                                (!syncedIsNote && syncedDomain.url.isNotBlank() && normalizeComparableUrl(existing.url) == normalizeComparableUrl(syncedDomain.url))
                            ) {
                                syncedDomain
                            } else {
                                existing
                            }
                        }
                        val inQueue = offlineSyncManager.pendingLinkIds.value.contains(syncedDomain.id) ||
                            (!syncedIsNote && offlineSyncManager.pendingLinkUrls.value.contains(syncedDomain.url.trim()))
                        ShaarliDiagLog.diag(
                            "AI_SUMMARY_CACHE_DONE id=${syncedDomain.id} queued=$inQueue"
                        )
                        snackbarHostState.showSnackbar(
                            if (inQueue) linkUpdatedOfflineMsg else linkUpdatedOnlineMsg
                        )
                    }
                },
                onShareLink = { link ->
                    val shareText = if (link.title.isNotBlank()) "${link.title} - ${link.url}" else link.url
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        if (link.title.isNotBlank()) {
                            putExtra(Intent.EXTRA_SUBJECT, link.title)
                        }
                        putExtra(Intent.EXTRA_TEXT, shareText)
                    }
                    val chooser = Intent.createChooser(sendIntent, shareChooserTitle).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                },
                onDeleteLink = { link ->
                    deletingLink = link
                },
                onBulkTag = ::bulkTagLinks,
                onBulkDelete = ::bulkDeleteLinks
            )
        }
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = {
                backupViewModel.clearMessage()
                showBackupDialog = false
            },
            title = { Text(stringResource(R.string.app_backup_title)) },
            text = {
                ShaarliBackupSection(
                    config = config.copy(baseUrl = cleanBaseUrl, apiSecret = cleanSecret),
                    viewModel = backupViewModel,
                    isRefreshingRecent = isRefreshingRecentLinks,
                    onRefreshRecentLinks = {
                        if (!isRefreshingRecentLinks && !isFullSyncing) {
                            isRefreshingRecentLinks = true
                            scope.launch {
                                try {
                                    triggerRecentLinksRefresh(recentLimit = 30, notifyOnCompletion = true)
                                    delay(300L)
                                    triggerTagsRefresh(delayMs = 0L)
                                } finally {
                                    isRefreshingRecentLinks = false
                                }
                            }
                        }
                    },
                    onRefreshAfterImport = {
                        scope.launch {
                            triggerLinksLoad(pageOffset = offset, preferCacheFirst = false)
                            linksJob?.join()
                            delay(1_200L)
                            triggerTagsRefresh(delayMs = 0L)
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        backupViewModel.clearMessage()
                        showBackupDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showAiConfigDialog) {
        AiSummaryConfigDialog(
            onDismiss = { showAiConfigDialog = false },
            onSaved = {
                scope.launch {
                    snackbarHostState.showSnackbar(aiConfigSavedMsg)
                }
            },
            onImported = {
                val previousLanguage = config.appLanguage
                val reloaded = configRepository.loadConfig()
                config = reloaded
                if (!previousLanguage.equals(reloaded.appLanguage, ignoreCase = true)) {
                    applyAppLanguage(context, reloaded.appLanguage)
                    (context as? Activity)?.recreate()
                }
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            currentConfig = config,
            onDismiss = { showSettings = false },
            onSave = { updated ->
                val previousLanguage = config.appLanguage
                val normalized = updated.copy(
                    baseUrl = updated.baseUrl.trim().trimEnd('/'),
                    apiSecret = updated.apiSecret.trim(),
                    defaultPrivateLinks = updated.defaultPrivateLinks,
                    cacheAllMode = updated.cacheAllMode,
                    autoDateTagEnabled = updated.autoDateTagEnabled,
                    autoDateTagPattern = updated.autoDateTagPattern.trim()
                        .removePrefix("#")
                        .ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN },
                    hiddenTagEnabled = updated.hiddenTagEnabled,
                    hiddenTagName = updated.hiddenTagName.trim().removePrefix("#"),
                    appLanguage = updated.appLanguage.trim().ifEmpty { ShaarliConfig.DEFAULT_APP_LANGUAGE }
                )
                if (normalized.hiddenTagEnabled) {
                    val filteredTags = selectedTags.filterNot {
                        isHiddenTagName(it, true, normalized.hiddenTagName)
                    }
                    if (filteredTags != selectedTags) {
                        selectedTags = filteredTags
                        offset = 0
                    }
                }
                configRepository.saveConfig(normalized)
                config = normalized
                showSettings = false

                if (!previousLanguage.equals(normalized.appLanguage, ignoreCase = true)) {
                    applyAppLanguage(context, normalized.appLanguage)
                    (context as? Activity)?.recreate()
                }

                if (normalized.baseUrl.isNotBlank() && normalized.apiSecret.isNotBlank()) {
                    offset = 0
                    scope.launch {
                        triggerLinksLoad(
                            pageOffset = 0,
                            preferCacheFirst = normalized.cacheAllMode,
                            tags = selectedTags
                        )
                        linksJob?.join()
                        delay(1_500L)
                        triggerTagsRefresh(delayMs = 0L, reportErrorIfUnavailable = !normalized.cacheAllMode)
                        if (normalized.cacheAllMode) {
                            triggerFullLinksCacheSync(
                                notifyOnCompletion = true,
                                incremental = false,
                                forceFullScan = true,
                                pageSize = 50,
                                pageSpacingMs = 500L
                            )
                        }
                    }
                }
            }
        )
    }

    if (showAddDialog) {
        val existingDuplicateUrls = remember(links, allCachedLinksState, syncedOfflineLinks, cleanBaseUrl) {
            (links + allCachedLinksState + syncedOfflineLinks)
                .mapNotNull { item ->
                    val trimmed = item.url.trim()
                    if (trimmed.isEmpty() || isShaarliNoteUrl(trimmed, cleanBaseUrl)) null else trimmed
                }
                .toSet()
        }
        AddLinkDialog(
            instanceUrl = cleanBaseUrl,
            initialUrl = draftUrl,
            initialTitle = draftTitle,
            defaultPrivate = config.defaultPrivateLinks,
            autoDateTagEnabled = config.autoDateTagEnabled,
            autoDateTagPattern = config.autoDateTagPattern,
            availableTags = availableTags,
            existingUrls = existingDuplicateUrls,
            pluginAlreadyHandlesDate = pluginAlreadyHandlesDate,
            isSubmitting = isCreatingLink,
            errorMessage = addLinkError,
            onDismiss = {
                if (!isCreatingLink) {
                    addLinkError = null
                    lastWarnedDuplicateUrl = null
                    showAddDialog = false
                }
            },
            onSubmit = { newEditableLink ->
                val rawCandidate = newEditableLink.url.trim()
                val isNoteSubmission = rawCandidate.isEmpty() ||
                    isNoteTitle(newEditableLink.title) ||
                    isShaarliNoteUrl(rawCandidate, cleanBaseUrl)
                val normalizedCandidate = if (isNoteSubmission) "" else normalizeComparableUrl(rawCandidate)
                val knownUrls = existingDuplicateUrls
                    .mapNotNull { raw -> normalizeComparableUrl(raw).takeIf { it.isNotEmpty() } }
                    .toSet()

                if (normalizedCandidate.isNotEmpty() && normalizedCandidate in knownUrls && lastWarnedDuplicateUrl != normalizedCandidate) {
                    lastWarnedDuplicateUrl = normalizedCandidate
                    addLinkError = duplicateUrlWarningMsg
                    return@AddLinkDialog
                }

                scope.launch {
                    isCreatingLink = true
                    addLinkError = null
                    lastWarnedDuplicateUrl = null
                    try {
                        val linkWithInstance = newEditableLink.copy(
                            instanceUrl = InstanceNoteBuilder.normalizeInstanceUrl(cleanBaseUrl)
                        )
                        val draftDomain = linkWithInstance.toDomainLink(
                            originalId = -((System.currentTimeMillis() % 1_000_000_000L).toInt().coerceAtLeast(1))
                        )
                        val existedBefore = links.any {
                            (it.id != 0 && it.id == draftDomain.id) ||
                                (!isNoteSubmission && it.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizedCandidate)
                        }
                        val savedDomain = offlineSyncManager.createLinkOfflineFirst(draftDomain)
                        withContext(Dispatchers.IO) {
                            cache.upsertLink(savedDomain)
                        }
                        val savedIsNote = isNoteTitle(savedDomain.title) ||
                            isShaarliNoteUrl(savedDomain.url, cleanBaseUrl)
                        allCachedLinksState = listOf(savedDomain) + allCachedLinksState.filterNot {
                            it.id == savedDomain.id ||
                                it.id == draftDomain.id ||
                                (!savedIsNote && savedDomain.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizeComparableUrl(savedDomain.url))
                        }
                        offset = 0
                        links = listOf(savedDomain) + links.filterNot {
                            it.id == savedDomain.id ||
                                it.id == draftDomain.id ||
                                (!savedIsNote && savedDomain.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizeComparableUrl(savedDomain.url))
                        }
                        if (!existedBefore) {
                            totalCount = (totalCount ?: links.size) + 1
                        }
                        errorMessage = null
                        showAddDialog = false
                        if (offlineSyncManager.checkCurrentConnectivity()) {
                            isInstanceViable = true
                            if (!flushQueueOrReportError()) return@launch
                            triggerLinksLoad(pageOffset = 0, preferCacheFirst = true)
                            triggerTagsRefresh(delayMs = 2_000L)
                            snackbarHostState.showSnackbar(linkAddedOnlineMsg)
                        } else {
                            isInstanceViable = false
                            snackbarHostState.showSnackbar(linkSavedOfflineMsg)
                        }
                    } catch (t: Throwable) {
                        ShaarliDiagLog.diag("ADD_LINK_ERR ${t.javaClass.simpleName}:${t.message.orEmpty().take(160)}")
                        addLinkError = t.message ?: "Erreur lors de l'ajout"
                    } finally {
                        isCreatingLink = false
                    }
                }
            }
        )
    }

    editingLink?.let { targetLink ->
        val handleEditSaved: (EditableLink, Boolean) -> Unit = { savedLink, offlineFallback ->
            val existingMatch = links.firstOrNull { it.id.toLong() == savedLink.id }
            val updatedDomain = existingMatch?.let { savedLink.toShaarliLink(it) }
                ?: savedLink.toDomainLink()
            scope.launch {
                try {
                    val syncedDomain = if (offlineFallback) {
                        if (offlineSyncManager.checkCurrentConnectivity()) {
                            // L'erreur initiale peut être une réponse HTTP : ne jamais
                            // rejouer une écriture en ligne depuis ce callback.
                            snackbarHostState.showSnackbar(context.getString(R.string.links_edit_online_failed))
                            return@launch
                        }
                        offlineSyncManager.updateLinkOfflineFirst(updatedDomain)
                    } else {
                        // Le dialogue a déjà réussi la requête : ne pas la refaire.
                        updatedDomain
                    }
                    val syncedIsNote = isNoteTitle(syncedDomain.title) ||
                        isShaarliNoteUrl(syncedDomain.url, cleanBaseUrl)
                    allCachedLinksState = listOf(syncedDomain) + allCachedLinksState.filterNot {
                        it.id == syncedDomain.id ||
                            (!syncedIsNote && syncedDomain.url.isNotBlank() && normalizeComparableUrl(it.url) == normalizeComparableUrl(syncedDomain.url))
                    }
                    links = links.map { existing ->
                        if (existing.id == syncedDomain.id || existing.id.toLong() == savedLink.id) {
                            syncedDomain
                        } else {
                            existing
                        }
                    }
                    withContext(Dispatchers.IO) {
                        cache.upsertLink(syncedDomain)
                    }
                    errorMessage = null
                    editingLink = null
                    if (!offlineFallback) {
                        isInstanceViable = true
                        offlineSyncManager.applyDirectlySyncedLink(
                            original = existingMatch ?: updatedDomain,
                            synced = syncedDomain
                        )
                        markLinksSynced()
                        if (!flushQueueOrReportError()) return@launch
                        // Ne pas recharger immédiatement la page : une réponse GET encore
                        // ancienne peut réintroduire la version d’avant l’édition.
                        val refreshedCache = withContext(Dispatchers.Default) {
                            val merged = mergeListsFast(
                                offlineSyncManager.cachedLinks.value,
                                allCachedLinksState
                            )
                            merged to buildIndexedLinks(merged, indexedCachedSource)
                        }
                        mergedCachedSource = refreshedCache.first
                        indexedCachedSource = refreshedCache.second
                        applyLocalCacheFallback(
                            query = searchQuery,
                            visibility = selectedVisibility,
                            tags = selectedTags,
                            pageOffset = offset
                        )
                        isLoading = false
                        triggerTagsRefresh(delayMs = 1_200L)
                        snackbarHostState.showSnackbar(linkUpdatedOnlineMsg)
                    } else {
                        isInstanceViable = false
                        snackbarHostState.showSnackbar(linkUpdatedOfflineMsg)
                    }
                } catch (t: Throwable) {
                    ShaarliDiagLog.diag("EDIT_LINK_ERR ${t.javaClass.simpleName}:${t.message.orEmpty().take(160)}")
                    snackbarHostState.showSnackbar(t.message ?: "Erreur lors de la mise à jour")
                }
            }
        }
        EditLinkDialog(
            link = targetLink,
            updater = linkUpdater,
            instanceUrl = cleanBaseUrl,
            autoDateTagEnabled = config.autoDateTagEnabled,
            autoDateTagPattern = config.autoDateTagPattern,
            availableTags = availableTags,
            pluginAlreadyHandlesDate = pluginAlreadyHandlesDate,
            onDismiss = { editingLink = null },
            onSaved = { savedLink -> handleEditSaved(savedLink, false) },
            onOfflineSaved = { savedLink -> handleEditSaved(savedLink, true) }
        )
    }

    deletingLink?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deletingLink = null },
            title = { Text(stringResource(R.string.app_delete_entry_title)) },
            text = {
                Text(
                    context.getString(
                        R.string.app_delete_entry_confirm,
                        target.title.ifBlank { target.url }
                    )
                )
            },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            try {
                                offlineSyncManager.deleteLinkOfflineFirst(target)
                                allCachedLinksState = allCachedLinksState.filterNot {
                                    linksHaveSameIdentity(it, target)
                                }
                                links = links.filterNot { linksHaveSameIdentity(it, target) }
                                withContext(Dispatchers.IO) {
                                    cache.removeLink(target)
                                }
                                errorMessage = null
                                deletingLink = null
                                if (offlineSyncManager.checkCurrentConnectivity()) {
                                    isInstanceViable = true
                                    if (!flushQueueOrReportError()) return@launch
                                    snackbarHostState.showSnackbar(linkDeletedOnlineMsg)
                                } else {
                                    isInstanceViable = false
                                    snackbarHostState.showSnackbar(linkDeletedOfflineMsg)
                                }
                            } catch (t: Throwable) {
                                ShaarliDiagLog.diag("DELETE_LINK_ERR ${t.javaClass.simpleName}:${t.message.orEmpty().take(160)}")
                                snackbarHostState.showSnackbar(t.message ?: "Erreur lors de la suppression")
                            } finally {
                                isDeleting = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (isDeleting) {
                            stringResource(R.string.action_deleting)
                        } else {
                            stringResource(R.string.action_delete)
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = { deletingLink = null }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            baseUrl = cleanBaseUrl,
            apiSecret = cleanSecret,
            onDismiss = { showAboutDialog = false }
        )
    }
}