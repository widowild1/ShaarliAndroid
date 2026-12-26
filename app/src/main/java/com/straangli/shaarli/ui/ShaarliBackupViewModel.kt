package com.straangli.shaarli.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.straangli.shaarli.EditableLink
import com.straangli.shaarli.LinkVisibility
import com.straangli.shaarli.ShaarliRestApiV1
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliBackup
import com.straangli.shaarli.data.ShaarliConfig
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackupUiState(
    val isBusy: Boolean = false,
    val fetchedLinksCount: Int = 0,
    val currentPage: Int = 0,
    val totalLinksCount: Int? = null,
    val statusMessage: String? = null
)

class ShaarliBackupViewModel(
    private val apiClient: ShaarliApiClient = ShaarliApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(statusMessage = null)
    }

    fun setErrorMessage(message: String) {
        _uiState.value = _uiState.value.copy(isBusy = false, statusMessage = message)
    }

    fun refreshRecentLinks(
        config: ShaarliConfig,
        limit: Int = 30,
        onRefreshed: (List<ShaarliLink>) -> Unit = {}
    ) {
        val cleanBase = config.baseUrl.trim().trimEnd('/')
        val cleanSecret = config.apiSecret.trim()
        if (cleanBase.isBlank() || cleanSecret.isBlank()) {
            _uiState.value = BackupUiState(
                isBusy = false,
                statusMessage = "Rafraîchissement impossible : URL ou clé secrète API manquante."
            )
            return
        }

        val safeLimit = limit.coerceIn(1, 100)
        viewModelScope.launch {
            _uiState.value = BackupUiState(
                isBusy = true,
                fetchedLinksCount = 0,
                currentPage = 1,
                totalLinksCount = safeLimit,
                statusMessage = null
            )

            val restApi = ShaarliRestApiV1(
                baseUrl = cleanBase,
                apiSecret = cleanSecret
            )

            restApi.fetchLinks(
                offset = 0,
                limit = safeLimit,
                searchTerm = "",
                searchTags = emptyList(),
                visibility = LinkVisibility.ALL
            ).onSuccess { page ->
                val domainLinks = page.items.mapIndexed { idx, item ->
                    item.toBackupLink(idx)
                }
                _uiState.value = BackupUiState(
                    isBusy = false,
                    fetchedLinksCount = domainLinks.size,
                    currentPage = 1,
                    totalLinksCount = page.totalCount ?: domainLinks.size,
                    statusMessage = "${domainLinks.size} dernière(s) entrée(s) synchronisée(s)."
                )
                onRefreshed(domainLinks)
            }.onFailure { err ->
                _uiState.value = BackupUiState(
                    isBusy = false,
                    fetchedLinksCount = 0,
                    currentPage = 0,
                    totalLinksCount = null,
                    statusMessage = "Rafraîchissement échoué : ${err.message ?: "Erreur inconnue"}"
                )
            }
        }
    }

    fun exportJson(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        exportLinksViaRestApi(config = config, onContentReady = onContentReady) { links ->
            ShaarliBackup.exportToJson(links)
        }
    }

    fun exportHtml(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        exportLinksViaRestApi(config = config, onContentReady = onContentReady) { links ->
            ShaarliBackup.exportToNetscapeHtml(links)
        }
    }

    fun exportRss(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        val cleanBase = config.baseUrl.trim().trimEnd('/')
        exportLinksViaRestApi(config = config, onContentReady = onContentReady) { links ->
            ShaarliBackup.exportToRss(
                links = links,
                channelTitle = "Shaarli Bookmarks",
                channelLink = cleanBase,
                channelDescription = "Export RSS sans doublon depuis $cleanBase"
            )
        }
    }

    private fun EditableLink.toBackupLink(fallbackIndex: Int): ShaarliLink = ShaarliLink(
        id = id.toInt().takeIf { it != 0 } ?: (fallbackIndex + 1),
        title = title.ifBlank { url },
        url = url,
        description = description,
        tags = tags,
        isPrivate = isPrivate,
        created = created,
        updated = updated,
        shorturl = shorturl,
        localId = localId
    )

    private fun exportLinksViaRestApi(
        config: ShaarliConfig,
        onContentReady: (String) -> Unit,
        formatter: (List<ShaarliLink>) -> String
    ) {
        val cleanBase = config.baseUrl.trim().trimEnd('/')
        val cleanSecret = config.apiSecret.trim()
        if (cleanBase.isBlank() || cleanSecret.isBlank()) {
            _uiState.value = BackupUiState(
                isBusy = false,
                statusMessage = "Export impossible : URL ou clé secrète API manquante."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = BackupUiState(
                isBusy = true,
                fetchedLinksCount = 0,
                currentPage = 0,
                totalLinksCount = null,
                statusMessage = null
            )

            val restApi = ShaarliRestApiV1(
                baseUrl = cleanBase,
                apiSecret = cleanSecret
            )

            val totalFromInfo = restApi.fetchInfo().getOrNull()?.let { info ->
                info.globalCounter ?: info.privateCounter
            }

            restApi.fetchAllLinks(
                pageSize = 100,
                visibility = LinkVisibility.ALL,
                onPageLoaded = { fetchedCount, pageNumber, pageTotal ->
                    _uiState.value = BackupUiState(
                        isBusy = true,
                        fetchedLinksCount = fetchedCount,
                        currentPage = pageNumber,
                        totalLinksCount = pageTotal ?: totalFromInfo,
                        statusMessage = null
                    )
                }
            ).onSuccess { editableItems ->
                val domainLinks = editableItems.mapIndexed { idx, item ->
                    item.toBackupLink(idx)
                }
                val exportedText = formatter(domainLinks)
                _uiState.value = BackupUiState(
                    isBusy = false,
                    fetchedLinksCount = domainLinks.size,
                    currentPage = _uiState.value.currentPage,
                    totalLinksCount = totalFromInfo ?: domainLinks.size,
                    statusMessage = "${domainLinks.size} lien(s) exporté(s) depuis l'API."
                )
                onContentReady(exportedText)
            }.onFailure { err ->
                _uiState.value = BackupUiState(
                    isBusy = false,
                    fetchedLinksCount = _uiState.value.fetchedLinksCount,
                    currentPage = _uiState.value.currentPage,
                    totalLinksCount = totalFromInfo,
                    statusMessage = "Export échoué : ${err.message ?: "Erreur inconnue"}"
                )
            }
        }
    }

    fun importJson(config: ShaarliConfig, jsonText: String, onImported: () -> Unit = {}) {
        viewModelScope.launch {
            _uiState.value = BackupUiState(isBusy = true, statusMessage = null)
            apiClient.importLinksJson(config, jsonText)
                .onSuccess { count ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "$count entrée(s) JSON importée(s)."
                    )
                    onImported()
                }
                .onFailure { err ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "Import JSON échoué : ${err.message}"
                    )
                }
        }
    }

    fun importHtml(config: ShaarliConfig, htmlText: String, onImported: () -> Unit = {}) {
        viewModelScope.launch {
            _uiState.value = BackupUiState(isBusy = true, statusMessage = null)
            apiClient.importLinksHtml(config, htmlText)
                .onSuccess { count ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "$count entrée(s) HTML importée(s)."
                    )
                    onImported()
                }
                .onFailure { err ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "Import HTML échoué : ${err.message}"
                    )
                }
        }
    }
}