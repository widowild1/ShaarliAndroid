package com.straangli.shaarli.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.straangli.shaarli.data.NewShaarliLink
import com.straangli.shaarli.data.ShaarliApiClient
import com.straangli.shaarli.data.ShaarliConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

private fun formatAutoDateTag(pattern: String): String {
    val cleanPattern = pattern.trim().removePrefix("#").ifEmpty { ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN }
    val formatted = runCatching {
        SimpleDateFormat(cleanPattern, Locale.US).format(Date()).trim().removePrefix("#")
    }.getOrElse {
        SimpleDateFormat(ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN, Locale.US).format(Date())
    }
    return formatted.ifEmpty {
        SimpleDateFormat(ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN, Locale.US).format(Date())
    }
}

class CreateLinkViewModel(
    private val apiClient: ShaarliApiClient = ShaarliApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateLinkUiState())
    val uiState: StateFlow<CreateLinkUiState> = _uiState.asStateFlow()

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
            .split(',', ';', ' ')
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

        val finalTags = if (config.autoDateTagEnabled) {
            val configuredTag = formatAutoDateTag(config.autoDateTagPattern)
            val dateRegex = Regex("""^\d{8}$""")
            val hasExistingDateTag = parsedTags.any { candidate ->
                dateRegex.matches(candidate) || candidate.equals(configuredTag, ignoreCase = true)
            }
            if (!hasExistingDateTag) {
                parsedTags + configuredTag
            } else {
                parsedTags
            }
        } else {
            parsedTags
        }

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