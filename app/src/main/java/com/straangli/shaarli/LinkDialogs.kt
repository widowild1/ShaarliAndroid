package com.straangli.shaarli

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LinkPageMeta(
    val title: String = "",
    val description: String = ""
)

suspend fun fetchLinkPageMeta(rawUrl: String): Result<LinkPageMeta> = withContext(Dispatchers.IO) {
    runCatching {
        val cleanUrl = rawUrl.trim()
        require(cleanUrl.isNotEmpty())
        val normalizedUrl = if (cleanUrl.startsWith("http://", ignoreCase = true) ||
            cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            "https://$cleanUrl"
        } else {
            cleanUrl
        }

        val connection = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; ShaarliAndroid)")
            setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
        }

        val html = try {
            val code = connection.responseCode
            require(code in 200..299)
            val stream = connection.inputStream
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                val buffer = StringBuilder()
                val chars = CharArray(4096)
                var totalRead = 0
                val maxChars = 250_000
                while (totalRead < maxChars) {
                    val read = reader.read(chars, 0, minOf(chars.size, maxChars - totalRead))
                    if (read <= 0) break
                    buffer.append(chars, 0, read)
                    totalRead += read
                }
                buffer.toString()
            }
        } finally {
            connection.disconnect()
        }

        val titleMatch = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        val extractedTitle = decodeHtmlEntities(titleMatch?.groupValues?.getOrNull(1).orEmpty())
            .replace(Regex("""\s+"""), " ")
            .trim()

        val metaDescription = extractMetaDescription(html)
        val fallbackDescription = if (metaDescription.isNotBlank()) {
            metaDescription
        } else {
            extractFallbackBodySnippet(html)
        }

        LinkPageMeta(
            title = extractedTitle,
            description = fallbackDescription
        )
    }
}

