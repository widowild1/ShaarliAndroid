package com.straangli.shaarli

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class FetchedPageMeta(
    val title: String = "",
    val description: String = ""
)

private fun isLikelyNetworkError(throwable: Throwable?): Boolean {
    var current: Throwable? = throwable
    while (current != null) {
        if (current is IOException) return true
        val name = current.javaClass.simpleName.lowercase()
        val msg = current.message.orEmpty().lowercase()
        if (
            "socket" in name ||
            "connect" in name ||
            "timeout" in name ||
            "network" in name ||
            "host" in name ||
            "unable to resolve host" in msg ||
            "network is unreachable" in msg ||
            "failed to connect" in msg ||
            "connection refused" in msg ||
            "timed out" in msg
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

private fun decodeBasicHtmlEntities(raw: String): String {
    return raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace(Regex("""&#(\d+);""")) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 32..0x10FFFF) code.toChar().toString() else match.value
        }
        .replace(Regex("""\s+"""), " ")
        .trim()
}

private fun extractMetaContent(html: String, attrName: String, attrValue: String): String? {
    val pattern1 = Regex(
        """<meta\b[^>]*\b$attrName\s*=\s*["']${Regex.escape(attrValue)}["'][^>]*\bcontent\s*=\s*["']([^"']*)["'][^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    val pattern2 = Regex(
        """<meta\b[^>]*\bcontent\s*=\s*["']([^"']*)["'][^>]*\b$attrName\s*=\s*["']${Regex.escape(attrValue)}["'][^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    val match = pattern1.find(html) ?: pattern2.find(html) ?: return null
    val decoded = decodeBasicHtmlEntities(match.groupValues[1])
    return decoded.takeIf { it.isNotEmpty() }
}

private fun extractFirstParagraph(html: String): String? {
    val cleanedHtml = html
        .replace(
            Regex("""<(script|style|nav|header|footer|aside)\b[^>]*>.*?</\1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            " "
        )
    val pMatches = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .findAll(cleanedHtml)
    for (m in pMatches) {
        val plain = decodeBasicHtmlEntities(m.groupValues[1].replace(Regex("""<[^>]+>"""), " "))
        if (plain.length >= 40) {
            return plain.take(280)
        }
    }
    return null
}

private suspend fun fetchPageMetadata(rawUrl: String): FetchedPageMeta = withContext(Dispatchers.IO) {
    val trimmed = rawUrl.trim()
    val normalized = when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
        else -> return@withContext FetchedPageMeta()
    }

    runCatching {
        val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile; ShaarliAndroid)")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) return@withContext FetchedPageMeta()
            val html = BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(2048)
                var total = 0
                while (total < 120_000) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                    total += read
                }
                sb.toString()
            }

            val rawTitle = extractMetaContent(html, "property", "og:title")
                ?: Regex("""<title\b[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)
                    ?.groupValues
                    ?.get(1)
                    ?.let { decodeBasicHtmlEntities(it.replace(Regex("""<[^>]+>"""), " ")) }
                ?: ""

            val rawDesc = extractMetaContent(html, "name", "description")
                ?: extractMetaContent(html, "property", "og:description")
                ?: extractMetaContent(html, "name", "twitter:description")
                ?: extractFirstParagraph(html)
                ?: ""

            FetchedPageMeta(
                title = rawTitle.trim(),
                description = rawDesc.trim()
            )
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(FetchedPageMeta())
}

private fun buildFallbackDescription(
    fetchedDescription: String,
    title: String,
    url: String
): String {
    val cleanDesc = fetchedDescription.trim()
    if (cleanDesc.isNotEmpty()) return cleanDesc

    val cleanTitle = title.trim()
    if (cleanTitle.isNotEmpty() && !cleanTitle.equals(url.trim(), ignoreCase = true)) {
        return cleanTitle
    }
    return ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLinkDialog(
    instanceUrl: String,
    initialUrl: String = "",
    initialTitle: String = "",
    availableTags: List<ShaarliTagItem> = emptyList(),
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (EditableLink) -> Unit
) {
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var description by remember { mutableStateOf("") }
    var tagInput by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf<List<String>>(emptyList()) }
    var isPrivate by remember { mutableStateOf(false) }

    var userEditedTitle by remember(initialTitle) { mutableStateOf(initialTitle.isNotBlank()) }
    var userEditedDescription by remember { mutableStateOf(false) }
    var isFetchingMeta by remember { mutableStateOf(false) }

    LaunchedEffect(url) {
        val candidateUrl = url.trim()
        if (candidateUrl.length < 4 || !candidateUrl.contains(".")) {
            isFetchingMeta = false
            return@LaunchedEffect
        }
        delay(650L)
        isFetchingMeta = true
        val meta = fetchPageMetadata(candidateUrl)
        isFetchingMeta = false

        val resolvedTitle = if (!userEditedTitle && title.isBlank() && meta.title.isNotBlank()) {
            title = meta.title
            meta.title
        } else {
            title
        }

        if (!userEditedDescription && description.isBlank()) {
            val fallback = buildFallbackDescription(
                fetchedDescription = meta.description,
                title = resolvedTitle,
                url = candidateUrl
            )
            if (fallback.isNotEmpty()) {
                description = fallback
            }
        }
    }

    LaunchedEffect(title) {
        if (!userEditedDescription && description.isBlank() && !isFetchingMeta) {
            val fallback = buildFallbackDescription(
                fetchedDescription = "",
                title = title,
                url = url
            )
            if (fallback.isNotEmpty()) {
                description = fallback
            }
        }
    }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Nouveau lien") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        userEditedTitle = true
                    },
                    label = { Text("Titre") },
                    singleLine = true,
                    trailingIcon = {
                        if (isFetchingMeta) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 4.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                DescriptionNoteComposer(
                    instanceUrl = instanceUrl,
                    description = description,
                    onDescriptionChange = {
                        description = it
                        userEditedDescription = true
                    },
                    currentUrl = url,
                    onUrlChange = { url = it }
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text("Ajouter un tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Ajouter le tag")
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    tags = tags.filterNot { it.equals(tag, ignoreCase = true) }
                                },
                                label = { Text("#$tag") },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Retirer #$tag"
                                    )
                                }
                            )
                        }
                    }
                }

                if (availableTags.isNotEmpty()) {
                    val suggestions = remember(availableTags, tags) {
                        availableTags
                            .filter { item -> tags.none { it.equals(item.name, ignoreCase = true) } }
                            .take(6)
                    }
                    if (suggestions.isNotEmpty()) {
                        Text(
                            text = "Tags existants :",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            suggestions.forEach { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { tags = tags + item.name },
                                    label = { Text("#${item.name}") }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = isPrivate,
                        onCheckedChange = { isPrivate = it }
                    )
                    Text(
                        text = "Lien privé",
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting && url.trim().isNotEmpty(),
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val finalTags = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    onSubmit(
                        EditableLink(
                            id = 0L,
                            url = url.trim(),
                            title = title.trim(),
                            description = description,
                            tags = finalTags,
                            isPrivate = isPrivate,
                            instanceUrl = InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl)
                        )
                    )
                }
            ) {
                Text(if (isSubmitting) "Enregistrement..." else "Enregistrer")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSubmitting,
                onClick = onDismiss
            ) {
                Text("Annuler")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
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
    var tagInput by remember(link.id) { mutableStateOf("") }
    var tags by remember(link.id) { mutableStateOf(link.tags) }
    var isPrivate by remember(link.id) { mutableStateOf(link.isPrivate) }
    var isSaving by remember { mutableStateOf(false) }
    var isFetchingDescription by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val effectiveInstanceUrl = remember(instanceUrl, link.instanceUrl) {
        InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl.ifBlank { link.instanceUrl })
    }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Modifier le lien") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    enabled = !isSaving && !isFetchingDescription && url.trim().isNotEmpty(),
                    onClick = {
                        isFetchingDescription = true
                        saveError = null
                        scope.launch {
                            val meta = fetchPageMetadata(url.trim())
                            val resolvedTitle = title.trim().ifBlank { meta.title }
                            if (title.isBlank() && meta.title.isNotBlank()) {
                                title = meta.title
                            }
                            val resolvedDesc = buildFallbackDescription(
                                fetchedDescription = meta.description,
                                title = resolvedTitle,
                                url = url.trim()
                            )
                            if (resolvedDesc.isNotBlank()) {
                                description = resolvedDesc
                            } else {
                                saveError = "Aucune description trouvée sur la page."
                            }
                            isFetchingDescription = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isFetchingDescription) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp
                        )
                        Text("Récupération description...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp)
                        )
                        Text("Récupérer description")
                    }
                }

                DescriptionNoteComposer(
                    instanceUrl = effectiveInstanceUrl,
                    description = description,
                    onDescriptionChange = { description = it },
                    currentUrl = url,
                    onUrlChange = { url = it },
                    defaultTargetPathOrId = link.id.takeIf { it > 0L }?.toString()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text("Ajouter un tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Ajouter le tag")
                    }
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        tags.forEach { tag ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    tags = tags.filterNot { it.equals(tag, ignoreCase = true) }
                                },
                                label = { Text("#$tag") },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Retirer #$tag"
                                    )
                                }
                            )
                        }
                    }
                }

                if (availableTags.isNotEmpty()) {
                    val suggestions = remember(availableTags, tags) {
                        availableTags
                            .filter { item -> tags.none { it.equals(item.name, ignoreCase = true) } }
                            .take(6)
                    }
                    if (suggestions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Tags existants :",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            suggestions.forEach { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { tags = tags + item.name },
                                    label = { Text("#${item.name}") }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = isPrivate,
                        onCheckedChange = { isPrivate = it }
                    )
                    Text(
                        text = "Lien privé",
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                if (!saveError.isNullOrBlank()) {
                    Text(
                        text = saveError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && !isFetchingDescription && url.trim().isNotEmpty(),
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val finalTags = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    val updated = link.copy(
                        url = url.trim(),
                        title = title.trim(),
                        description = description,
                        tags = finalTags,
                        isPrivate = isPrivate,
                        instanceUrl = effectiveInstanceUrl
                    )
                    isSaving = true
                    saveError = null
                    scope.launch {
                        updater.updateLink(updated)
                            .onSuccess { saved ->
                                onSaved(saved.copy(instanceUrl = effectiveInstanceUrl))
                            }
                            .onFailure { err ->
                                if (isLikelyNetworkError(err)) {
                                    onSaved(updated)
                                } else {
                                    saveError = err.message ?: "Échec de la mise à jour"
                                }
                            }
                        isSaving = false
                    }
                }
            ) {
                Text(if (isSaving) "Enregistrement..." else "Enregistrer")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving && !isFetchingDescription,
                onClick = onDismiss
            ) {
                Text("Annuler")
            }
        }
    )
}