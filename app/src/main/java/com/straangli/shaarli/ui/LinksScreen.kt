package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliDiagLog
import kotlinx.coroutines.launch

data class ShaarliLinkItem(
    val id: Int,
    val url: String,
    val title: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LinksScreen(
    links: List<ShaarliLinkItem>,
    bearerToken: String? = null,
    debugLogsEnabled: Boolean = false,
    onToggleDebugLogs: (Boolean) -> Unit = {},
    onRefreshLinks: () -> Unit = {},
    onOpenInBrowser: (ShaarliLinkItem) -> Unit = {},
    onRequestAiSummary: (ShaarliLinkItem) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var menuExpanded by remember { mutableStateOf(false) }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var previewLink by remember { mutableStateOf<ShaarliLinkItem?>(null) }

    var isSyncingThumbnails by remember { mutableStateOf(false) }
    var syncProgressText by remember { mutableStateOf<String?>(null) }
    var globalThumbRefreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(bearerToken) {
        EntryThumbnailResolver.configureBearerTokenProvider { bearerToken }
    }

    val filteredLinks = remember(links, selectedTag) {
        if (selectedTag == null) links else links.filter { selectedTag in it.tags }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Liens Shaarli",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isSyncingThumbnails && syncProgressText != null) {
                            Text(
                                text = "Vignettes : $syncProgressText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshLinks,
                        enabled = !isSyncingThumbnails
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Actualiser les liens"
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Menu"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (isSyncingThumbnails) {
                                            syncProgressText?.let { "Synchronisation ($it)..." }
                                                ?: "Synchronisation..."
                                        } else {
                                            "Synchroniser les vignettes"
                                        }
                                    )
                                },
                                enabled = !isSyncingThumbnails && links.isNotEmpty(),
                                onClick = {
                                    menuExpanded = false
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
                                        } finally {
                                            isSyncingThumbnails = false
                                            syncProgressText = null
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (debugLogsEnabled) "Debug logs : Activé" else "Debug logs : Désactivé")
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleDebugLogs(!debugLogsEnabled)
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredLinks, key = { it.id }) { item ->
                Card(
                    onClick = {
                        ShaarliDiagLog.diag("PREVIEW_OPEN id=${item.id} tags=${item.tags.size} url=${item.url}")
                        previewLink = item
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        EntryThumbnail(
                            linkUrl = item.url,
                            description = item.description,
                            height = 150.dp,
                            refreshKey = globalThumbRefreshTick
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.title.ifBlank { item.url },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (item.tags.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                item.tags.forEach { tag ->
                                    val active = selectedTag == tag
                                    FilterChip(
                                        selected = active,
                                        onClick = {
                                            val nextTag = if (active) null else tag
                                            selectedTag = nextTag
                                            ShaarliDiagLog.diag("TAG_FILTER_SELECT source=card id=${item.id} tag=$tag")
                                        },
                                        label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewLink?.let { current ->
        LinkPreviewDialog(
            link = current,
            globalRefreshTick = globalThumbRefreshTick,
            onDismiss = { previewLink = null },
            onOpenInBrowser = {
                previewLink = null
                onOpenInBrowser(current)
            },
            onRequestAiSummary = { onRequestAiSummary(current) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkPreviewDialog(
    link: ShaarliLinkItem,
    globalRefreshTick: Int = 0,
    onDismiss: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onRequestAiSummary: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var localRefreshTick by remember(link.id, link.url) { mutableIntStateOf(0) }
    var isRefreshingThumb by remember(link.id, link.url) { mutableStateOf(false) }

    val effectiveRefreshKey = globalRefreshTick + localRefreshTick

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = link.title.ifBlank { link.url },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EntryThumbnail(
                    linkUrl = link.url,
                    description = link.description,
                    height = 180.dp,
                    refreshKey = effectiveRefreshKey
                )
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (link.description.isNotBlank()) {
                    Text(
                        text = link.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (link.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        link.tags.forEach { tag ->
                            AssistChip(
                                onClick = {},
                                label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
                OutlinedButton(
                    enabled = !isRefreshingThumb && link.url.isNotBlank(),
                    onClick = {
                        scope.launch {
                            isRefreshingThumb = true
                            try {
                                localRefreshTick += 1
                                EntryThumbnailResolver.refreshThumbnailForLink(
                                    linkUrl = link.url,
                                    description = link.description,
                                    forceReload = true
                                )
                            } finally {
                                isRefreshingThumb = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRefreshingThumb) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Actualisation...")
                    } else {
                        Text("Actualiser la vignette")
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRequestAiSummary) {
                    Text("Résumé IA")
                }
                Button(onClick = onOpenInBrowser) {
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