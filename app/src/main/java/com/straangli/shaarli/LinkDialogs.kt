package com.straangli.shaarli

import android.text.Html
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ShaarliConfig
import com.straangli.shaarli.data.ShaarliHttpException
import com.straangli.shaarli.ui.LinkAiSummarizer
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LinkPageMeta(
    val title: String = "",
    val description: String = ""
)

private fun normalizeDuplicateCandidate(rawUrl: String): String =
    rawUrl.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')
        .lowercase()

private fun isNoteTitlePrefix(title: String): Boolean {
    val clean = title.trim()
    return clean.startsWith("Note:", ignoreCase = true) ||
        clean.startsWith("Note :", ignoreCase = true)
}

private fun isShaarliNoteUrl(rawUrl: String, instanceUrl: String = ""): Boolean {
    val clean = rawUrl.trim().trimEnd('/').lowercase()
    if (clean.isEmpty()) return true
    if (clean.contains("/shaare/")) return true
    val cleanInstance = instanceUrl.trim().trimEnd('/').lowercase()
    return cleanInstance.isNotEmpty() && clean == cleanInstance
}

private fun isNoteEntryDraft(
    url: String,
    title: String,
    description: String,
    instanceUrl: String = ""
): Boolean {
    val cleanUrl = url.trim()
    if (cleanUrl.isNotEmpty() && !isShaarliNoteUrl(cleanUrl, instanceUrl)) return false
    return isNoteTitlePrefix(title) || description.trim().isNotEmpty()
}

