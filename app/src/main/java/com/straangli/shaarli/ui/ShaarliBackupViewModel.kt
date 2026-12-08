package com.straangli.shaarli.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    fun exportJson(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        exportLinks(config = config, onContentReady = onContentReady) { links ->
            ShaarliBackup.exportToJson(links)
        }
    }

    fun exportHtml(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        exportLinks(config = config, onContentReady = onContentReady) { links ->
            ShaarliBackup.exportToNetscapeHtml(links)
        }
    }

    private fun exportLinks(
        config: ShaarliConfig,
        onContentReady: (String) -> Unit,
        formatter: (List<ShaarliLink>) -> String
    ) {
        viewModelScope.launch {
            _uiState.value = BackupUiState(
                isBusy = true,
                fetchedLinksCount = 0,
                currentPage = 0,
                statusMessage = null
            )

            val pageSize = 100
            val all = mutableListOf<ShaarliLink>()
            val seenKeys = HashSet<String>()
            var currentOffset = 0
            var pageIndex = 0

            while (pageIndex < 200) {
                val pageResult = apiClient.fetchLinks(
                    config = config,
                    query = "",
                    limit = pageSize,
                    offset = currentOffset
                )
                if (pageResult.isFailure) {
                    val err = pageResult.exceptionOrNull()
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        fetchedLinksCount = all.size,
                        currentPage = pageIndex,
                        statusMessage = "Export échoué : ${err?.message ?: "Erreur inconnue"}"
                    )
                    return@launch
                }

                val page = pageResult.getOrThrow()
                if (page.isEmpty()) break

                var newItems = 0
                for (item in page) {
                    val key = if (item.id != 0) "id:${item.id}" else "url:${item.url.trim()}|created:${item.created}"
                    if (seenKeys.add(key)) {
                        all.add(item)
                        newItems++
                    }
                }

                pageIndex++
                _uiState.value = BackupUiState(
                    isBusy = true,
                    fetchedLinksCount = all.size,
                    currentPage = pageIndex,
                    statusMessage = null
                )

                if (newItems == 0) break
                currentOffset += page.size
            }

            val exportedText = formatter(all)
            _uiState.value = BackupUiState(
                isBusy = false,
                fetchedLinksCount = all.size,
                currentPage = pageIndex,
                statusMessage = "${all.size} lien(s) récupéré(s) pour l'export."
            )
            onContentReady(exportedText)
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
