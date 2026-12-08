package com.straangli.shaarli.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.ShaarliDiagLog
import com.straangli.shaarli.ShaarliOverflowMenu
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private fun prependSummaryToDescription(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    val cleanExisting = existingDescription.trim()
    if (cleanSummary.isEmpty()) return existingDescription
    if (cleanExisting.isEmpty()) return cleanSummary
    if (cleanExisting.startsWith(cleanSummary)) return existingDescription
    return "$cleanSummary\n\n$existingDescription"
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class
)
@Composable
fun LinksScreen(
    instanceLabel: String,
    links: List<ShaarliLink>,
    availableTags: List<ShaarliTagItem> = emptyList(),
    searchQuery: String,
    selectedVisibility: LinkVisibility = LinkVisibility.ALL,
    selectedTags: List<String> = emptyList(),
    tagFilterInput: String = "",
    offset: Int = 0,
    limit: Int = 20,
    totalCount: Int? = null,
    isLoading: Boolean,
    errorMessage: String?,
    snackbarHostState: SnackbarHostState,
    bearerToken: String? = null,
    pendingOperationsCount: Int = 0,
    pendingLinkIds: Set<Int> = emptySet(),
    isSyncingQueue: Boolean = false,
    onFlushQueue: suspend () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onVisibilityChange: (LinkVisibility) -> Unit = {},
    onTagFilterInputChange: (String) -> Unit = {},
    onAddTagFilter: (String) -> Unit = {},
    onRemoveTagFilter: (String) -> Unit = {},
    onClearAllFilters: () -> Unit = {},
    onPreviousPage: () -> Unit = {},
    onNextPage: () -> Unit = {},
    onRefresh: () -> Unit,
    onOpenTagsScreen: () -> Unit = {},
    onOpenActivityScreen: () -> Unit = {},
    onOpenBackupDialog: () -> Unit = {},
    onOpenAddDialog: () -> Unit,
    onOpenSettingsDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenAiConfigDialog: () -> Unit = {},
    onEditLink: (ShaarliLink) -> Unit = {},
    onShareLink: (ShaarliLink) -> Unit = {},
    onDeleteLink: (ShaarliLink) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    var previewLink by remember { mutableStateOf<ShaarliLink?>(null) }

    var isSyncingThumbnails by remember { mutableStateOf(false) }
    var syncProgressText by remember { mutableStateOf<String?>(null) }
    var globalThumbRefreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(bearerToken) {
        EntryThumbnailResolver.configureBearerTokenProvider { bearerToken }
    }

    val tagSuggestions = remember(tagFilterInput, availableTags, selectedTags) {
        val query = tagFilterInput.trim().removePrefix("#").lowercase()
        if (query.isEmpty()) {
            emptyList()
        } else {
            val selectedSet = selectedTags.map { it.trim().removePrefix("#").lowercase() }.toSet()
            val candidates = availableTags
                .map { it.copy(name = it.name.trim().removePrefix("#")) }
                .filter { it.name.isNotEmpty() && it.name.lowercase() !in selectedSet }

            val startsWith = candidates
                .filter { it.name.lowercase().startsWith(query) }
                .sortedWith(compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() })

            val contains = candidates
                .filter { !it.name.lowercase().startsWith(query) && it.name.lowercase().contains(query) }
                .sortedWith(compareByDescending<ShaarliTagItem> { it.count }.thenBy { it.name.lowercase() })

            (startsWith + contains).take(8)
        }
    }

    val hasPrevious = offset > 0
    val hasNext = if (totalCount != null) {
        offset + links.size < totalCount
    } else {
        links.size >= limit
    }
    val currentPage = (offset / limit.coerceAtLeast(1)) + 1
    val totalPages = totalCount?.let { ((it - 1) / limit.coerceAtLeast(1)) + 1 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Shaarli", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (isSyncingThumbnails && syncProgressText != null) {
                                "$instanceLabel • Vignettes $syncProgressText"
                            } else {
                                instanceLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenTagsScreen) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Label,
                            contentDescription = "Gérer les tags"
                        )
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (pendingOperationsCount > 0) {
                                    onFlushQueue()
                                }
                                onRefresh()
                            }
                        }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualiser")
                    }
                    ShaarliOverflowMenu(
                        onOpenSettings = onOpenSettingsDialog,
                        onOpenActivity = onOpenActivityScreen,
                        onOpenAbout = onOpenAboutDialog,
                        onOpenImportExport = onOpenBackupDialog,
                        onOpenAiConfig = onOpenAiConfigDialog,
                        onSyncThumbnails = {
                            if (!isSyncingThumbnails && links.isNotEmpty()) {
                                scope.launch {
                                    isSyncingThumbnails = true
                                    syncProgressText = "0/${links.size}"
                                    try {
                                        EntryThumbnailResolver.syncThumbnailsForLinks(
                                            items = links.map { it.url to it.description },
                                            concurrency = 3
                                        ) { done, total ->
                                            syncProgressText = "$done/$total"
                                        }
                                        globalThumbRefreshTick += 1
                                        snackbarHostState.showSnackbar("Vignettes synchronisées.")
                                    } finally {
                                        isSyncingThumbnails = false
                                        syncProgressText = null
                                    }
                                }
                            }
                        }
                    )
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onOpenAddDialog) {
                Icon(Icons.Default.Add, contentDescription = "Ajouter un lien")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            if (pendingOperationsCount > 0) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (isSyncingQueue) {
                                "Synchronisation ($pendingOperationsCount en attente)..."
                            } else {
                                "$pendingOperationsCount modification(s) en attente"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            enabled = !isSyncingQueue,
                            onClick = {
                                scope.launch {
                                    onFlushQueue()
                                    onRefresh()
                                }
                            }
                        ) {
                            if (isSyncingQueue) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Synchroniser")
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Rechercher un lien...") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onSearchQueryChange("")
                            onSearchSubmit()
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Effacer")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.ALL,
                    onClick = { onVisibilityChange(LinkVisibility.ALL) },
                    label = { Text("Tous") }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PUBLIC,
                    onClick = { onVisibilityChange(LinkVisibility.PUBLIC) },
                    label = { Text("Publics") }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PRIVATE,
                    onClick = { onVisibilityChange(LinkVisibility.PRIVATE) },
                    label = { Text("Privés") }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                OutlinedTextField(
                    value = tagFilterInput,
                    onValueChange = onTagFilterInputChange,
                    placeholder = { Text("Filtrer par tag...") },
                    singleLine = true,
                    trailingIcon = {
                        if (tagFilterInput.isNotBlank()) {
                            IconButton(onClick = { onTagFilterInputChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Effacer tag")
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    enabled = tagFilterInput.isNotBlank(),
                    onClick = {
                        val cleanTag = tagFilterInput.trim().removePrefix("#")
                        if (cleanTag.isNotEmpty()) {
                            ShaarliDiagLog.diag("TAG_FILTER_ADD source=input tag=$cleanTag")
                            onAddTagFilter(tagFilterInput)
                        }
                    }
                ) {
                    Text("Ajouter")
                }
            }

            if (tagSuggestions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    tagSuggestions.forEach { tag ->
                        SuggestionChip(
                            onClick = {
                                ShaarliDiagLog.diag("TAG_FILTER_SELECT source=suggestion tag=${tag.name}")
                                onAddTagFilter(tag.name)
                                onTagFilterInputChange("")
                            },
                            label = {
                                Text(
                                    if (tag.count > 0) "#${tag.name} (${tag.count})"
                                    else "#${tag.name}"
                                )
                            }
                        )
                    }
                }
            }

            if (selectedTags.isNotEmpty() || selectedVisibility != LinkVisibility.ALL || searchQuery.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    selectedTags.forEach { tag ->
                        InputChip(
                            selected = true,
                            onClick = {
                                ShaarliDiagLog.diag("TAG_FILTER_REMOVE tag=$tag")
                                onRemoveTagFilter(tag)
                            },
                            label = { Text("#$tag") },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Retirer le tag $tag",
                                    modifier = Modifier.size(InputChipDefaults.IconSize)
                                )
                            }
                        )
                    }
                    AssistChip(
                        onClick = {
                            ShaarliDiagLog.diag("FILTERS_CLEAR")
                            onClearAllFilters()
                        },
                        label = { Text("Réinitialiser filtres") }
                    )
                }
            }

            if (!errorMessage.isNullOrBlank() && !isLoading) {
                val cleanError = errorMessage.replace(Regex("""\s+"""), " ").take(200)
                Text(
                    text = cleanError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }

            if (isLoading && links.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    CircularProgressIndicator()
                }
            } else if (links.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text("Aucun lien trouvé.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(links, key = { "${it.id}-${it.url}" }) { item ->
                        val isUnsynced = item.id <= 0 || item.id in pendingLinkIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        ShaarliDiagLog.diag("PREVIEW_OPEN id=${item.id} tags=${item.tags.size} url=${item.url}")
                                        previewLink = item
                                    },
                                    onLongClick = {
                                        clipboardManager.setText(AnnotatedString(item.url))
                                        scope.launch {
                                            snackbarHostState.showSnackbar("URL copiée dans le presse-papiers.")
                                        }
                                    }
                                )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = item.title.ifBlank { item.url },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (isUnsynced) {
                                                Icons.Default.Close
                                            } else {
                                                Icons.Default.Check
                                            },
                                            contentDescription = if (isUnsynced) {
                                                "Non synchronisé avec le serveur"
                                            } else {
                                                "Synchronisé avec le serveur"
                                            },
                                            tint = if (isUnsynced) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(18.dp)
                                        )
                                        Icon(
                                            imageVector = if (item.isPrivate) {
                                                Icons.Default.Lock
                                            } else {
                                                Icons.Default.Public
                                            },
                                            contentDescription = if (item.isPrivate) "Privé" else "Public",
                                            modifier = Modifier.padding(start = 6.dp)
                                        )
                                        IconButton(
                                            onClick = {
                                                openLinkInBrowser(
                                                    context = context,
                                                    rawUrl = item.url,
                                                    scope = scope,
                                                    snackbarHostState = snackbarHostState
                                                )
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = "Ouvrir dans le navigateur",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onShareLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Share,
                                                contentDescription = "Partager",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onEditLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Éditer",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Supprimer",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable {
                                        openLinkInBrowser(
                                            context = context,
                                            rawUrl = item.url,
                                            scope = scope,
                                            snackbarHostState = snackbarHostState
                                        )
                                    }
                                )
                                EntryThumbnail(
                                    linkUrl = item.url,
                                    description = item.description,
                                    height = 140.dp,
                                    refreshKey = globalThumbRefreshTick,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                                if (item.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    MarkdownText(
                                        markdown = item.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (item.tags.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        item.tags.forEach { tag ->
                                            AssistChip(
                                                onClick = {
                                                    ShaarliDiagLog.diag("TAG_FILTER_SELECT source=card id=${item.id} tag=$tag")
                                                    onAddTagFilter(tag)
                                                },
                                                label = { Text("#$tag") }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "pagination-controls") {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            OutlinedButton(
                                enabled = hasPrevious && !isLoading,
                                onClick = onPreviousPage
                            ) {
                                Text("Précédent")
                            }
                            Text(
                                text = if (totalPages != null) {
                                    "Page $currentPage / $totalPages (${totalCount})"
                                } else {
                                    "Page $currentPage"
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                enabled = hasNext && !isLoading,
                                onClick = onNextPage
                            ) {
                                Text("Suivant")
                            }
                        }
                    }
                }
            }
        }
    }

    previewLink?.let { target ->
        LinkPreviewDialog(
            link = target,
            isUnsynced = target.id <= 0 || target.id in pendingLinkIds,
            globalRefreshTick = globalThumbRefreshTick,
            onDismiss = { previewLink = null },
            onSelectTag = { tag ->
                ShaarliDiagLog.diag("TAG_FILTER_SELECT source=preview id=${target.id} tag=$tag")
                previewLink = null
                onAddTagFilter(tag)
                onTagFilterInputChange("")
            },
            onCopyText = { textToCopy, message ->
                clipboardManager.setText(AnnotatedString(textToCopy))
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            },
            onPrependSummaryToDescription = { summary ->
                ShaarliDiagLog.diag("AI_SUMMARY_PREPEND id=${target.id} chars=${summary.length}")
                previewLink = null
                onEditLink(
                    target.copy(
                        description = prependSummaryToDescription(summary, target.description)
                    )
                )
            },
            onOpenBrowser = {
                previewLink = null
                openLinkInBrowser(
                    context = context,
                    rawUrl = target.url,
                    scope = scope,
                    snackbarHostState = snackbarHostState
                )
            },
            onEdit = {
                previewLink = null
                onEditLink(target)
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkPreviewDialog(
    link: ShaarliLink,
    isUnsynced: Boolean = false,
    globalRefreshTick: Int = 0,
    onDismiss: () -> Unit,
    onSelectTag: (String) -> Unit,
    onCopyText: (String, String) -> Unit,
    onPrependSummaryToDescription: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onEdit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var localThumbRefreshTick by remember(link.id, link.url) { mutableIntStateOf(0) }
    var isRefreshingThumb by remember(link.id, link.url) { mutableStateOf(false) }

    var summaryText by remember(link.id, link.url) { mutableStateOf<String?>(null) }
    var summaryError by remember(link.id, link.url) { mutableStateOf<String?>(null) }
    var isSummarizing by remember(link.id, link.url) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = link.title.ifBlank { link.url },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                EntryThumbnail(
                    linkUrl = link.url,
                    description = link.description,
                    height = 200.dp,
                    refreshKey = globalRefreshTick + localThumbRefreshTick
                )

                OutlinedButton(
                    enabled = !isRefreshingThumb && link.url.isNotBlank(),
                    onClick = {
                        ShaarliDiagLog.diag("THUMB_REFRESH_SINGLE id=${link.id} url=${link.url}")
                        isRefreshingThumb = true
                        scope.launch {
                            try {
                                EntryThumbnailResolver.refreshThumbnailForLink(
                                    linkUrl = link.url,
                                    description = link.description,
                                    forceReload = true
                                )
                                localThumbRefreshTick += 1
                            } finally {
                                isRefreshingThumb = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRefreshingThumb) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                        Text("Actualisation vignette...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text("Actualiser la vignette")
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isUnsynced) Icons.Default.Close else Icons.Default.Check,
                        contentDescription = null,
                        tint = if (isUnsynced) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isUnsynced) "En attente serveur" else "Synchronisé",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Icon(
                        imageVector = if (link.isPrivate) Icons.Default.Lock else Icons.Default.Public,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (link.isPrivate) "Privé" else "Public",
                        style = MaterialTheme.typography.labelMedium
                    )
                    if (link.created.isNotBlank()) {
                        Text(
                            text = "• ${link.created}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (link.description.isNotBlank()) {
                    MarkdownText(
                        markdown = link.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = "Aucune description / note.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    enabled = !isSummarizing,
                    onClick = {
                        ShaarliDiagLog.diag("AI_SUMMARY_TRIGGER id=${link.id} url=${link.url}")
                        isSummarizing = true
                        summaryError = null
                        scope.launch {
                            LinkAiSummarizer.summarizeLink(
                                context = context,
                                url = link.url,
                                title = link.title,
                                description = link.description
                            ).onSuccess { generated ->
                                summaryText = generated
                            }.onFailure { err ->
                                summaryError = err.message ?: "Échec du résumé IA"
                            }
                            isSummarizing = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSummarizing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                        Text("Résumé IA en cours...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text("Résumé IA")
                    }
                }

                if (!summaryError.isNullOrBlank()) {
                    Text(
                        text = summaryError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                summaryText?.let { summary ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Résumé IA",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = {
                                            onCopyText(summary, "Résumé IA copié dans le presse-papiers.")
                                        }
                                    ) {
                                        Text("Copier")
                                    }
                                    TextButton(
                                        onClick = { onPrependSummaryToDescription(summary) }
                                    ) {
                                        Text("En tête")
                                    }
                                }
                            }
                            MarkdownText(
                                markdown = summary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                if (link.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        link.tags.forEach { tag ->
                            AssistChip(
                                onClick = { onSelectTag(tag) },
                                label = { Text("#$tag") }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        onCopyText(link.url, "URL copiée dans le presse-papiers.")
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(end = 4.dp)
                    )
                    Text("Copier URL")
                }
                TextButton(onClick = onEdit) {
                    Text("Éditer")
                }
                TextButton(onClick = onOpenBrowser) {
                    Text("Ouvrir")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        }
    )
}

private fun openLinkInBrowser(
    context: Context,
    rawUrl: String,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState
) {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) {
        scope.launch { snackbarHostState.showSnackbar("URL du lien vide.") }
        return
    }

    val normalizedUrl = if (
        trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        trimmed
    } else {
        "https://$trimmed"
    }

    val uri = Uri.parse(normalizedUrl)
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        scope.launch { snackbarHostState.showSnackbar("Schéma d'URL non pris en charge.") }
        return
    }

    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        scope.launch {
            snackbarHostState.showSnackbar("Aucun navigateur disponible pour ouvrir ce lien.")
        }
    }
}