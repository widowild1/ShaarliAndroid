package com.straangli.shaarli.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class LinkExportFormat {
    JSON,
    CSV
}

class ExportViewModel : ViewModel() {
    data class PendingExport(
        val links: List<ShaarliLink>,
        val format: LinkExportFormat
    )

    enum class ExportError {
        EMPTY,
        FAILURE
    }

    var pendingExport by mutableStateOf<PendingExport?>(null)
        private set
    var pickerLaunchNeeded by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<ExportError?>(null)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    private var requestGeneration = 0

    fun request(links: List<ShaarliLink>, format: LinkExportFormat) {
        if (isLoading) return
        requestGeneration += 1
        pendingExport = PendingExport(links, format)
        pickerLaunchNeeded = true
        error = null
        errorMessage = null
    }

    fun loadAndRequest(
        loader: suspend () -> List<ShaarliLink>,
        format: LinkExportFormat
    ) {
        if (isLoading) return
        val generation = ++requestGeneration
        viewModelScope.launch {
            isLoading = true
            error = null
            errorMessage = null
            try {
                val links = loader()
                if (generation != requestGeneration) return@launch
                if (links.isEmpty()) {
                    error = ExportError.EMPTY
                } else {
                    pendingExport = PendingExport(links, format)
                    pickerLaunchNeeded = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                if (generation == requestGeneration) {
                    error = ExportError.FAILURE
                    errorMessage = exception.message
                }
            } finally {
                if (generation == requestGeneration) {
                    isLoading = false
                }
            }
        }
    }

    fun markPickerLaunched() {
        pickerLaunchNeeded = false
    }

    fun clearError() {
        error = null
        errorMessage = null
    }

    fun clear() {
        requestGeneration += 1
        isLoading = false
        pendingExport = null
        pickerLaunchNeeded = false
    }
}

fun linksToJson(links: List<ShaarliLink>): String {
    val array = JSONArray()
    for (link in links) {
        array.put(
            JSONObject().apply {
                put("id", link.id)
                put("title", link.title)
                put("url", link.url)
                put("description", link.description)
                put("tags", JSONArray(link.tags))
                put("isPrivate", link.isPrivate)
                put("created", link.created)
                put("updated", link.updated)
            }
        )
    }
    return array.toString(2)
}

fun linksToCsv(links: List<ShaarliLink>): String = buildString {
    appendCsvRow(
        listOf("id", "title", "url", "description", "tags", "isPrivate", "created", "updated")
    )
    for (link in links) {
        appendCsvRow(
            listOf(
                link.id.toString(),
                link.title,
                link.url,
                link.description,
                link.tags.joinToString(","),
                link.isPrivate.toString(),
                link.created,
                link.updated
            )
        )
    }
}

fun exportFileName(format: LinkExportFormat): String = when (format) {
    LinkExportFormat.JSON -> "shaarli-links.json"
    LinkExportFormat.CSV -> "shaarli-links.csv"
}

private fun StringBuilder.appendCsvRow(values: List<String>) {
    append(values.joinToString(",") { escapeCsvField(it) })
    append("\r\n")
}

private fun escapeCsvField(value: String): String {
    if (value.none { it == ',' || it == '"' || it == '\r' || it == '\n' }) return value
    return buildString(value.length + 2) {
        append('"')
        append(value.replace("\"", "\"\""))
        append('"')
    }
}