private fun formatConfiguredDateTag(pattern: String): String {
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

private fun currentDateTagYyyyMmDd(): String {
    return SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}

private fun hasAnyDateTag(
    tags: List<String>,
    availableTags: List<ShaarliTagItem>,
    configuredDateTag: String
): Boolean {
    val dateRegex = Regex("""^\d{8}$""")
    val inSelected = tags.any { candidate ->
        val clean = candidate.trim().removePrefix("#")
        dateRegex.matches(clean) || clean.equals(configuredDateTag, ignoreCase = true)
    }
    if (inSelected) return true
    val today = currentDateTagYyyyMmDd()
    return availableTags.any { item ->
        val name = item.name.trim().removePrefix("#")
        name == today || name.equals(configuredDateTag, ignoreCase = true)
    }
}

private fun resolveDateTagIfNeeded(
    existingTags: List<String>,
    availableTags: List<ShaarliTagItem>,
    autoDateTagEnabled: Boolean = false,
    autoDateTagPattern: String = ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN,
    pluginAlreadyHandlesDate: Boolean = false
): List<String> {
    if (!autoDateTagEnabled || pluginAlreadyHandlesDate) {
        return existingTags
    }
    val dateTag = formatConfiguredDateTag(autoDateTagPattern)
    if (hasAnyDateTag(existingTags, availableTags, dateTag)) {
        return existingTags
    }
    return if (existingTags.none { it.equals(dateTag, ignoreCase = true) }) {
        existingTags + dateTag
    } else {
        existingTags
    }
}

private fun normalizeForTagMatch(raw: String): String {
    val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
    return decomposed.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
}

private fun extractLinkKeywords(
    url: String,
    title: String,
    description: String,
    selectedTags: List<String>,
    tagInput: String
): Set<String> {
    val tokens = mutableSetOf<String>()

    fun addWordsFrom(source: String) {
        if (source.isBlank()) return
        val clean = normalizeForTagMatch(source)
        Regex("""[a-z0-9_-]{2,}""").findAll(clean).forEach { match ->
            val word = match.value.trim('-', '_')
            if (word.length >= 2) {
                tokens.add(word)
            }
        }
    }

    val trimmedUrl = url.trim()
    if (trimmedUrl.isNotEmpty()) {
        val normalizedUrl = if (
            trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            trimmedUrl
        } else {
            "https://$trimmedUrl"
        }
        runCatching {
            val parsed = URL(normalizedUrl)
            val host = normalizeForTagMatch(parsed.host.orEmpty()).removePrefix("www.")
            if (host.isNotBlank()) {
                tokens.add(host)
                host.split('.').filter { it.length >= 2 }.forEach { part ->
                    tokens.add(part)
                }
            }
            addWordsFrom(parsed.path.orEmpty())
            addWordsFrom(parsed.query.orEmpty())
        }.onFailure {
            addWordsFrom(trimmedUrl)
        }
    }

    addWordsFrom(title)
    addWordsFrom(description)
    selectedTags.forEach { addWordsFrom(it.removePrefix("#")) }
    addWordsFrom(tagInput.removePrefix("#"))

    return tokens
}

private fun suggestTagsForLink(
    availableTags: List<ShaarliTagItem>,
    selectedTags: List<String>,
    url: String,
    title: String,
    description: String,
    tagInput: String,
    maxSuggestions: Int = 8
): List<ShaarliTagItem> {
    val selectedSet = selectedTags.map { normalizeForTagMatch(it.trim().removePrefix("#")) }.toSet()
    val candidates = availableTags
        .map { it.copy(name = it.name.trim().removePrefix("#")) }
        .filter { it.name.isNotEmpty() && normalizeForTagMatch(it.name) !in selectedSet }

    if (candidates.isEmpty()) return emptyList()

    val typedQuery = normalizeForTagMatch(tagInput.trim().removePrefix("#"))

    if (typedQuery.isNotEmpty()) {
        val prefixOrContains = candidates
            .filter { item ->
                val normName = normalizeForTagMatch(item.name)
                normName.startsWith(typedQuery) || normName.contains(typedQuery)
            }
            .sortedWith(
                compareBy<ShaarliTagItem>(
                    { normalizeForTagMatch(it.name) != typedQuery },
                    { !normalizeForTagMatch(it.name).startsWith(typedQuery) },
                    { -it.count },
                    { it.name.lowercase() }
                )
            )
            .take(maxSuggestions)
        if (prefixOrContains.isNotEmpty()) {
            return prefixOrContains
        }
    }

    val keywords = extractLinkKeywords(
        url = url,
        title = title,
        description = description,
        selectedTags = selectedTags,
        tagInput = tagInput
    )

    data class ScoredTag(val item: ShaarliTagItem, val score: Int)

    val scored = candidates.map { item ->
        val normName = normalizeForTagMatch(item.name)
        var score = 0

        for (kw in keywords) {
            if (kw.length < 2) continue
            if (normName == kw) {
                score += 90
            } else if (normName.length >= 3 && kw.contains(normName)) {
                score += 55
            } else if (kw.length >= 3 && normName.contains(kw)) {
                score += 40
            }
        }

        ScoredTag(item = item, score = score)
    }

    val matched = scored
        .filter { it.score > 0 }
        .sortedWith(
            compareByDescending<ScoredTag> { it.score }
                .thenByDescending { it.item.count }
                .thenBy { it.item.name.lowercase() }
        )
        .map { it.item }

    if (matched.size >= maxSuggestions) {
        return matched.take(maxSuggestions)
    }

    val matchedNames = matched.map { normalizeForTagMatch(it.name) }.toSet()
    val fallback = candidates
        .filter { normalizeForTagMatch(it.name) !in matchedNames }
        .sortedWith(
            compareByDescending<ShaarliTagItem> { it.count }
                .thenBy { it.name.lowercase() }
        )

    return (matched + fallback).take(maxSuggestions)
}

private fun buildTagSuggestionsWithDate(
    availableTags: List<ShaarliTagItem>,
    selectedTags: List<String>,
    url: String,
    title: String,
    description: String,
    tagInput: String,
    includeDateSuggestion: Boolean,
    autoDateTagPattern: String,
    maxSuggestions: Int = 8
): List<ShaarliTagItem> {
    val dateTag = if (autoDateTagPattern.isNotBlank()) {
        formatConfiguredDateTag(autoDateTagPattern)
    } else {
        currentDateTagYyyyMmDd()
    }
    val normDateTag = normalizeForTagMatch(dateTag)
    val selectedSet = selectedTags.map { normalizeForTagMatch(it.trim().removePrefix("#")) }.toSet()
    val typedQuery = normalizeForTagMatch(tagInput.trim().removePrefix("#"))

    val dateCandidate = if (
        includeDateSuggestion &&
        normDateTag.isNotEmpty() &&
        normDateTag !in selectedSet &&
        (typedQuery.isEmpty() || normDateTag.startsWith(typedQuery) || normDateTag.contains(typedQuery))
    ) {
        availableTags.firstOrNull { normalizeForTagMatch(it.name.trim().removePrefix("#")) == normDateTag }
            ?.copy(name = dateTag)
            ?: ShaarliTagItem(name = dateTag, count = 0)
    } else {
        null
    }

    val filteredAvailable = availableTags.filter {
        normalizeForTagMatch(it.name.trim().removePrefix("#")) != normDateTag
    }

    val baseSuggestions = suggestTagsForLink(
        availableTags = filteredAvailable,
        selectedTags = selectedTags,
        url = url,
        title = title,
        description = description,
        tagInput = tagInput,
        maxSuggestions = if (dateCandidate != null) (maxSuggestions - 1).coerceAtLeast(1) else maxSuggestions
    )

    return if (dateCandidate != null) {
        listOf(dateCandidate) + baseSuggestions.take((maxSuggestions - 1).coerceAtLeast(0))
    } else {
        baseSuggestions
    }
}

private fun mergeSummaryIntoDescription(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    val cleanExisting = existingDescription.trim()
    if (cleanSummary.isEmpty()) return existingDescription
    if (cleanExisting.isEmpty()) return cleanSummary
    if (cleanExisting.startsWith(cleanSummary)) return existingDescription
    return "$cleanSummary\n\n$existingDescription"
}

private fun appendSummaryToDialogDescription(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    val cleanExisting = existingDescription.trim()
    if (cleanSummary.isEmpty()) return existingDescription
    if (cleanExisting.isEmpty()) return cleanSummary
    if (cleanExisting.endsWith(cleanSummary)) return existingDescription
    return "$cleanExisting\n\n$cleanSummary"
}

private fun replaceDialogDescriptionWithSummary(summary: String, existingDescription: String): String {
    val cleanSummary = summary.trim()
    return if (cleanSummary.isEmpty()) existingDescription else cleanSummary
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogAiSummaryCard(
    summary: String,
    onPrepend: () -> Unit,
    onAppend: () -> Unit,
    onReplace: () -> Unit,
    onDismissSummary: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.links_ai_summary_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onDismissSummary) {
                    Text(stringResource(R.string.action_close))
                }
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TextButton(onClick = onPrepend) {
                    Text(stringResource(R.string.links_prepend_summary))
                }
                TextButton(onClick = onAppend) {
                    Text(stringResource(R.string.links_append_summary))
                }
                TextButton(onClick = onReplace) {
                    Text(stringResource(R.string.links_replace_summary))
                }
            }
        }
    }
}

