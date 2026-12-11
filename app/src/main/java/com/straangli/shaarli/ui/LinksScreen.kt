package com.straangli.shaarli.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.AppBrandLogo
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliDiagLog
import com.straangli.shaarli.ShaarliOverflowMenu
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val ViableGreen = Color(0xFF2E7D32)

@Composable
private fun InstanceViabilityBadge(
    isViable: Boolean?,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp
) {
    val dotColor = when (isViable) {
        true -> ViableGreen
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(dotColor)
    )
}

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
    isInstanceViable: Boolean? = null,
    links: List<ShaarliLink>,
    availableTags: List<ShaarliTagItem> = emptyList(),
    pendingSyncIds: Set<Int> = emptySet(),
    pendingSyncUrls: Set<String> = emptySet(),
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

    val urlCopiedMsg = stringResource(R.string.links_url_copied)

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppBrandLogo(size = 30.dp)
                        Column {
                            Text(stringResource(R.string.links_app_title), fontWeight = FontWeight.SemiBold)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                InstanceViabilityBadge(isViable = isInstanceViable)
                                Text(
                                    text = if (isSyncingThumbnails && syncProgressText != null) {
                                        context.getString(
                                            R.string.links_syncing_thumbnails_subtitle,
                                            instanceLabel,
                                            syncProgressText.orEmpty()
                                        )
                                    } else {
                                        instanceLabel
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenTagsScreen) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Label,
                            contentDescription = stringResource(R.string.links_manage_tags_cd)
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.links_refresh_cd)
                        )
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
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.links_add_cd)
                )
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
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text(stringResource(R.string.links_search_placeholder_short)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            onSearchQueryChange("")
                            onSearchSubmit()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.links_clear_cd)
                            )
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
                    label = { Text(stringResource(R.string.links_filter_all)) }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PUBLIC,
                    onClick = { onVisibilityChange(LinkVisibility.PUBLIC) },
                    label = { Text(stringResource(R.string.links_filter_public)) }
                )
                FilterChip(
                    selected = selectedVisibility == LinkVisibility.PRIVATE,
                    onClick = { onVisibilityChange(LinkVisibility.PRIVATE) },
                    label = { Text(stringResource(R.string.links_filter_private)) }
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
                    placeholder = { Text(stringResource(R.string.links_filter_tag_placeholder)) },
                    singleLine = true,
                    trailingIcon = {
                        if (tagFilterInput.isNotBlank()) {
                            IconButton(onClick = { onTagFilterInputChange("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.links_clear_tag_cd)
                                )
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
                    Text(stringResource(R.string.action_add))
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
                                    contentDescription = context.getString(R.string.links_remove_tag_cd, tag),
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
                        label = { Text(stringResource(R.string.links_reset_filters)) }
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
                    Text(stringResource(R.string.links_empty_found))
                }
            } else {
                val privateLabel = stringResource(R.string.links_visibility_private)
                val publicLabel = stringResource(R.string.links_visibility_public)
                val pendingSyncLabel = stringResource(R.string.links_badge_pending_sync)

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 84.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(links, key = { "${it.id}-${it.url}" }) { item ->
                        val isPendingSync = item.id <= 0 ||
                            item.id in pendingSyncIds ||
                            (item.url.isNotBlank() && item.url.trim() in pendingSyncUrls)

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
                                            snackbarHostState.showSnackbar(urlCopiedMsg)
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
                                            imageVector = if (isPendingSync) {
                                                Icons.Default.Sync
                                            } else {
                                                Icons.Default.CloudDone
                                            },
                                            contentDescription = if (isPendingSync) {
                                                pendingSyncLabel
                                            } else {
                                                publicLabel
                                            },
                                            tint = if (isPendingSync) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(20.dp)
                                        )
                                        Icon(
                                            imageVector = if (item.isPrivate) {
                                                Icons.Default.Lock
                                            } else {
                                                Icons.Default.Public
                                            },
                                            contentDescription = if (item.isPrivate) privateLabel else publicLabel,
                                            modifier = Modifier
                                                .padding(start = 6.dp)
                                                .size(20.dp)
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
                                                contentDescription = stringResource(R.string.links_open_browser_cd),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onShareLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Share,
                                                contentDescription = stringResource(R.string.links_action_share),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onEditLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = stringResource(R.string.links_action_edit),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteLink(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.links_action_delete),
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
                                    MarkdownDescriptionText(
                                        markdown = item.description,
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
                        val pageText = if (totalPages != null) {
                            context.getString(R.string.links_page_of, currentPage, totalPages, totalCount ?: 0)
                        } else {
                            context.getString(R.string.links_page_number, currentPage)
                        }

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
                                Text(stringResource(R.string.links_page_previous))
                            }
                            Text(
                                text = pageText,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                enabled = hasNext && !isLoading,
                                onClick = onNextPage
                            ) {
                                Text(stringResource(R.string.links_page_next))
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
            globalRefreshTick = globalThumbRefreshTick,
            onDismiss = { previewLink = null },
            onSelectTag = { tag ->
                ShaarliDiagLog.diag("TAG_FILTER_SELECT