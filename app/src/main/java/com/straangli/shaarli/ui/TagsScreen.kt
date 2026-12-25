package com.straangli.shaarli.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.AppBrandLogo
import com.straangli.shaarli.R
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliTagItem
import com.straangli.shaarli.data.ClientBookmarkCache
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit,
    onFilterLinksByTag: (String) -> Unit,
    onTagsMutated: () -> Unit = {}
) {
    val context = LocalContext.current
    val cache = remember(context) { ClientBookmarkCache(context) }
    val scope = rememberCoroutineScope()

    val cachedTags = remember { cache.loadTags() }
    var tags by remember { mutableStateOf(cachedTags) }
    var filterQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var renamingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var isMutating by remember { mutableStateOf(false) }
    var deletingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }

    fun loadTags(preferCacheFirst: Boolean = true) {
        scope.launch {
            val hasCache = if (preferCacheFirst) {
                val local = cache.loadTags()
                if (local.isNotEmpty()) {
                    tags = local
                    true
                } else {
                    false
                }
            } else {
                false
            }
            isLoading = !hasCache
            errorMessage = null

            api.fetchTags(fetchAllLimit = true)
                .onSuccess { fetched ->
                    tags = fetched
                    cache.saveTags(fetched)
                    errorMessage = null
                }
                .onFailure { err ->
                    val errMsg = err.message ?: "Impossible de charger les tags"
                    val local = cache.loadTags()
                    if (local.isNotEmpty()) {
                        tags = local
                    }
                    if (errMsg.contains("401", ignoreCase = true) || local.isEmpty() && tags.isEmpty()) {
                        errorMessage = errMsg
                    }
                }
            isLoading = false
        }
    }

    LaunchedEffect(api) {
        loadTags(preferCacheFirst = true)
    }

    val filteredTags = remember(tags, filterQuery) {
        val needle = filterQuery.trim().removePrefix("#").lowercase()
        if (needle.isEmpty()) {
            tags
        } else {
            tags.filter { it.name.lowercase().contains(needle) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppBrandLogo(size = 28.dp)
                        Text(
                            text = stringResource(R.string.tags_screen_title),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { loadTags(preferCacheFirst = false) },
                        enabled = !isLoading && !isMutating
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                label = { Text(stringResource(R.string.tags_filter_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = context.getString(R.string.tags_count_label, filteredTags.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isLoading) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (filteredTags.isEmpty() && !isLoading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(stringResource(R.string.tags_empty_state))
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredTags, key = { it.name }) { tagItem ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onFilterLinksByTag(tagItem.name) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "#${tagItem.name}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = tagItem.count.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    enabled = !isMutating,
                                    onClick = {
                                        renamingTag = tagItem
                                        newTagName = tagItem.name
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = context.getString(R.string.tags_rename_cd, tagItem.name)
                                    )
                                }
                                IconButton(
                                    enabled = !isMutating,
                                    onClick = { deletingTag = tagItem }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = context.getString(R.string.tags_delete_cd, tagItem.name)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renamingTag?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isMutating) renamingTag = null },
            title = { Text(context.getString(R.string.tags_rename_hashtag_title, target.name)) },
            text = {
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    label = { Text(stringResource(R.string.tags_new_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = !isMutating && newTagName.trim().removePrefix("#").isNotEmpty(),
                    onClick = {
                        val cleaned = newTagName.trim().removePrefix("#")
                        isMutating = true
                        scope.launch {
                            api.renameTag(
                                oldTagName = target.name,
                                newTagName = cleaned
                            )
                                .onSuccess { renamed ->
                                    val resolvedName = renamed.name.trim().removePrefix("#").ifBlank { cleaned }
                                    val updated = tags.map {
                                        if (it.name == target.name) {
                                            it.copy(
                                                name = resolvedName,
                                                count = if (renamed.count > 0) renamed.count else it.count
                                            )
                                        } else {
                                            it
                                        }
                                    }
                                    tags = updated
                                    cache.saveTags(updated)
                                    renamingTag = null
                                    onTagsMutated()
                                }
                                .onFailure { err ->
                                    errorMessage = err.message ?: "Échec du renommage"
                                }
                            isMutating = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.tags_action_validate))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isMutating,
                    onClick = { renamingTag = null }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    deletingTag?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isMutating) deletingTag = null },
            title = { Text(context.getString(R.string.tags_delete_hashtag_title, target.name)) },
            text = { Text(stringResource(R.string.tags_delete_hashtag_confirm)) },
            confirmButton = {
                Button(
                    enabled = !isMutating,
                    onClick = {
                        isMutating = true
                        scope.launch {
                            api.deleteTag(target.name)
                                .onSuccess {
                                    val updated = tags.filterNot { it.name == target.name }
                                    tags = updated
                                    cache.saveTags(updated)
                                    deletingTag = null
                                    onTagsMutated()
                                }
                                .onFailure { err ->
                                    errorMessage = err.message ?: "Échec de la suppression"
                                }
                            isMutating = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isMutating,
                    onClick = { deletingTag = null }
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}