private fun extractMetaDescription(html: String): String {
    val metaTags = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html)
    for (match in metaTags) {
        val tag = match.value
        val nameAttr = Regex("""(?:name|property)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(tag)?.groupValues?.getOrNull(1)?.trim()?.lowercase()
        if (nameAttr == "description" || nameAttr == "og:description" || nameAttr == "twitter:description") {
            val content = Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
                .find(tag)?.groupValues?.getOrNull(1).orEmpty()
            val cleaned = decodeHtmlEntities(content).replace(Regex("""\s+"""), " ").trim()
            if (cleaned.isNotEmpty()) {
                return cleaned
            }
        }
    }
    return ""
}

private fun extractFallbackBodySnippet(html: String): String {
    val withoutScripts = html
        .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("""<noscript\b[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("""<[^>]+>"""), " ")
    val cleaned = decodeHtmlEntities(withoutScripts)
        .replace(Regex("""\s+"""), " ")
        .trim()
    return if (cleaned.length > 280) {
        cleaned.take(280).substringBeforeLast(' ').trim() + "..."
    } else {
        cleaned
    }
}

private fun decodeHtmlEntities(raw: String): String {
    return raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")
}

private fun normalizeTagsList(rawTags: List<String>): List<String> {
    val seen = linkedSetOf<String>()
    for (item in rawTags) {
        val cleaned = item.trim().removePrefix("#").trim()
        if (cleaned.isNotEmpty() && seen.none { it.equals(cleaned, ignoreCase = true) }) {
            seen.add(cleaned)
        }
    }
    return seen.toList()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkEditorBody(
    url: String,
    onUrlChange: (String) -> Unit,
    title: String,
    onTitleChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    tags: List<String>,
    onTagsChange: (List<String>) -> Unit,
    availableTags: List<ShaarliTagItem>,
    isPrivate: Boolean,
    onPrivateChange: (Boolean) -> Unit,
    isFetchingMeta: Boolean,
    onFetchMeta: () -> Unit,
    enabled: Boolean
) {
    val context = LocalContext.current
    var tagInput by remember { mutableStateOf("") }

    fun addTagFromInput(raw: String) {
        val parts = raw.split(',', ';', ' ')
        val merged = normalizeTagsList(tags + parts)
        onTagsChange(merged)
        tagInput = ""
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.field_url_label)) },
            placeholder = { Text(stringResource(R.string.field_url_placeholder)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next
            ),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.field_title_label)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text(stringResource(R.string.field_description_label)) },
            minLines = 3,
            maxLines = 6,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedButton(
            onClick = onFetchMeta,
            enabled = enabled && !isFetchingMeta && url.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isFetchingMeta) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(16.dp)
                        .padding(end = 8.dp),
                    strokeWidth = 2.dp
                )
                Text(stringResource(R.string.action_fetching_description))
            } else {
                Text(stringResource(R.string.action_fetch_description))
            }
        }

        OutlinedTextField(
            value = tagInput,
            onValueChange = { tagInput = it },
            label = { Text(stringResource(R.string.field_add_tag_label)) },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = { addTagFromInput(tagInput) }
            ),
            trailingIcon = {
                IconButton(
                    enabled = enabled && tagInput.isNotBlank(),
                    onClick = { addTagFromInput(tagInput) }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.field_add_tag_label)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                tags.forEach { tag ->
                    val removeCd = context.getString(R.string.field_remove_tag_cd, tag)
                    InputChip(
                        selected = true,
                        onClick = {
                            if (enabled) {
                                onTagsChange(tags.filterNot { it.equals(tag, ignoreCase = true) })
                            }
                        },
                        label = { Text(tag) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = removeCd,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }

        val suggestedTags = remember(availableTags, tags) {
            availableTags
                .map { it.name.trim() }
                .filter { candidate ->
                    candidate.isNotEmpty() && tags.none { it.equals(candidate, ignoreCase = true) }
                }
                .take(8)
        }
        if (suggestedTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                suggestedTags.forEach { suggestion ->
                    FilterChip(
                        selected = false,
                        enabled = enabled,
                        onClick = {
                            onTagsChange(normalizeTagsList(tags + suggestion))
                        },
                        label = { Text(suggestion) }
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onPrivateChange(!isPrivate) }
                .padding(vertical = 2.dp)
        ) {
            Checkbox(
                checked = isPrivate,
                enabled = enabled,
                onCheckedChange = onPrivateChange
            )
            Text(
                text = stringResource(R.string.field_private_link),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun AddLinkDialog(
    instanceUrl: String = "",
    initialUrl: String = "",
    initialTitle: String = "",
    availableTags: List<ShaarliTagItem> = emptyList(),
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (EditableLink) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var isPrivate by remember { mutableStateOf(false) }
    var isFetchingMeta by remember { mutableStateOf(false) }
    var localError by remember(errorMessage) { mutableStateOf(errorMessage) }

    val urlRequiredMsg = stringResource(R.string.error_url_required)
    val noDescriptionMsg = stringResource(R.string.error_no_description_found)
    val fetchFailedMsg = stringResource(R.string.error_fetch_metadata)

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(R.string.dialog_new_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkEditorBody(
                    url = url,
                    onUrlChange = {
                        url = it
                        localError = null
                    },
                    title = title,
                    onTitleChange = { title = it },
                    description = description,
                    onDescriptionChange = { description = it },
                    tags = tags,
                    onTagsChange = { tags = it },
                    availableTags = availableTags,
                    isPrivate = isPrivate,
                    onPrivateChange = { isPrivate = it },
                    isFetchingMeta = isFetchingMeta,
                    onFetchMeta = {
                        scope.launch {
                            isFetchingMeta = true
                            localError = null
                            fetchLinkPageMeta(url)
                                .onSuccess { meta ->
                                    if (title.isBlank() && meta.title.isNotBlank()) {
                                        title = meta.title
                                    }
                                    if (meta.description.isNotBlank()) {
                                        description = meta.description
                                    } else {
                                        localError = noDescriptionMsg
                                    }
                                }
                                .onFailure { err ->
                                    localError = err.message?.takeIf { it.isNotBlank() } ?: fetchFailedMsg
                                }
                            isFetchingMeta = false
                        }
                    },
                    enabled = !isSubmitting
                )
                localError?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSubmitting && !isFetchingMeta,
                onClick = {
                    val cleanUrl = url.trim()
                    if (cleanUrl.isEmpty()) {
                        localError = context.getString(R.string.error_url_required).ifBlank { urlRequiredMsg }
                        return@TextButton
                    }
                    onSubmit(
                        EditableLink(
                            id = 0L,
                            url = cleanUrl,
                            title = title.trim(),
                            description = description.trim(),
                            tags = normalizeTagsList(tags),
                            isPrivate = isPrivate,
                            instanceUrl = instanceUrl
                        )
                    )
                }
            ) {
                Text(
                    if (isSubmitting) {
                        stringResource(R.string.action_saving)
                    } else {
                        stringResource(R.string.action_save)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun EditLinkDialog(
    link: EditableLink,
    updater: LinkUpdater,
    instanceUrl: String = link.instanceUrl,
    availableTags: List<ShaarliTagItem> = emptyList(),
    onDismiss: () -> Unit,
    onSaved: (EditableLink) -> Unit
) {
    val scope = rememberCoroutineScope()
    var url by remember(link.id) { mutableStateOf(link.url) }
    var title by remember(link.id) { mutableStateOf(link.title) }
    var description by remember(link.id) { mutableStateOf(link.description) }
    var tags by remember(link.id) { mutableStateOf(normalizeTagsList(link.tags)) }
    var isPrivate by remember(link.id) { mutableStateOf(link.isPrivate) }
    var isSaving by remember { mutableStateOf(false) }
    var isFetchingMeta by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val urlRequiredMsg = stringResource(R.string.error_url_required)
    val noDescriptionMsg = stringResource(R.string.error_no_description_found)
    val fetchFailedMsg = stringResource(R.string.error_fetch_metadata)
    val updateFailedMsg = stringResource(R.string.error_update_link)

    val busy = isSaving || isFetchingMeta

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.dialog_edit_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkEditorBody(
                    url = url,
                    onUrlChange = {
                        url = it
                        errorText = null
                    },
                    title = title,
                    onTitleChange = { title = it },
                    description = description,
                    onDescriptionChange = { description = it },
                    tags = tags,
                    onTagsChange = { tags = it },
                    availableTags = availableTags,
                    isPrivate = isPrivate,
                    onPrivateChange = { isPrivate = it },
                    isFetchingMeta = isFetchingMeta,
                    onFetchMeta = {
                        scope.launch {
                            isFetchingMeta = true
                            errorText = null
                            fetchLinkPageMeta(url)
                                .onSuccess { meta ->
                                    if (title.isBlank() && meta.title.isNotBlank()) {
                                        title = meta.title
                                    }
                                    if (meta.description.isNotBlank()) {
                                        description = meta.description
                                    } else {
                                        errorText = noDescriptionMsg
                                    }
                                }
                                .onFailure { err ->
                                    errorText = err.message?.takeIf { it.isNotBlank() } ?: fetchFailedMsg
                                }
                            isFetchingMeta = false
                        }
                    },
                    enabled = !busy
                )
                errorText?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val cleanUrl = url.trim()
                    if (cleanUrl.isEmpty()) {
                        errorText = urlRequiredMsg
                        return@TextButton
                    }
                    val updated = link.copy(
                        url = cleanUrl,
                        title = title.trim(),
                        description = description.trim(),
                        tags = normalizeTagsList(tags),
                        isPrivate = isPrivate,
                        instanceUrl = instanceUrl.ifBlank { link.instanceUrl }
                    )
                    scope.launch {
                        isSaving = true
                        errorText = null
                        updater.updateLink(updated)
                            .onSuccess { saved ->
                                isSaving = false
                                onSaved(saved)
                            }
                            .onFailure { err ->
                                isSaving = false
                                errorText = err.message?.takeIf { it.isNotBlank() } ?: updateFailedMsg
                            }
                    }
                }
            ) {
                Text(
                    if (isSaving) {
                        stringResource(R.string.action_saving)
                    } else {
                        stringResource(R.string.action_save)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !busy,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}