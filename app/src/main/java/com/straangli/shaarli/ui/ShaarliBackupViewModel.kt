package com.straangli.shaarli.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackupUiState(
    val isBusy: Boolean = false,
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

    fun exportJson(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = BackupUiState(isBusy = true, statusMessage = null)
            apiClient.exportLinksJson(config)
                .onSuccess { json ->
                    _uiState.value = BackupUiState(isBusy = false)
                    onContentReady(json)
                }
                .onFailure { err ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "Export JSON échoué : ${err.message}"
                    )
                }
        }
    }

    fun exportHtml(config: ShaarliConfig, onContentReady: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = BackupUiState(isBusy = true, statusMessage = null)
            apiClient.exportLinksHtml(config)
                .onSuccess { html ->
                    _uiState.value = BackupUiState(isBusy = false)
                    onContentReady(html)
                }
                .onFailure { err ->
                    _uiState.value = BackupUiState(
                        isBusy = false,
                        statusMessage = "Export HTML échoué : ${err.message}"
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