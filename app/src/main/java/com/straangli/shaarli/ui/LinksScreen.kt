package com.straangli.shaarli.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ShaarliLink

@Composable
fun LinkPreviewDialog(
    link: ShaarliLink,
    onDismiss: () -> Unit,
    onEdit: (ShaarliLink) -> Unit,
    onShare: (ShaarliLink) -> Unit,
    onDelete: (ShaarliLink) -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = link.title.ifBlank { stringResource(R.string.links_preview_title) },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (link.description.isNotBlank()) {
                    Text(
                        text = link.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (link.tags.isNotEmpty()) {
                    Text(
                        text = link.tags.joinToString(" ") { "#$it" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            ) {
                Text(stringResource(R.string.links_action_open_browser))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onEdit(link)
                    }
                ) {
                    Text(stringResource(R.string.links_action_edit))
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onShare(link)
                    }
                ) {
                    Text(stringResource(R.string.links_action_share))
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onDelete(link)
                    }
                ) {
                    Text(stringResource(R.string.links_action_delete))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.links_close))
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LinksScreen(
    instanceLabel: String,
    links: List<ShaarliLink>,
    availableTags: List<ShaarliTagItem>,
    searchQuery: String,
    selectedVisibility: LinkVisibility,
    selectedTags: List<String>,
    tagFilterInput: String,
    offset: Int,
    limit: Int,
    totalCount: Int?,
    isLoading: Boolean,
    errorMessage: String?,
    snackbarHostState: SnackbarHostState,
    bearerToken: String?,
    pendingOperationsCount: Int,
    pendingLinkIds: Set<Int>,
    isSyncingQueue: Boolean,
    onFlushQueue: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onVisibilityChange: (LinkVisibility) -> Unit,
    onTagFilterInputChange: (String) -> Unit,
    onAddTagFilter: (String) -> Unit,
    onRemoveTagFilter: (String) -> Unit,
    onClearAllFilters: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTagsScreen: () -> Unit,
    onOpenActivityScreen: () -> Unit,
    onOpenBackupDialog: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onOpenSettingsDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit,
    onOpenAiConfigDialog: () -> Unit,
    onEditLink: (ShaarliLink) -> Unit,
    onShareLink: (ShaarliLink) -> Unit,
    onDeleteLink: (ShaarliLink) -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    var previewLink by remember { mutableStateOf<ShaarliLink?>(null) }

    val hasActiveFilters = searchQuery.isNotBlank() ||
        selectedVisibility != LinkVisibility.ALL ||
        selectedTags.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.links_app_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (instanceLabel.isNotBlank()) {
                            Text(
                                text = instanceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.links_refresh_cd)
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.links_overflow_cd)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_tags)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenTagsScreen()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_activity)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenActivityScreen()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_backup)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenBackupDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_ai_summary)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenAiConfigDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_settings)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettingsDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.links_menu_about)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenAboutDialog()
                                }
                            )
                        }
                    }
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
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            if (pendingOperationsCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = context.getString(R.string.links_pending_sync_banner, pendingOperationsCount),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            enabled = !isSyncingQueue,
                            onClick = onFlushQueue
                        ) {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(
                                text = if (isSyncingQueue) {
                                    stringResource(R.string.links_syncing)
                                } else {
                                    stringResource(R.string.links_sync_now)
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                label = { Text(stringResource(R.string.links_search_label)) },
                placeholder = { Text(stringResource(R.string.links_search_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.links_clear_search_cd)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                OutlinedTextField(
                    value = tagFilterInput,
                    onValueChange = onTagFilterInputChange,
                    label = { Text(stringResource(R.string.links_filter_tag_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (tagFilterInput.isNotBlank()) {
                                onAddTagFilter(tagFilterInput)
                            }
                        }
                    ),
                    trailingIcon = {
                        IconButton(
                            enabled = tagFilterInput.isNotBlank(),
                            onClick = { onAddTagFilter(tagFilterInput) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.links_add_tag_filter_cd)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                if (hasActiveFilters) {
                    TextButton(onClick = onClearAllFilters) {
                        Text(stringResource(R.string.links_clear_filters))
                    }
                }
            }

            if (selectedTags.isNotEmpty()) {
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
                            onClick = { onRemoveTagFilter(tag) },
                            label = { Text("#$tag") },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = context.getString(R.string.links_remove_tag_filter_cd, tag),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }

            val quickTags = remember(availableTags, selectedTags) {
                availableTags
                    .map { it.name.trim() }
                    .filter { name ->
                        name.isNotEmpty() && selectedTags.none { it.equals(name, ignoreCase = true) }
                    }
                    .take(6)
            }
            if (quickTags.isNotEmpty() && selectedTags.isEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    quickTags.forEach { tagName ->
                        AssistChip(
                            onClick = { onAddTagFilter(tagName) },
                            label = { Text("#$tagName") }
                        )
                    }
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (isLoading && links.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    CircularProgressIndicator()
                }
            } else if (links.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.links_empty_state),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(links, key = { "${it.id}_${it.url}" }) { item ->
                        val isPending = item.id in pendingLinkIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { previewLink = item }
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    EntryThumbnail(
                                        url = item.url,
                                        title = item.title,
                                        bearerToken = bearerToken
                                    )
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = item.title.ifBlank { item.url },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.isPrivate || isPending) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (item.isPrivate) {
                                                    AssistChip(
                                                        onClick = {},
                                                        enabled = false,
                                                        label = { Text(stringResource(R.string.links_badge_private)) }
                                                    )
                                                }
                                                if (isPending) {
                                                    AssistChip(
                                                        onClick = {},
                                                        enabled = false,
                                                        label = { Text(stringResource(R.string.links_badge_pending_sync)) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (item.description.isNotBlank()) {
                                    Text(
                                        text = item.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (item.tags.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        item.tags.forEach { tag ->
                                            AssistChip(
                                                onClick = { onAddTagFilter(tag) },
                                                label = { Text("#$tag") }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.End,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    IconButton(onClick = { onEditLink(item) }) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = stringResource(R.string.links_action_edit)
                                        )
                                    }
                                    IconButton(onClick = { onShareLink(item) }) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = stringResource(R.string.links_action_share)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteLink(item) }) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.links_action_delete)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val startIdx = if (links.isEmpty()) 0 else offset + 1
                        val endIdx = offset + links.size
                        val pageSummary = if (totalCount != null && totalCount > 0) {
                            context.getString(R.string.links_page_info_total, startIdx, endIdx, totalCount)
                        } else {
                            context.getString(R.string.links_page_info, startIdx, endIdx)
                        }
                        val canGoNext = if (totalCount != null) {
                            (offset + links.size) < totalCount
                        } else {
                            links.size >= limit
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            OutlinedButton(
                                enabled = offset > 0 && !isLoading,
                                onClick = onPreviousPage
                            ) {
                                Text(stringResource(R.string.links_page_previous))
                            }
                            Text(
                                text = pageSummary,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                enabled = canGoNext && !isLoading,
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

    previewLink?.let { currentPreview ->
        LinkPreviewDialog(
            link = currentPreview,
            onDismiss = { previewLink = null },
            onEdit = onEditLink,
            onShare = onShareLink,
            onDelete = onDeleteLink
        )
    }
}