suspend fun fetchLinkPageMeta(rawUrl: String): Result<LinkPageMeta> = withContext(Dispatchers.IO) {
    runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "URL vide" }
        val normalized = if (
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "Mozilla/5.0 ShaarliAndroid")
            setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
        }

        val html = try {
            val code = conn.responseCode
            require(code in 200..299) { "HTTP $code lors de la lecture de la page" }
            val stream = conn.inputStream ?: error("Flux HTML vide")
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var total = 0
                while (total < 262_144) {
                    val read = reader.read(buf, 0, minOf(buf.size, 262_144 - total))
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                    total += read
                }
                sb.toString()
            }
        } finally {
            conn.disconnect()
        }

        fun cleanHtmlText(raw: String): String = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY)
            .toString()
            .replace(Regex("""\s+"""), " ")
            .trim()

        val metaPatterns = listOf(
            Regex("""<meta[^>]+name=["']description["'][^>]+content=["']([^"']*)["'][^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+name=["']description["'][^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+property=["']og:description["'][^>]+content=["']([^"']*)["'][^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+property=["']og:description["'][^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name=["']twitter:description["'][^>]+content=["']([^"']*)["'][^>]*>""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']*)["'][^>]+name=["']twitter:description["'][^>]*>""", RegexOption.IGNORE_CASE)
        )

        var extractedDesc = ""
        for (regex in metaPatterns) {
            val match = regex.find(html)?.groupValues?.getOrNull(1).orEmpty()
            val cleaned = cleanHtmlText(match)
            if (cleaned.length >= 15) {
                extractedDesc = cleaned
                break
            }
        }

        if (extractedDesc.isBlank()) {
            val pMatch = Regex("""<p[^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(html)
                .map { cleanHtmlText(it.groupValues.getOrNull(1).orEmpty()) }
                .firstOrNull { it.length >= 25 }
            extractedDesc = pMatch.orEmpty()
        }

        val titleMatch = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
            ?.groupValues
            ?.getOrNull(1)
            .orEmpty()
        val extractedTitle = cleanHtmlText(titleMatch)

        require(extractedDesc.isNotBlank() || extractedTitle.isNotBlank()) {
            "Aucune description trouvée sur la page"
        }

        LinkPageMeta(
            title = extractedTitle,
            description = extractedDesc
        )
    }
}

private fun isAuth401Error(throwable: Throwable?): Boolean {
    var current: Throwable? = throwable
    while (current != null) {
        val msg = current.message.orEmpty().lowercase()
        if (
            "401" in msg ||
            "not authorized" in msg ||
            "non autorisé" in msg
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

private fun isOfflineError(throwable: Throwable?): Boolean {
    // Une réponse HTTP (notamment 401 ou 500) n'est pas une coupure réseau :
    // ne pas la transformer en une seconde écriture en ligne via le repli.
    if (isAuth401Error(throwable)) return false
    var current: Throwable? = throwable
    while (current != null) {
        if (current is ShaarliHttpException) return false
        current = current.cause
    }

    current = throwable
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLinkDialog(
    instanceUrl: String,
    initialUrl: String = "",
    initialTitle: String = "",
    defaultPrivate: Boolean = false,
    autoDateTagEnabled: Boolean = false,
    autoDateTagPattern: String = ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN,
    availableTags: List<ShaarliTagItem> = emptyList(),
    existingUrls: Set<String> = emptySet(),
    pluginAlreadyHandlesDate: Boolean = false,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (EditableLink) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fetchingDescriptionCd = stringResource(R.string.action_fetching_description)
    val summarizingAiCd = stringResource(R.string.links_summarizing_ai)

    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var title by rememberSaveable(initialTitle) { mutableStateOf(initialTitle) }
    var description by rememberSaveable { mutableStateOf("") }
    var tagInput by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable(initialUrl, autoDateTagEnabled, autoDateTagPattern) {
        mutableStateOf(
            resolveDateTagIfNeeded(
                existingTags = emptyList(),
                availableTags = emptyList(),
                autoDateTagEnabled = autoDateTagEnabled,
                autoDateTagPattern = autoDateTagPattern,
                pluginAlreadyHandlesDate = pluginAlreadyHandlesDate
            )
        )
    }

    LaunchedEffect(autoDateTagEnabled, autoDateTagPattern, pluginAlreadyHandlesDate) {
        if (autoDateTagEnabled && !pluginAlreadyHandlesDate) {
            val resolved = resolveDateTagIfNeeded(
                existingTags = tags,
                availableTags = emptyList(),
                autoDateTagEnabled = autoDateTagEnabled,
                autoDateTagPattern = autoDateTagPattern,
                pluginAlreadyHandlesDate = pluginAlreadyHandlesDate
            )
            if (resolved != tags) {
                tags = resolved
            }
        }
    }
    var isPrivate by rememberSaveable(defaultPrivate) { mutableStateOf(defaultPrivate) }
    var isFetchingMeta by remember { mutableStateOf(false) }
    var isGeneratingAi by remember { mutableStateOf(false) }
    var generatedAiSummary by rememberSaveable { mutableStateOf<String?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    val normalizedExistingUrls = remember(existingUrls, instanceUrl) {
        existingUrls
            .filterNot { isShaarliNoteUrl(it, instanceUrl) }
            .mapNotNull { normalizeDuplicateCandidate(it).takeIf { s -> s.isNotEmpty() } }
            .toSet()
    }
    val isLiveDuplicate = remember(url, title, description, instanceUrl, normalizedExistingUrls) {
        if (isNoteEntryDraft(url, title, description, instanceUrl)) {
            false
        } else {
            val candidate = normalizeDuplicateCandidate(url)
            candidate.isNotEmpty() && candidate in normalizedExistingUrls
        }
    }
    val canSubmitAdd = remember(url, title, description, instanceUrl, isSubmitting) {
        val cleanUrl = url.trim()
        val isNote = isNoteEntryDraft(cleanUrl, title, description, instanceUrl)
        !isSubmitting && (cleanUrl.isNotEmpty() || isNote)
    }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        modifier = Modifier.navigationBarsPadding().imePadding(),
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text(stringResource(R.string.dialog_new_link_title)) },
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
                    label = { Text(stringResource(R.string.field_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isLiveDuplicate) {
                    Text(
                        text = stringResource(R.string.links_duplicate_url_warning),
                        color = MaterialTheme.colorScheme.tertiary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        enabled = !isSubmitting && !isFetchingMeta && url.trim().isNotEmpty(),
                        onClick = {
                            isFetchingMeta = true
                            actionError = null
                            scope.launch {
                                fetchLinkPageMeta(url)
                                    .onSuccess { meta ->
                                        if (title.isBlank() && meta.title.isNotBlank()) {
                                            title = meta.title
                                        }
                                        if (meta.description.isNotBlank()) {
                                            description = meta.description
                                        } else {
                                            actionError = context.getString(R.string.error_no_description_found)
                                        }
                                    }
                                    .onFailure { err ->
                                        actionError = err.message ?: context.getString(R.string.error_fetch_metadata)
                                    }
                                isFetchingMeta = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isFetchingMeta) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 6.dp)
                                    .semantics { contentDescription = fetchingDescriptionCd },
                                strokeWidth = 2.dp
                            )
                            Text(stringResource(R.string.dialog_reading_short), maxLines = 1)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(stringResource(R.string.dialog_fetch_site), maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        enabled = !isSubmitting && !isGeneratingAi && url.trim().isNotEmpty(),
                        onClick = {
                            val hadExistingDesc = description.isNotBlank()
                            ShaarliDiagLog.diag("AI_SUMMARY_ADD_DIALOG hadDesc=$hadExistingDesc url=${url.trim()}")
                            isGeneratingAi = true
                            actionError = null
                            scope.launch {
                                LinkAiSummarizer.summarizeLink(
                                    context = context,
                                    url = url.trim(),
                                    title = title.trim(),
                                    description = description
                                ).onSuccess { generated ->
                                    if (!hadExistingDesc) {
                                        description = mergeSummaryIntoDescription(generated, description)
                                        generatedAiSummary = null
                                    } else {
                                        generatedAiSummary = generated
                                    }
                                }.onFailure { err ->
                                    actionError = err.message ?: context.getString(R.string.links_ai_summary_failed)
                                }
                                isGeneratingAi = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isGeneratingAi) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 6.dp)
                                    .semantics { contentDescription = summarizingAiCd },
                                strokeWidth = 2.dp
                            )
                            Text(stringResource(R.string.dialog_ai_loading_short), maxLines = 1)
                        } else {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(stringResource(R.string.links_ai_summary_title), maxLines = 1)
                        }
                    }
                }

                generatedAiSummary?.let { summary ->
                    DialogAiSummaryCard(
                        summary = summary,
                        onPrepend = {
                            description = mergeSummaryIntoDescription(summary, description)
                            generatedAiSummary = null
                        },
                        onAppend = {
                            description = appendSummaryToDialogDescription(summary, description)
                            generatedAiSummary = null
                        },
                        onReplace = {
                            description = replaceDialogDescriptionWithSummary(summary, description)
                            generatedAiSummary = null
                        },
                        onDismissSummary = { generatedAiSummary = null }
                    )
                }

                DescriptionNoteComposer(
                    instanceUrl = instanceUrl,
                    description = description,
                    onDescriptionChange = { description = it },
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
                        label = { Text(stringResource(R.string.field_add_tag_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.dialog_add_tag_cd)
                        )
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
                                        contentDescription = context.getString(R.string.dialog_remove_tag_cd, tag)
                                    )
                                }
                            )
                        }
                    }
                }

                val suggestions = remember(
                    availableTags,
                    tags,
                    url,
                    title,
                    description,
                    tagInput,
                    autoDateTagEnabled,
                    autoDateTagPattern
                ) {
                    buildTagSuggestionsWithDate(
                        availableTags = availableTags,
                        selectedTags = tags,
                        url = url,
                        title = title,
                        description = description,
                        tagInput = tagInput,
                        includeDateSuggestion = !autoDateTagEnabled,
                        autoDateTagPattern = autoDateTagPattern,
                        maxSuggestions = 8
                    )
                }
                if (suggestions.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.dialog_existing_tags_label),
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
                                onClick = {
                                    if (tags.none { it.equals(item.name, ignoreCase = true) }) {
                                        tags = tags + item.name
                                    }
                                    tagInput = ""
                                },
                                label = { Text("#${item.name}") }
                            )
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
                        text = stringResource(R.string.field_private_link),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }

                val displayedError = actionError ?: errorMessage
                if (!displayedError.isNullOrBlank()) {
                    Text(
                        text = displayedError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmitAdd,
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val withPending = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    val finalTags = resolveDateTagIfNeeded(
                        existingTags = withPending,
                        availableTags = availableTags,
                        autoDateTagEnabled = autoDateTagEnabled,
                        autoDateTagPattern = autoDateTagPattern,
                        pluginAlreadyHandlesDate = pluginAlreadyHandlesDate
                    )
                    val cleanUrl = url.trim()
                    val cleanTitle = title.trim()
                    val resolvedTitle = if (
                        cleanUrl.isEmpty() &&
                        description.trim().isNotEmpty() &&
                        !isNoteTitlePrefix(cleanTitle)
                    ) {
                        if (cleanTitle.isEmpty()) "Note:" else "Note: $cleanTitle"
                    } else {
                        cleanTitle
                    }
                    onSubmit(
                        EditableLink(
                            id = 0L,
                            url = cleanUrl,
                            title = resolvedTitle,
                            description = description,
                            tags = finalTags,
                            isPrivate = isPrivate,
                            instanceUrl = InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditLinkDialog(
    link: EditableLink,
    updater: LinkUpdater,
    instanceUrl: String = link.instanceUrl,
    autoDateTagEnabled: Boolean = false,
    autoDateTagPattern: String = ShaarliConfig.DEFAULT_AUTO_DATE_TAG_PATTERN,
    availableTags: List<ShaarliTagItem> = emptyList(),
    pluginAlreadyHandlesDate: Boolean = false,
    onDismiss: () -> Unit,
    onSaved: (EditableLink) -> Unit,
    onOfflineSaved: (EditableLink) -> Unit = onSaved
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fetchingDescriptionCd = stringResource(R.string.action_fetching_description)
    val summarizingAiCd = stringResource(R.string.links_summarizing_ai)

    var url by rememberSaveable(link.id) { mutableStateOf(link.url) }
    var title by rememberSaveable(link.id) { mutableStateOf(link.title) }
    var description by rememberSaveable(link.id) { mutableStateOf(link.description) }
    var tagInput by rememberSaveable(link.id) { mutableStateOf("") }
    var tags by rememberSaveable(link.id) { mutableStateOf(link.tags) }
    var isPrivate by rememberSaveable(link.id) { mutableStateOf(link.isPrivate) }
    var isSaving by remember { mutableStateOf(false) }
    var isFetchingMeta by remember { mutableStateOf(false) }
    var isGeneratingAi by remember { mutableStateOf(false) }
    var generatedAiSummary by rememberSaveable(link.id) { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }

    val effectiveInstanceUrl = remember(instanceUrl, link.instanceUrl) {
        InstanceNoteBuilder.normalizeInstanceUrl(instanceUrl.ifBlank { link.instanceUrl })
    }
    val canSubmitEdit = remember(url, title, description, effectiveInstanceUrl, isSaving) {
        val cleanUrl = url.trim()
        val isNote = isNoteEntryDraft(cleanUrl, title, description, effectiveInstanceUrl)
        !isSaving && (cleanUrl.isNotEmpty() || isNote)
    }

    fun addTagFromInput() {
        val clean = tagInput.trim().removePrefix("#")
        if (clean.isNotEmpty() && tags.none { it.equals(clean, ignoreCase = true) }) {
            tags = tags + clean
        }
        tagInput = ""
    }

    AlertDialog(
        modifier = Modifier.navigationBarsPadding().imePadding(),
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(R.string.dialog_edit_link_title)) },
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
                    label = { Text(stringResource(R.string.field_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.field_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        enabled = !isSaving && !isFetchingMeta && url.trim().isNotEmpty(),
                        onClick = {
                            isFetchingMeta = true
                            saveError = null
                            scope.launch {
                                fetchLinkPageMeta(url)
                                    .onSuccess { meta ->
                                        if (title.isBlank() && meta.title.isNotBlank()) {
                                            title = meta.title
                                        }
                                        if (meta.description.isNotBlank()) {
                                            description = meta.description
                                        } else {
                                            saveError = context.getString(R.string.error_no_description_found)
                                        }
                                    }
                                    .onFailure { err ->
                                        saveError = err.message ?: context.getString(R.string.error_fetch_metadata)
                                    }
                                isFetchingMeta = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isFetchingMeta) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 6.dp)
                                    .semantics { contentDescription = fetchingDescriptionCd },
                                strokeWidth = 2.dp
                            )
                            Text(stringResource(R.string.dialog_reading_short), maxLines = 1)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(stringResource(R.string.dialog_fetch_site), maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        enabled = !isSaving && !isGeneratingAi && url.trim().isNotEmpty(),
                        onClick = {
                            val hadExistingDesc = description.isNotBlank()
                            ShaarliDiagLog.diag("AI_SUMMARY_EDIT_DIALOG id=${link.id} hadDesc=$hadExistingDesc url=${url.trim()}")
                            isGeneratingAi = true
                            saveError = null
                            scope.launch {
                                LinkAiSummarizer.summarizeLink(
                                    context = context,
                                    url = url.trim(),
                                    title = title.trim(),
                                    description = description
                                ).onSuccess { generated ->
                                    if (!hadExistingDesc) {
                                        description = mergeSummaryIntoDescription(generated, description)
                                        generatedAiSummary = null
                                    } else {
                                        generatedAiSummary = generated
                                    }
                                }.onFailure { err ->
                                    saveError = err.message ?: context.getString(R.string.links_ai_summary_failed)
                                }
                                isGeneratingAi = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isGeneratingAi) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 6.dp)
                                    .semantics { contentDescription = summarizingAiCd },
                                strokeWidth = 2.dp
                            )
                            Text(stringResource(R.string.dialog_ai_loading_short), maxLines = 1)
                        } else {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(16.dp)
                                    .padding(end = 4.dp)
                            )
                            Text(stringResource(R.string.links_ai_summary_title), maxLines = 1)
                        }
                    }
                }

                generatedAiSummary?.let { summary ->
                    DialogAiSummaryCard(
                        summary = summary,
                        onPrepend = {
                            description = mergeSummaryIntoDescription(summary, description)
                            generatedAiSummary = null
                        },
                        onAppend = {
                            description = appendSummaryToDialogDescription(summary, description)
                            generatedAiSummary = null
                        },
                        onReplace = {
                            description = replaceDialogDescriptionWithSummary(summary, description)
                            generatedAiSummary = null
                        },
                        onDismissSummary = { generatedAiSummary = null }
                    )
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
                        label = { Text(stringResource(R.string.field_add_tag_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { addTagFromInput() },
                        enabled = tagInput.trim().removePrefix("#").isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.dialog_add_tag_cd)
                        )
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
                                        contentDescription = context.getString(R.string.dialog_remove_tag_cd, tag)
                                    )
                                }
                            )
                        }
                    }
                }

                val suggestions = remember(
                    availableTags,
                    tags,
                    url,
                    title,
                    description,
                    tagInput,
                    autoDateTagEnabled,
                    autoDateTagPattern
                ) {
                    buildTagSuggestionsWithDate(
                        availableTags = availableTags,
                        selectedTags = tags,
                        url = url,
                        title = title,
                        description = description,
                        tagInput = tagInput,
                        includeDateSuggestion = true,
                        autoDateTagPattern = autoDateTagPattern,
                        maxSuggestions = 8
                    )
                }
                if (suggestions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.dialog_existing_tags_label),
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
                                onClick = {
                                    if (tags.none { it.equals(item.name, ignoreCase = true) }) {
                                        tags = tags + item.name
                                    }
                                    tagInput = ""
                                },
                                label = { Text("#${item.name}") }
                            )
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
                        text = stringResource(R.string.field_private_link),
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
                enabled = canSubmitEdit,
                onClick = {
                    val pendingTag = tagInput.trim().removePrefix("#")
                    val withPending = if (
                        pendingTag.isNotEmpty() &&
                        tags.none { it.equals(pendingTag, ignoreCase = true) }
                    ) {
                        tags + pendingTag
                    } else {
                        tags
                    }
                    val finalTags = resolveDateTagIfNeeded(
                        existingTags = withPending,
                        availableTags = availableTags,
                        autoDateTagEnabled = autoDateTagEnabled,
                        autoDateTagPattern = autoDateTagPattern,
                        pluginAlreadyHandlesDate = pluginAlreadyHandlesDate
                    )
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
                                if (isOfflineError(err)) {
                                    ShaarliDiagLog.diag(
                                        "EDIT_LINK_OFFLINE_FALLBACK id=${updated.id} reason=${err.message.orEmpty().take(80)}"
                                    )
                                    onOfflineSaved(updated)
                                } else {
                                    saveError = err.message ?: context.getString(R.string.error_update_link)
                                }
                            }
                        isSaving = false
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
                enabled = !isSaving,
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}