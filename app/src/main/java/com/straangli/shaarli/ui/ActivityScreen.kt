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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.straangli.shaarli.ShaarliActionItem
import com.straangli.shaarli.ShaarliInstanceInfo
import com.straangli.shaarli.ShaarliRestApiV1
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(
    api: ShaarliRestApiV1,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val pageSize = 30
    var instanceInfo by remember { mutableStateOf<ShaarliInstanceInfo?>(null) }
    var actions by remember { mutableStateOf<List<ShaarliActionItem>>(emptyList()) }
    var actionsUnsupported by remember { mutableStateOf(false) }
    var offset by remember { mutableIntStateOf(0) }
    var hasMoreActions by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun refreshAll() {
        scope.launch {
            isLoading = true
            errorMessage = null
            offset = 0

            api.fetchInfo()
                .onSuccess { info -> instanceInfo = info }
                .onFailure { err ->
                    errorMessage = err.message ?: "Erreur lors de la lecture de /info"
                }

            if (!actionsUnsupported) {
                api.fetchActions(offset = 0, limit = pageSize)
                    .onSuccess { fetched ->
                        actions = fetched
                        hasMoreActions = fetched.size >= pageSize
                    }
                    .onFailure { err ->
                        val msg = err.message.orEmpty()
                        if (msg.contains("404")) {
                            actionsUnsupported = true
                            actions = emptyList()
                            hasMoreActions = false
                        } else {
                            val displayMsg = msg.ifBlank { "Erreur lors de la lecture de /actions" }
                            errorMessage = if (errorMessage != null) {
                                "$errorMessage — $displayMsg"
                            } else {
                                displayMsg
                            }
                        }
                    }
            }

            isLoading = false
        }
    }

    fun loadMoreActions() {
        if (isLoadingMore || !hasMoreActions || actionsUnsupported) return
        scope.launch {
            isLoadingMore = true
            val nextOffset = offset + pageSize
            api.fetchActions(offset = nextOffset, limit = pageSize)
                .onSuccess { fetched ->
                    offset = nextOffset
                    actions = actions + fetched
                    hasMoreActions = fetched.size >= pageSize
                }
                .onFailure { err ->
                    val msg = err.message.orEmpty()
                    if (msg.contains("404")) {
                        actionsUnsupported = true
                        hasMoreActions = false
                    } else {
                        snackbarHostState.showSnackbar("Échec chargement suite : ${err.message}")
                    }
                }
            isLoadingMore = false
        }
    }

    LaunchedEffect(api) {
        refreshAll()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Activité & Instance", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { refreshAll() },
                        enabled = !isLoading && !isLoadingMore
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualiser")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            InstanceCountersCard(
                info = instanceInfo,
                isLoading = isLoading && instanceInfo == null
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp)
            ) {
                Text(
                    text = "Journal des actions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (actionsUnsupported) {
                        "Non disponible"
                    } else {
                        "${actions.size} entrée(s)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isLoading && actions.isEmpty() && !actionsUnsupported) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    CircularProgressIndicator()
                }
            } else if (actionsUnsupported) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = "Le journal d'actions n'est pas exposé par l'API v1 de cette instance Shaarli.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (actions.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text("Aucune action récente enregistrée.")
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = actions.mapIndexed { index, item -> index to item },
                        key = { (index, item) -> "$index-${item.type}-${item.datetime}-${item.target}" }
                    ) { (_, item) ->
                        ActionEventCard(item = item)
                    }

                    if (hasMoreActions) {
                        item(key = "load-more-actions") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = !isLoadingMore && !isLoading,
                                    onClick = { loadMoreActions() }
                                ) {
                                    Text(if (isLoadingMore) "Chargement..." else "Charger plus d'actions")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstanceCountersCard(
    info: ShaarliInstanceInfo?,
    isLoading: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = info?.title?.takeIf { it.isNotBlank() } ?: "Instance Shaarli",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (info != null) {
                    AssistChip(
                        onClick = {},
                        label = { Text("v${info.version}") }
                    )
                }
            }

            if (isLoading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator()
                }
            } else if (info != null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CounterBlock(
                        label = "Liens publics / globaux",
                        value = info.globalCounter?.toString() ?: "—",
                        modifier = Modifier.weight(1f)
                    )
                    CounterBlock(
                        label = "Liens privés",
                        value = info.privateCounter?.toString() ?: "—",
                        modifier = Modifier.weight(1f)
                    )
                }
                info.timezone?.let { tz ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Fuseau horaire : $tz",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CounterBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ActionEventCard(item: ShaarliActionItem) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                AssistChip(
                    onClick = {},
                    label = { Text(item.type.ifBlank { "ACTION" }) }
                )
                if (item.datetime.isNotBlank()) {
                    Text(
                        text = item.datetime,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (item.target.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.target,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}