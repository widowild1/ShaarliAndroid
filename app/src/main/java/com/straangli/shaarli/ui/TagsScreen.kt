package com.straangli.shaarli.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.ShaarliTagItem
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit,
    onFilterLinksByTag: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tags by remember { mutableStateOf<List<ShaarliTagItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var renamingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var isRenaming by remember { mutableStateOf(false) }

    var deletingTag by remember { mutableStateOf<ShaarliTagItem?>(null) }
    var isDeleting by remember { mutableStateOf(false) }

    fun refreshTags() {
        scope.launch {
            isLoading = true
            errorMessage = null
            api.fetchTags()
                .onSuccess { fetched ->
                    tags = fetched
                }
                .onFailure { err ->
                    errorMessage = err.message ?: "Impossible de charger les tags"
                }
            isLoading = false
        }
    }

    LaunchedEffect(api) {
        refreshTags()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tags") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                isLoading && tags.isEmpty() -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                errorMessage != null && tags.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errorMessage ?: "Erreur",
                            color = MaterialTheme.colorScheme.error
                        )
                        Button(onClick = { refreshTags() }) {
                            Text("Réessayer")
                        }
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(tags, key = { it.name }) { tagItem ->
                            ListItem(
                                headlineContent = {
                                    Text(
                                        text = "#${tagItem.name}",
                                        modifier = Modifier.clickable {
                                            onFilterLinksByTag(tagItem.name)
                                        }
                                    )
                                },
                                supportingContent = {
                                    if (tagItem.count > 0) {
                                        Text("${tagItem.count} lien(s)")
                                    }
                                },
                                trailingContent = {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                renamingTag = tagItem
                                                newTagName = tagItem.name
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Renommer le tag ${tagItem.name}"
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingTag = tagItem }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Supprimer le tag ${tagItem.name}"
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.clickable {
                                    onFilterLinksByTag(tagItem.name)
                                }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    renamingTag?.let { currentTag ->
        AlertDialog(
            onDismissRequest = { if (!isRenaming) renamingTag = null },
            title = { Text("Renommer #${currentTag.name}") },
            text = {
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    label = { Text("Nouveau nom") },
                    singleLine = true,
                    enabled = !isRenaming,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = !isRenaming && newTagName.trim().removePrefix("#").isNotBlank(),
                    onClick = {
                        val targetNew = newTagName.trim().removePrefix("#")
                        isRenaming = true
                        scope.launch {
                            api.renameTag(currentTag.name, targetNew)
                                .onSuccess {
                                    tags = tags
                                        .map { if (it.name == currentTag.name) it.copy(name = targetNew) else it }
                                        .distinctBy { it.name }
                                    renamingTag = null
                                    snackbarHostState.showSnackbar("Tag renommé en #$targetNew.")
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Échec renommage : ${err.message}")
                                }
                            isRenaming = false
                        }
                    }
                ) {
                    Text(if (isRenaming) "Enregistrement..." else "Renommer")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRenaming,
                    onClick = { renamingTag = null }
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    deletingTag?.let { targetTag ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deletingTag = null },
            title = { Text("Supprimer le tag") },
            text = { Text("Supprimer le tag « #${targetTag.name} » de Shaarli ?") },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            api.deleteTag(targetTag.name)
                                .onSuccess {
                                    tags = tags.filterNot { it.name == targetTag.name }
                                    deletingTag = null
                                    snackbarHostState.showSnackbar("Tag #${targetTag.name} supprimé.")
                                }
                                .onFailure { err ->
                                    snackbarHostState.showSnackbar("Échec suppression : ${err.message}")
                                }
                            isDeleting = false
                        }
                    }
                ) {
                    Text(if (isDeleting) "Suppression..." else "Supprimer")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = { deletingTag = null }
                ) {
                    Text("Annuler")
                }
            }
        )
    }
}