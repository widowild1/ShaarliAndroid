package com.mojo.shaarli.ui

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mojo.shaarli.AboutDialog
import com.mojo.shaarli.EditableLink
import com.mojo.shaarli.EditLinkDialog
import com.mojo.shaarli.ShaarliRestLinkUpdater
import com.mojo.shaarli.SharedPayload
import com.mojo.shaarli.data.ConfigRepository
import com.mojo.shaarli.data.ShaarliApiClient
import com.mojo.shaarli.data.ShaarliLink
import kotlinx.coroutines.launch

private fun ShaarliLink.toEditableLink(): EditableLink = EditableLink(
    id = id.toLong(),
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate
)

private fun EditableLink.toShaarliLink(original: ShaarliLink): ShaarliLink = original.copy(
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate
)

@Composable
fun ShaarliApp(
    configRepository: ConfigRepository,
    incomingShare: SharedPayload?,
    onConsumeShare: () -> Unit
) {
    val context = LocalContext.current
    val apiClient = remember { ShaarliApiClient() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var config by remember { mutableStateOf(configRepository.loadConfig()) }
    var links by remember { mutableStateOf<List<ShaarliLink>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showSettings by remember { mutableStateOf(config.apiSecret.isBlank()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var editingLink by remember { mutableStateOf<EditableLink?>(null) }
    var deletingLink by remember { mutableStateOf<ShaarliLink?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var draftUrl by remember { mutableStateOf("") }
    var draftTitle by remember { mutableStateOf("") }

    val linkUpdater = remember(config.baseUrl, config.apiSecret) {
        ShaarliRestLinkUpdater(
            baseUrl = config.baseUrl,
            apiSecret = config.apiSecret
        )
    }

    fun loadLinks(query: String = searchQuery) {
        scope.launch {
            isLoading = true
            errorMessage = null
            apiClient.fetchLinks(config, query = query)
                .onSuccess { fetched -> links = fetched }
                .onFailure { err -> errorMessage = err.message ?: "Erreur réseau" }
            isLoading = false
        }
    }

    LaunchedEffect(config.baseUrl, config.apiSecret) {
        if (config.apiSecret.isNotBlank()) {
            loadLinks(searchQuery)
        }
    }

    LaunchedEffect(incomingShare) {
        if (incomingShare != null) {
            draftUrl = incomingShare.url
            draftTitle = incomingShare.title
            showAddDialog = true
            onConsumeShare()
        }
    }

    LinksScreen(
        instanceLabel = config.baseUrl,
        links = links,
        searchQuery = searchQuery,
        isLoading = isLoading,
        errorMessage = errorMessage,
        snackbarHostState = snackbarHostState,
        onSearchQueryChange = { newQuery ->
            searchQuery = newQuery
            loadLinks(newQuery)
        },
        onSearchSubmit = { loadLinks(searchQuery) },
        onRefresh = { loadLinks(searchQuery) },
        onOpenAddDialog = {
            draftUrl = ""
            draftTitle = ""
            showAddDialog = true
        },
        onOpenSettingsDialog = { showSettings = true },
        onOpenAboutDialog = { showAboutDialog = true },
        onEditLink = { link -> editingLink = link.toEditableLink() },
        onShareLink = { link ->
            val shareText = if (link.title.isNotBlank()) "${link.title} - ${link.url}" else link.url
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (link.title.isNotBlank()) {
                    putExtra(Intent.EXTRA_SUBJECT, link.title)
                }
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            val chooser = Intent.createChooser(sendIntent, "Partager le lien").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        },
        onDeleteLink = { link ->
            deletingLink = link
        }
    )

    if (showSettings) {
        SettingsDialog(
            currentConfig = config,
            onDismiss = { showSettings = false },
            onSave = { updated ->
                configRepository.saveConfig(updated)
                config = updated
                showSettings = false
                if (updated.apiSecret.isNotBlank()) {
                    loadLinks(searchQuery)
                }
            }
        )
    }

    if (showAddDialog) {
        AddLinkDialog(
            initialUrl = draftUrl,
            initialTitle = draftTitle,
            onDismiss = { showAddDialog = false },
            onSubmit = { newLink ->
                scope.launch {
                    isLoading = true
                    apiClient.createLink(config, newLink)
                        .onSuccess { created ->
                            links = listOf(created) + links
                            showAddDialog = false
                            snackbarHostState.showSnackbar("Lien ajouté à Shaarli.")
                        }
                        .onFailure { err ->
                            snackbarHostState.showSnackbar("Échec : ${err.message}")
                        }
                    isLoading = false
                }
            }
        )
    }

    editingLink?.let { targetLink ->
        EditLinkDialog(
            link = targetLink,
            updater = linkUpdater,
            onDismiss = { editingLink = null },
            onSaved = { savedLink ->
                links = links.map { existing ->
                    if (existing.id.toLong() == savedLink.id) savedLink.toShaarliLink(existing) else existing
                }
                editingLink = null
                scope.launch {
                    snackbarHostState.showSnackbar("Entrée mise à jour.")
                }
            }
        )
    }

    deletingLink?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deletingLink = null },
            title = { Text("Supprimer l'entrée") },
            text = {
                Text("Supprimer « ${target.title.ifBlank { target.url }} » de Shaarli ?")
            },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            linkUpdater.deleteLink(target.id.toLong())
                                .onSuccess {
                                    links = links.filterNot { it.id == target.id }
                                    deletingLink = null
                                    snackbarHostState.showSnackbar("Entrée supprimée.")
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
                    onClick = { deletingLink = null }
                ) {
                    Text("Annuler")
                }
            }
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            baseUrl = config.baseUrl,
            apiSecret = config.apiSecret,
            onDismiss = { showAboutDialog = false }
        )
    }
}