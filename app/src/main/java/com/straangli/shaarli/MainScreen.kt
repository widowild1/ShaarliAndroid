package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliConfig
import com.straangli.shaarli.data.ShaarliLink
import com.straangli.shaarli.ui.CreateLinkScreen
import com.straangli.shaarli.ui.CreateLinkViewModel
import com.straangli.shaarli.ui.ShaarliBackupSection
import com.straangli.shaarli.ui.ShaarliBackupViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShaarliMainScreen(
    baseUrl: String,
    apiSecret: String,
    initialLinks: List<EditableLink> = emptyList(),
    onAvailableTagsChanged: (List<ShaarliTagItem>) -> Unit = {},
    backupViewModel: ShaarliBackupViewModel = viewModel(),
    createLinkViewModel: CreateLinkViewModel = viewModel()
) {
    val coroutineScope = rememberCoroutineScope()
    val config = remember(baseUrl, apiSecret) {
        ShaarliConfig(baseUrl = baseUrl, apiSecret = apiSecret)
    }
    val apiClient = remember { ShaarliApiClient() }
    val restApi = remember(baseUrl, apiSecret) {
        ShaarliRestApiV1(baseUrl = baseUrl, apiSecret = apiSecret)
    }
    val updater = remember(baseUrl, apiSecret) {
        ShaarliRestLinkUpdater(baseUrl = baseUrl, apiSecret = apiSecret)
    }
    val links = remember {
        mutableStateListOf<EditableLink>().apply { addAll(initialLinks) }
    }

    var availableTags by remember { mutableStateOf<List<ShaarliTagItem>>(emptyList()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var editingLink by remember { mutableStateOf<EditableLink?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val refreshLinksAndTags: () -> Unit = {
        refreshKey++
        if (config.baseUrl.isNotBlank() && config.apiSecret.isNotBlank()) {
            coroutineScope.launch {
                apiClient.fetchLinks(config = config, query = "", limit = 100)
                    .onSuccess { fetched ->
                        links.clear()
                        links.addAll(fetched.map { it.toEditableLink() })
                    }
            }
        }
    }

    LaunchedEffect(baseUrl, apiSecret, refreshKey) {
        if (baseUrl.isNotBlank() && apiSecret.isNotBlank()) {
            restApi.fetchTags().onSuccess { fetchedTags ->
                availableTags = fetchedTags
                onAvailableTagsChanged(fetchedTags)
            }
        } else {
            availableTags = emptyList()
            onAvailableTagsChanged(emptyList())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TextButton(onClick = { showBackupDialog = true }) {
                        Text(stringResource(R.string.main_action_backup))
                    }
                    TextButton(onClick = { refreshKey++ }) {
                        Text(stringResource(R.string.links_menu_tags))
                    }
                    TextButton(onClick = { showAboutDialog = true }) {
                        Text(stringResource(R.string.links_menu_about))
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Text(stringResource(R.string.main_fab_add))
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(links, key = { it.id }) { item ->
                LinkEntryCard(
                    link = item,
                    onEditClick = { editingLink = item }
                )
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(stringResource(R.string.main_dialog_new_link_or_note)) },
            text = {
                CreateLinkScreen(
                    config = config,
                    viewModel = createLinkViewModel,
                    onLinkCreated = {
                        showCreateDialog = false
                        refreshLinksAndTags()
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = {
                backupViewModel.clearMessage()
                showBackupDialog = false
            },
            title = { Text(stringResource(R.string.links_menu_backup)) },
            text = {
                ShaarliBackupSection(
                    config = config,
                    viewModel = backupViewModel,
                    onRefreshAfterImport = refreshLinksAndTags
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

    editingLink?.let { targetLink ->
        EditLinkDialog(
            link = targetLink,
            updater = updater,
            instanceUrl = InstanceNoteBuilder.normalizeInstanceUrl(baseUrl),
            availableTags = availableTags,
            onDismiss = { editingLink = null },
            onSaved = { savedLink: EditableLink ->
                val index = links.indexOfFirst { it.id == savedLink.id }
                if (index >= 0) {
                    links[index] = savedLink
                }
                editingLink = null
            }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            baseUrl = baseUrl,
            apiSecret = apiSecret,
            onDismiss = { showAboutDialog = false }
        )
    }
}

@Composable
private fun LinkEntryCard(
    link: EditableLink,
    onEditClick: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = link.title.ifBlank { link.url },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = link.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (link.tags.isNotEmpty()) {
                    Text(
                        text = link.tags.joinToString(" ") { "#$it" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            TextButton(onClick = onEditClick) {
                Text(stringResource(R.string.links_action_edit))
            }
        }
    }
}

fun ShaarliLink.toEditableLink(): EditableLink = EditableLink(
    id = id.toLong(),
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate,
    instanceUrl = "",
    shorturl = shorturl,
    created = created,
    updated = updated,
    localId = localId
)

fun EditableLink.toShaarliLink(original: ShaarliLink): ShaarliLink = original.copy(
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate,
    localId = localId.ifBlank { original.localId }
)