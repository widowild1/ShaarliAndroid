package com.straangli.shaarli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.data.ShaarliLink
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern

enum class EntryPeriod {
    DAILY,
    WEEKLY,
    MONTHLY
}

private const val MAX_DAY_OFFSET = 6

private data class ParsedDateInfo(
    val date: Date,
    val dayKey: String,
    val weekKey: String,
    val monthKey: String
)

private fun buildParsedDateInfo(date: Date, timeZone: TimeZone = TimeZone.getDefault()): ParsedDateInfo {
    val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
    val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US).apply { this.timeZone = timeZone }
    val cal = Calendar.getInstance(timeZone).apply {
        this.time = date
        firstDayOfWeek = Calendar.MONDAY
        minimalDaysInFirstWeek = 4
    }
    val week = cal.get(Calendar.WEEK_OF_YEAR)
    val isoYear = cal.get(Calendar.YEAR)
    return ParsedDateInfo(
        date = date,
        dayKey = dayFmt.format(date),
        weekKey = "$week/$isoYear",
        monthKey = monthFmt.format(date)
    )
}

private fun parseDateFromTag(tags: List<String>, patternStr: String): Date? {
    val cleanPattern = patternStr.trim().removePrefix("#").ifEmpty { "yyyyMMdd" }
    val regexStr = cleanPattern
        .replace("yyyy", "(\\d{4})")
        .replace("MM", "(\\d{2})")
        .replace("dd", "(\\d{2})")
    val matcher = Pattern.compile("\\b$regexStr\\b").matcher(tags.joinToString(" "))
    if (!matcher.find()) return null

    val yearIdx = cleanPattern.indexOf("yyyy")
    val monthIdx = cleanPattern.indexOf("MM")
    val dayIdx = cleanPattern.indexOf("dd")

    val tokens = mutableListOf<Pair<Int, String>>()
    var groupIndex = 1
    if (yearIdx >= 0) tokens.add(yearIdx to matcher.group(groupIndex++).orEmpty())
    if (monthIdx >= 0) tokens.add(monthIdx to matcher.group(groupIndex++).orEmpty())
    if (dayIdx >= 0) tokens.add(dayIdx to matcher.group(groupIndex++).orEmpty())

    val byPos = tokens.sortedBy { it.first }.map { it.second }
    var year = 0
    var month = 1
    var day = 1
    var pos = 0
    if (yearIdx >= 0) {
        year = byPos.getOrNull(pos++)?.toIntOrNull() ?: return null
    }
    if (monthIdx >= 0) {
        month = byPos.getOrNull(pos++)?.toIntOrNull() ?: return null
    }
    if (dayIdx >= 0) {
        day = byPos.getOrNull(pos++)?.toIntOrNull() ?: return null
    }
    if (month !in 1..12 || day !in 1..31) return null

    val cal = Calendar.getInstance().apply {
        clear()
        set(Calendar.YEAR, if (year > 0) year else get(Calendar.YEAR))
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, 12)
    }
    return cal.time
}

private fun parseIsoOrFallbackDate(raw: String): Date? {
    val cleaned = raw.trim()
        .takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
        ?: return null

    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssZ",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )
    for (p in patterns) {
        val sdf = SimpleDateFormat(p, Locale.US).apply {
            if (!p.endsWith("X") && !p.endsWith("Z")) {
                timeZone = TimeZone.getDefault()
            }
        }
        val parsed = runCatching { sdf.parse(cleaned) }.getOrNull()
        if (parsed != null) return parsed
    }

    val epochSec = cleaned.toLongOrNull()
    if (epochSec != null && epochSec > 0L) {
        val millis = if (epochSec > 10_000_000_000L) epochSec else epochSec * 1_000L
        return Date(millis)
    }
    return null
}

