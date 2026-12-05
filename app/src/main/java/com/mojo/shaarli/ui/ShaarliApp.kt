package com.mojo.shaarli.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.mojo.shaarli.AboutDialog
import com.mojo.shaarli.EditableLink
import com.mojo.shaarli.EditLinkDialog
import com.mojo.shaarli.ShaarliRestLinkUpdater
import com.mojo.shaarli.SharedPayload
import com.mojo.shaarli.data.ConfigRepository
import com.mojo.shaarli.data.ShaarliApiClient
import com.mojo.shaarli.data.ShaarliLink
import kotlinx.coroutines.launch

@Composable
fun ShaarliApp(
    configRepository: ConfigRepository,
    incomingShare: SharedPayload?,
    onConsumeShare: () -> Unit
) {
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
    var draftUrl by remember { mutableStateOf("") }
    var draftTitle by remember { mutableStateOf("") }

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
        onOpenSettingsDialog = { showSettings = true }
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
}