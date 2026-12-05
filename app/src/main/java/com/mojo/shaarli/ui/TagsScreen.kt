package com.mojo.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.mojo.shaarli.ShaarliRestApiV1
import com.mojo.shaarli.ShaarliTagItem
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit,
    onFilterLinksByTag: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tags by remember { mutableStateOf<List<ShaarliTagItem>>(emptyList()) }
    var filterText by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var renamingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var isMutating by remember { mutableStateOf(false) }

    var deletingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }

    fun loadTags() {
        scope.launch {
            isLoading = true
            errorMessage = null
            api.fetchTags()
                .onSuccess { fetched ->
                    tags = fetched.sortedByDescending { it.count }
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Erreur lors du chargement des tags"
                }
            isLoading = false
        }
    }

    LaunchedEffect(api) {
        loadTags()
    }

    val visibleTags = remember(tags, filterText) {
        val needle = filterText.trim().removePrefix("#").lowercase()
        if (needle.isEmpty()) {
            tags
        } else {
            tags.filter { it.name.lowercase().contains(needle) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tags (${tags.size})", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { loadTags() }, enabled = !isLoading && !isMutating) {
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
                value = filterText,
                onValueChange = { filterText = it },
                placeholder = { Text("Filtrer un tag...") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (filterText.isNotEmpty()) {
                        IconButton(onClick = { filterText = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Effacer")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }

            if (isLoading && tags.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    CircularProgressIndicator()
                }
            } else if (visibleTags.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text("Aucun tag trouvé.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(visibleTags, key = { it.name }) { tagItem ->
                        Card(
                            onClick = { onFilterLinksByTag(tagItem.name) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${tagItem.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${tagItem.count} lien(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        enabled = !isMutating,
                                        onClick = {
                                            renamingTag = tagItem
                                            newTagName = tagItem.name
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Renommer ou fusionner",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        enabled = !isMutating,
                                        onClick = { deletingTag = tagItem },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Supprimer le tag",
                                            modifier = Modifier.size(20.dp)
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
        val cleanedTarget = newTagName.trim().removePrefix("#")
        AlertDialog(
            onDismissRequest = { if (!isMutating) renamingTag = null },
            title = { Text("Renommer ou fusionner #${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Si le tag cible existe déjà, les liens seront fusionnés.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        label = { Text("Nouveau nom de tag") },
                        singleLine = true,
                        enabled = !isMutating,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isMutating && cleanedTarget.isNotEmpty() && cleanedTarget != target.name,
                    onClick = {
                        isMutating = true
                        scope.launch {
                            api.renameTag(target.name, cleanedTarget)
                                .onSuccess {
                                    renamingTag = null
                                    snackbarHostState.showSnackbar("Tag mis à jour : #$cleanedTarget")
                                    loadTags()
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Échec : ${err.message}")
                                }
                            isMutating = false
                        }
                    }
                ) {
                    Text(if (isMutating) "Enregistrement..." else "Valider")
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
            title = { Text("Supprimer le tag #${target.name}") },
            text = {
                Text("Retirer #${target.name} de l'ensemble de vos liens Shaarli ?")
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
                                    snackbarHostState.showSnackbar("Tag #${target.name} supprimé.")
                                    loadTags()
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