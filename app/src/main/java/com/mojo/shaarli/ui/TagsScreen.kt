package com.mojo.shaarli.ui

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
import com.mojo.shaarli.ShaarliRestApiV1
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

    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var renamingTag by remember { mutableStateOf<String?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var isRenaming by remember { mutableStateOf(false) }

    var deletingTag by remember { mutableStateOf<String?>(null) }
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
                        items(tags, key = { it }) { tagName ->
                            ListItem(
                                headlineContent = {
                                    Text(
                                        text = "#$tagName",
                                        modifier = Modifier.clickable {
                                            onFilterLinksByTag(tagName)
                                        }
                                    )
                                },
                                trailingContent = {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                renamingTag = tagName
                                                newTagName = tagName
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Renommer le tag $tagName"
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingTag = tagName }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Supprimer le tag $tagName"
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.clickable {
                                    onFilterLinksByTag(tagName)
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
            title = { Text("Renommer #$currentTag") },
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
                            api.renameTag(currentTag, targetNew)
                                .onSuccess { updatedName ->
                                    tags = tags.map { if (it == currentTag) updatedName else it }.distinct()
                                    renamingTag = null
                                    snackbarHostState.showSnackbar("Tag renommé en #$updatedName.")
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
            text = { Text("Supprimer le tag « #$targetTag » de Shaarli ?") },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            api.deleteTag(targetTag)
                                .onSuccess {
                                    tags = tags.filterNot { it == targetTag }
                                    deletingTag = null
                                    snackbarHostState.showSnackbar("Tag #$targetTag supprimé.")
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