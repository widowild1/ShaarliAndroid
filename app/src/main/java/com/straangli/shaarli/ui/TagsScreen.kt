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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliTagItem
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit,
    onFilterLinksByTag: (String) -> Unit,
    onTagsMutated: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tags by remember { mutableStateOf<List<ShaarliTagItem>>(emptyList()) }
    var filterQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var renamingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }
    var newTagNameInput by remember { mutableStateOf("") }
    var isMutating by remember { mutableStateOf(false) }

    var deletingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }

    fun loadTags() {
        scope.launch {
            isLoading = true
            errorMessage = null
            api.fetchTags()
                .onSuccess { fetched ->
                    tags = fetched
                        .map { it.copy(name = it.name.trim().removePrefix("#")) }
                        .filter { it.name.isNotEmpty() }
                        .sortedWith(
                            compareByDescending<ShaarliTagItem> { it.count }
                                .thenBy { it.name.lowercase() }
                        )
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Impossible de charger les tags"
                }
            isLoading = false
        }
    }

    LaunchedEffect(api) {
        loadTags()
    }

    val filteredTags = remember(tags, filterQuery) {
        val q = filterQuery.trim().removePrefix("#").lowercase()
        if (q.isEmpty()) tags
        else tags.filter { it.name.lowercase().contains(q) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tags", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { loadTags() },
                        enabled = !isLoading && !isMutating
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualiser")
                    }
                }
            )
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
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("Filtrer un tag...") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (filterQuery.isNotEmpty()) {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Effacer")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "${filteredTags.size} tag(s)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (errorMessage != null && !isLoading) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            if (isLoading && tags.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    CircularProgressIndicator()
                }
            } else if (filteredTags.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text("Aucun tag trouvé.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredTags, key = { it.name }) { tag ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onFilterLinksByTag(tag.name) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "#${tag.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AssistChip(
                                        onClick = { onFilterLinksByTag(tag.name) },
                                        label = { Text("${tag.count}") }
                                    )
                                    IconButton(
                                        onClick = {
                                            renamingTag = tag
                                            newTagNameInput = tag.name
                                        },
                                        enabled = !isMutating
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Renommer le tag ${tag.name}"
                                        )
                                    }
                                    IconButton(
                                        onClick = { deletingTag = tag },
                                        enabled = !isMutating
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Supprimer le tag ${tag.name}"
                                        )
                                    }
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
            title = { Text("Renommer #${target.name}") },
            text = {
                OutlinedTextField(
                    value = newTagNameInput,
                    onValueChange = { newTagNameInput = it },
                    label = { Text("Nouveau nom") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = !isMutating && newTagNameInput.trim().removePrefix("#").isNotEmpty(),
                    onClick = {
                        val cleanNew = newTagNameInput.trim().removePrefix("#")
                        isMutating = true
                        scope.launch {
                            api.renameTag(oldTagName = target.name, newTagName = cleanNew)
                                .onSuccess {
                                    renamingTag = null
                                    loadTags()
                                    onTagsMutated()
                                    snackbarHostState.showSnackbar("Tag renommé en #$cleanNew.")
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Échec renommage : ${err.message}")
                                }
                            isMutating = false
                        }
                    }
                ) {
                    Text(if (isMutating) "Enregistrement..." else "Renommer")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isMutating,
                    onClick = { renamingTag = null }
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    deletingTag?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isMutating) deletingTag = null },
            title = { Text("Supprimer #${target.name}") },
            text = {
                Text("Retirer le tag « #${target.name} » de tous les liens de l'instance ?")
            },
            confirmButton = {
                Button(
                    enabled = !isMutating,
                    onClick = {
                        isMutating = true
                        scope.launch {
                            api.deleteTag(target.name)
                                .onSuccess {
                                    deletingTag = null
                                    loadTags()
                                    onTagsMutated()
                                    snackbarHostState.showSnackbar("Tag #${target.name} supprimé.")
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Échec suppression : ${err.message}")
                                }
                            isMutating = false
                        }
                    }
                ) {
                    Text(if (isMutating) "Suppression..." else "Supprimer")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isMutating,
                    onClick = { deletingTag = null }
                ) {
                    Text("Annuler")
                }
            }
        )
    }
}