private fun resolveEntryDateInfo(
    link: ShaarliLink,
    autoDateTagPattern: String
): ParsedDateInfo? {
    parseDateFromTag(link.tags, autoDateTagPattern)?.let { return buildParsedDateInfo(it) }
    parseIsoOrFallbackDate(link.created)?.let { return buildParsedDateInfo(it) }
    parseIsoOrFallbackDate(link.updated)?.let { return buildParsedDateInfo(it) }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodEntriesScreen(
    links: List<ShaarliLink>,
    initialPeriod: EntryPeriod = EntryPeriod.DAILY,
    autoDateTagPattern: String = "yyyyMMdd",
    isRefreshing: Boolean = false,
    thumbRefreshKey: Int = 0,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onShareLink: (ShaarliLink) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val showScrollToTop by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 2 }
    }
    val isFrench = context.resources.configuration.locales[0]?.language?.startsWith("fr", ignoreCase = true) ?: true

    var selectedPeriod by remember(initialPeriod) { mutableStateOf(initialPeriod) }
    var dayOffset by remember { mutableIntStateOf(0) }

    LaunchedEffect(selectedPeriod, dayOffset) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }

    val targetDate = remember(dayOffset) {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -dayOffset.coerceIn(0, MAX_DAY_OFFSET))
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
    }
    val targetInfo = remember(targetDate) { buildParsedDateInfo(targetDate) }

    val parsedEntries = remember(links, autoDateTagPattern) {
        links.mapNotNull { link ->
            resolveEntryDateInfo(link, autoDateTagPattern)?.let { info -> link to info }
        }
    }

    val dailyCount = remember(parsedEntries, targetInfo.dayKey) {
        parsedEntries.count { it.second.dayKey == targetInfo.dayKey }
    }
    val weeklyCount = remember(parsedEntries, targetInfo.weekKey) {
        parsedEntries.count { it.second.weekKey == targetInfo.weekKey }
    }
    val monthlyCount = remember(parsedEntries, targetInfo.monthKey) {
        parsedEntries.count { it.second.monthKey == targetInfo.monthKey }
    }

    val filteredLinks = remember(parsedEntries, selectedPeriod, targetInfo) {
        parsedEntries
            .filter { (_, info) ->
                when (selectedPeriod) {
                    EntryPeriod.DAILY -> info.dayKey == targetInfo.dayKey
                    EntryPeriod.WEEKLY -> info.weekKey == targetInfo.weekKey
                    EntryPeriod.MONTHLY -> info.monthKey == targetInfo.monthKey
                }
            }
            .sortedByDescending { it.second.date.time }
            .map { it.first }
    }

    val dayChipLabel: (Int) -> String = { offsetVal ->
        when (offsetVal) {
            0 -> if (isFrench) "Aujourd'hui" else "Today"
            1 -> if (isFrench) "Hier (-1j)" else "Yesterday (-1d)"
            else -> if (isFrench) "Il y a $offsetVal j" else "$offsetVal days ago"
        }
    }

    val periodTitle = when (selectedPeriod) {
        EntryPeriod.DAILY -> if (isFrench) {
            "Entrées du jour (${targetInfo.dayKey})"
        } else {
            "Daily entries (${targetInfo.dayKey})"
        }
        EntryPeriod.WEEKLY -> if (isFrench) {
            "Entrées de la semaine (${targetInfo.weekKey})"
        } else {
            "Weekly entries (${targetInfo.weekKey})"
        }
        EntryPeriod.MONTHLY -> if (isFrench) {
            "Entrées du mois (${targetInfo.monthKey})"
        } else {
            "Monthly entries (${targetInfo.monthKey})"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = periodTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isFrench) "Retour" else "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isFrench) "Synchroniser" else "Sync"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (showScrollToTop) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(0)
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = if (isFrench) "Haut de liste" else "Scroll to top"
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.DAILY,
                    onClick = { selectedPeriod = EntryPeriod.DAILY },
                    label = {
                        Text(
                            if (isFrench) "Jour ($dailyCount)" else "Day ($dailyCount)"
                        )
                    }
                )
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.WEEKLY,
                    onClick = { selectedPeriod = EntryPeriod.WEEKLY },
                    label = {
                        Text(
                            if (isFrench) "Semaine ($weeklyCount)" else "Week ($weeklyCount)"
                        )
                    }
                )
                FilterChip(
                    selected = selectedPeriod == EntryPeriod.MONTHLY,
                    onClick = { selectedPeriod = EntryPeriod.MONTHLY },
                    label = {
                        Text(
                            if (isFrench) "Mois ($monthlyCount)" else "Month ($monthlyCount)"
                        )
                    }
                )
            }

            if (selectedPeriod == EntryPeriod.DAILY) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (dayOffset < MAX_DAY_OFFSET) {
                                dayOffset += 1
                            }
                        },
                        enabled = dayOffset < MAX_DAY_OFFSET
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isFrench) "Jour précédent" else "Previous day")
                    }

                    Text(
                        text = "${dayChipLabel(dayOffset)} • ${targetInfo.dayKey}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    OutlinedButton(
                        onClick = {
                            if (dayOffset > 0) {
                                dayOffset -= 1
                            }
                        },
                        enabled = dayOffset > 0
                    ) {
                        Text(if (isFrench) "Jour suivant" else "Next day")
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items((0..MAX_DAY_OFFSET).toList()) { offsetItem ->
                        FilterChip(
                            selected = dayOffset == offsetItem,
                            onClick = { dayOffset = offsetItem },
                            label = { Text(dayChipLabel(offsetItem)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            if (filteredLinks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isFrench) {
                            "Aucune entrée trouvée pour cette période."
                        } else {
                            "No entries found for this period."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = filteredLinks,
                        key = { item -> if (item.id != 0) "id_${item.id}" else "url_${item.url}_${item.created}" }
                    ) { link ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = link.title.ifBlank { link.url },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = link.url,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (link.created.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = link.created,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (link.tags.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                items(link.tags) { tag ->
                                                    Surface(
                                                        shape = MaterialTheme.shapes.small,
                                                        color = MaterialTheme.colorScheme.secondaryContainer
                                                    ) {
                                                        Text(
                                                            text = "#$tag",
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    IconButton(onClick = { onShareLink(link) }) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = if (isFrench) "Partager" else "Share"
                                        )
                                    }
                                }

                                EntryThumbnail(
                                    linkUrl = link.url,
                                    description = link.description,
                                    height = 130.dp,
                                    refreshKey = thumbRefreshKey,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}