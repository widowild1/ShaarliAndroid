package com.straangli.shaarli.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.straangli.shaarli.data.NewShaarliLink
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class CreateLinkUiState(
    val url: String = "",
    val title: String = "",
    val description: String = "",
    val tagsText: String = "",
    val isPrivate: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val createdSuccess: Boolean = false
) {
    val canSubmit: Boolean
        get() = !isSubmitting && (url.isNotBlank() || description.isNotBlank())
}

class CreateLinkViewModel(
    private val apiClient: ShaarliApiClient = ShaarliApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateLinkUiState())
    val uiState: StateFlow<CreateLinkUiState> = _uiState.asStateFlow()

    private val dateTagFormatter: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE // AAAAMMJJ

    fun onUrlChange(value: String) {
        _uiState.value = _uiState.value.copy(url = value, errorMessage = null)
    }

    fun onTitleChange(value: String) {
        _uiState.value = _uiState.value.copy(title = value, errorMessage = null)
    }

    fun onDescriptionChange(value: String) {
        _uiState.value = _uiState.value.copy(description = value, errorMessage = null)
    }

    fun onTagsChange(value: String) {
        _uiState.value = _uiState.value.copy(tagsText = value)
    }

    fun onPrivateChange(value: Boolean) {
        _uiState.value = _uiState.value.copy(isPrivate = value)
    }

    private fun withTodayDateTag(tags: List<String>, date: LocalDate = LocalDate.now()): List<String> {
        val dateTag = date.format(dateTagFormatter)
        val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }
        return if (cleaned.any { it.equals(dateTag, ignoreCase = true) }) {
            cleaned
        } else {
            cleaned + dateTag
        }
    }

    fun submitLink(config: ShaarliConfig, onCreated: () -> Unit = {}) {
        val current = _uiState.value
        val cleanUrl = current.url.trim()
        val cleanDescription = current.description.trim()

        if (cleanUrl.isEmpty() && cleanDescription.isEmpty()) {
            _uiState.value = current.copy(
                errorMessage = "Renseignez au moins une URL ou une description."
            )
            return
        }

        val parsedTags = current.tagsText
            .split(',', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val finalTags = withTodayDateTag(parsedTags)

        viewModelScope.launch {
            _uiState.value = current.copy(isSubmitting = true, errorMessage = null)
            val newLink = NewShaarliLink(
                url = cleanUrl,
                title = current.title.trim(),
                description = cleanDescription,
                tags = finalTags,
                isPrivate = current.isPrivate
            )

            apiClient.createLink(config = config, link = newLink)
                .onSuccess {
                    _uiState.value = CreateLinkUiState(createdSuccess = true)
                    onCreated()
                }
                .onFailure { err ->
                    _uiState.value = _uiState.value.copy(
                        isSubmitting = false,
                        errorMessage = err.message ?: "Erreur lors de l'enregistrement."
                    )
                }
        }
    }
}