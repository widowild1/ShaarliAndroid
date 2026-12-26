package com.straangli.shaarli.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.straangli.shaarli.ShaarliDiagLog
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

enum class PendingActionType {
    ADD,
    EDIT,
    DELETE
}

data class PendingLinkOperation(
    val opId: String,
    val type: PendingActionType,
    val link: ShaarliLink,
    val createdAtMs: Long = System.currentTimeMillis(),
    /** Incrémenté à chaque coalescence ; persisté pour détecter les modifications concurrentes. */
    val revision: Long = 1L,
    /** Instance normalisée ; null représente une opération héritée sans instance. */
    val instanceUrl: String? = null
)

fun ShaarliLink.toNewShaarliLink(): NewShaarliLink = NewShaarliLink(
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate
)

internal fun samePendingLinkIdentity(a: ShaarliLink, b: ShaarliLink): Boolean =
    linksHaveSameIdentity(a, b)

/** Normalise l'identité d'une instance sans dépendre du réseau ou d'Android. */
internal fun normalizeInstanceUrl(instanceUrl: String): String {
    val raw = instanceUrl.trim()
    if (raw.isEmpty()) return ""
    val withScheme = if (raw.contains("://")) raw else "https://$raw"
    return try {
        val uri = URI(withScheme)
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return raw.trimEnd('/')
        val host = uri.host?.lowercase(Locale.ROOT) ?: return raw.trimEnd('/')
        val port = when {
            scheme == "http" && uri.port == 80 -> -1
            scheme == "https" && uri.port == 443 -> -1
            else -> uri.port
        }
        val path = uri.rawPath.orEmpty().trimEnd('/')
        buildString {
            append(scheme).append("://").append(host)
            if (port >= 0) append(':').append(port)
            append(path)
        }
    } catch (_: Exception) {
        raw.trimEnd('/')
    }
}

/** Clé stable et sans chemin pour isoler les fichiers de chaque instance. */
internal fun instanceStorageSuffix(instanceUrl: String): String {
    val normalized = normalizeInstanceUrl(instanceUrl)
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(normalized.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    return (if (normalized.isEmpty()) "default" else "instance") + "-" + digest
}

/**
 * Coalesce les opérations sur un même lien sans changer leur position ni leur identifiant.
 * La dernière intention est conservée, sauf ADD+EDIT qui reste un ADD et ADD+DELETE qui
 * annule complètement l'opération encore non synchronisée.
 */
internal fun coalescePendingOperation(
    queue: List<PendingLinkOperation>,
    type: PendingActionType,
    link: ShaarliLink,
    opId: String,
    createdAtMs: Long = System.currentTimeMillis(),
    instanceUrl: String? = null
): List<PendingLinkOperation> {
    val normalizedInstance = instanceUrl?.let(::normalizeInstanceUrl)
    val matchingIndices = queue.indices.filter { index ->
        val operation = queue[index]
        samePendingLinkIdentity(operation.link, link) &&
            (normalizedInstance == null || operation.instanceUrl?.let(::normalizeInstanceUrl) == normalizedInstance)
    }
    if (matchingIndices.isEmpty()) {
        return queue + PendingLinkOperation(
            opId = opId,
            type = type,
            link = link,
            createdAtMs = createdAtMs,
            revision = 1L,
            instanceUrl = normalizedInstance
        )
    }

    val matching = matchingIndices.map { queue[it] }
    val firstIndex = matchingIndices.first()
    val base = matching.first()
    val highestRevision = matching.maxOf { it.revision.coerceAtLeast(1L) }
    val nextRevision = if (highestRevision == Long.MAX_VALUE) Long.MAX_VALUE else highestRevision + 1L
    val matchingSet = matchingIndices.toSet()
    val withoutMatching = queue.filterIndexed { index, _ -> index !in matchingSet }.toMutableList()

    // Un ajout local puis une suppression ne doit produire aucune requête serveur.
    if (type == PendingActionType.DELETE && matching.any { it.type == PendingActionType.ADD }) {
        return withoutMatching
    }

    val reducedType = if (type == PendingActionType.EDIT &&
        matching.any { it.type == PendingActionType.ADD }
    ) {
        PendingActionType.ADD
    } else {
        type
    }
    val reduced = base.copy(
        type = reducedType,
        link = link,
        revision = nextRevision,
        instanceUrl = normalizedInstance ?: base.instanceUrl
    )
    withoutMatching.add(firstIndex.coerceAtMost(withoutMatching.size), reduced)
    return withoutMatching
}

/**
 * Applique le résultat d'un flush uniquement si l'opération n'a pas été modifiée depuis
 * le snapshot. Les opérations concurrentes, même avec un autre opId, restent dans la file.
 */
internal fun reconcileFlushedOperation(
    currentQueue: List<PendingLinkOperation>,
    snapshot: PendingLinkOperation,
    completed: Boolean
): List<PendingLinkOperation> {
    val index = currentQueue.indexOfFirst { it.opId == snapshot.opId }
    if (index < 0) return currentQueue
    val current = currentQueue[index]
    if (current.instanceUrl != snapshot.instanceUrl ||
        current.revision != snapshot.revision || current.type != snapshot.type || current.link != snapshot.link
    ) {
        return currentQueue
    }
    return if (completed) currentQueue.filterIndexed { itemIndex, _ -> itemIndex != index } else currentQueue
}

/**
 * Supprime uniquement les snapshots qui ont réellement été envoyés en ligne.
 * Une coalescence pendant l'appel réseau change la revision et donc préserve l'édition récente.
 */
internal fun reconcileDirectlySyncedOperations(
    currentQueue: List<PendingLinkOperation>,
    original: ShaarliLink,
    instanceUrl: String? = null,
    snapshots: List<PendingLinkOperation>
): List<PendingLinkOperation> {
    val normalizedInstance = instanceUrl?.let(::normalizeInstanceUrl)
    val eligibleSnapshots = snapshots.filter { snapshot ->
        snapshot.link == original &&
            (normalizedInstance == null || snapshot.instanceUrl?.let(::normalizeInstanceUrl) == normalizedInstance)
    }
    return eligibleSnapshots.fold(currentQueue) { queue, snapshot ->
        reconcileFlushedOperation(queue, snapshot, completed = true)
    }
}

internal data class DirectlySyncedState(
    val links: List<ShaarliLink>,
    val queue: List<PendingLinkOperation>
)

/**
 * Applique une édition déjà confirmée par le serveur aux deux états locaux.
 * Une opération différente encore en file représente une modification concurrente
 * et est conservée avec sa version locale.
 */
internal fun applyDirectlySyncedLinkState(
    currentLinks: List<ShaarliLink>,
    currentQueue: List<PendingLinkOperation>,
    original: ShaarliLink,
    synced: ShaarliLink,
    instanceUrl: String? = null
): DirectlySyncedState {
    val normalizedInstance = instanceUrl?.let(::normalizeInstanceUrl)
    val instanceOperations = currentQueue.filter { operation ->
        operation.instanceUrl?.let(::normalizeInstanceUrl) == normalizedInstance &&
            (samePendingLinkIdentity(operation.link, original) || samePendingLinkIdentity(operation.link, synced))
    }
    val hasConcurrentPendingEdit = instanceOperations.any { operation ->
        operation.link != original && operation.link != synced
    }
    if (hasConcurrentPendingEdit) {
        return DirectlySyncedState(currentLinks, currentQueue)
    }

    val matchIndex = currentLinks.indexOfFirst { cached ->
        cached == original || samePendingLinkIdentity(cached, original) || samePendingLinkIdentity(cached, synced)
    }
    val updatedLinks = if (matchIndex < 0) {
        listOf(synced) + currentLinks
    } else {
        currentLinks.mapIndexed { index, cached ->
            if (index == matchIndex) synced else cached
        }
    }
    val confirmedSnapshots = instanceOperations.filter { operation ->
        operation.link == original || operation.link == synced
    }
    val updatedQueue = confirmedSnapshots.fold(currentQueue) { queue, snapshot ->
        reconcileFlushedOperation(queue, snapshot, completed = true)
    }
    return DirectlySyncedState(updatedLinks, updatedQueue)
}

private val httpPrefixStatusRegex = Regex("(?i)\\bHTTP\\s*[:=#-]?\\s*(\\d{3})\\b")
private val httpNumberStatusRegex = Regex("""\b([45]\d{2})\b""")

private fun statusFromMessage(message: String?): Int? {
    if (message.isNullOrBlank()) return null
    val prefixed = httpPrefixStatusRegex.find(message)?.groupValues?.get(1)?.toIntOrNull()
    if (prefixed != null && prefixed in 100..599) return prefixed
    val numbered = httpNumberStatusRegex.find(message)?.groupValues?.get(1)?.toIntOrNull()
    return numbered?.takeIf { it in 100..599 }
}

private fun statusFromObject(target: Any): Int? {
    val methodNames = listOf(
        "statusCode", "code", "responseCode", "httpStatus", "errorCode",
        "getStatusCode", "getResponseCode", "getHttpStatus", "getErrorCode"
    )
    for (name in methodNames) {
        val value = runCatching {
            val method = target.javaClass.getMethod(name)
            method.isAccessible = true
            method.invoke(target)
        }.getOrNull() ?: continue
        val status = when (value) {
            is Number -> value.toInt()
            else -> value.toString().toIntOrNull()
        }
        if (status != null && status in 100..599) return status
    }

    for (name in listOf("statusCode", "code", "responseCode", "httpStatus", "errorCode")) {
        val value = runCatching {
            val field = target.javaClass.getDeclaredField(name)
            field.isAccessible = true
            field.get(target)
        }.getOrNull() ?: continue
        val status = when (value) {
            is Number -> value.toInt()
            else -> value.toString().toIntOrNull()
        }
        if (status != null && status in 100..599) return status
    }
    return null
}

/** Lit les erreurs HTTP typées sans dépendre d'une bibliothèque HTTP particulière. */
internal fun extractHttpStatusCode(throwable: Throwable?): Int? {
    val seen = mutableSetOf<Throwable>()
    var current = throwable
    while (current != null && seen.add(current)) {
        val error = current
        statusFromObject(error)?.let { return it }
        val response = runCatching {
            val method = error.javaClass.getMethod("response")
            method.isAccessible = true
            method.invoke(error)
        }.getOrNull()
        if (response != null && response !== error) {
            statusFromObject(response)?.let { return it }
        }
        statusFromMessage(error.message)?.let { return it }
        current = error.cause
    }
    return null
}

class OfflineSyncManager(
    context: Context,
    private val remoteAddLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteEditLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteDeleteLink: suspend (ShaarliLink) -> Result<Unit>,
    private val remoteFetchAllLinks: suspend () -> Result<List<ShaarliLink>>,
    instanceUrl: String = ""
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val syncMutex = Mutex()

    private val normalizedInstanceUrl = normalizeInstanceUrl(instanceUrl)
    private val instanceSuffix = instanceStorageSuffix(normalizedInstanceUrl)
    private val legacyQueueFile = File(appContext.filesDir, "shaarli_pending_queue.json")
    private val linksCacheFile = File(appContext.filesDir, "shaarli_links_cache_$instanceSuffix.json")
    private val queueFile = File(appContext.filesDir, "shaarli_pending_queue_$instanceSuffix.json")
    private var queueStorageBlocked = false

    private val _cachedLinks = MutableStateFlow<List<ShaarliLink>>(emptyList())
    val cachedLinks: StateFlow<List<ShaarliLink>> = _cachedLinks.asStateFlow()

    private val _pendingOperations = MutableStateFlow<List<PendingLinkOperation>>(emptyList())
    val pendingOperations: StateFlow<List<PendingLinkOperation>> = _pendingOperations.asStateFlow()

    private val _pendingLinkIds = MutableStateFlow<Set<Int>>(emptySet())
    val pendingLinkIds: StateFlow<Set<Int>> = _pendingLinkIds.asStateFlow()

    private val _pendingLinkUrls = MutableStateFlow<Set<String>>(emptySet())
    val pendingLinkUrls: StateFlow<Set<String>> = _pendingLinkUrls.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var cacheGeneration = 0L

    init {
        quarantineLegacyQueueFile()
        loadFromDisk()
        registerNetworkCallback()
        if (_isOnline.value) {
            scope.launch { flushQueueAndRefresh(refreshRemote = false) }
        }
    }

    private fun isUnauthorizedError(throwable: Throwable?): Boolean {
        val status = extractHttpStatusCode(throwable)
        if (status != null) return status == 401
        return generateSequence(throwable) { it.cause }.any { error ->
            val message = error.message.orEmpty()
            message.contains("401") || message.contains("Not authorized", ignoreCase = true)
        }
    }

    private fun isNotFoundError(throwable: Throwable?): Boolean {
        val status = extractHttpStatusCode(throwable)
        if (status != null) return status == 404
        return generateSequence(throwable) { it.cause }.any { error ->
            Regex("""\b404\b""").containsMatchIn(error.message.orEmpty())
        }
    }

    private fun sameLinkIdentity(a: ShaarliLink, b: ShaarliLink): Boolean =
        samePendingLinkIdentity(a, b)

    fun checkCurrentConnectivity(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val online = checkCurrentConnectivity()
                    _isOnline.value = online
                    ShaarliDiagLog.diag("NET_AVAILABLE online=$online")
                    if (online) {
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasOnline = _isOnline.value
                    _isOnline.value = online
                    if (!wasOnline && online) {
                        ShaarliDiagLog.diag("NET_VALIDATED_RECONNECTED")
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkCurrentConnectivity()
                    ShaarliDiagLog.diag("NET_LOST")
                }
            }
            networkCallback = callback

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        } catch (_: SecurityException) {
            ShaarliDiagLog.diag("NET_CALLBACK_NO_PERMISSION")
        } catch (_: Exception) {
            ShaarliDiagLog.diag("NET_CALLBACK_ERR")
        }
    }

    fun unregisterNetworkCallback() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        connectivityManager = null
        scope.cancel()
    }

    private fun refreshPendingIndices(queue: List<PendingLinkOperation>) {
        _pendingLinkIds.value = queue.mapNotNull { op ->
            op.link.id.takeIf { it != 0 }
        }.toSet()
        _pendingLinkUrls.value = queue.mapNotNull { op ->
            op.link.url.trim().takeIf { it.isNotEmpty() }
        }.toSet()
    }

    private fun writeAtomically(target: File, content: String) {
        AtomicFileStore.writeTextAtomic(target, content)
    }

    private data class LoadedFromDisk<T>(val value: T, val canWrite: Boolean)

    private fun <T> loadOrRecover(
        file: File,
        label: String,
        fallback: T,
        parser: (String) -> T
    ): LoadedFromDisk<T> {
        if (!file.exists()) return LoadedFromDisk(fallback, canWrite = true)
        return try {
            LoadedFromDisk(parser(file.readText(Charsets.UTF_8)), canWrite = true)
        } catch (error: Exception) {
            val recovered = runCatching { AtomicFileStore.moveToCorrupt(file) }
            if (recovered.isSuccess) {
                ShaarliDiagLog.diag("OFFLINE_CORRUPT_${label}_RECOVERED file=${recovered.getOrThrow().name}")
            } else {
                ShaarliDiagLog.diag(
                    "OFFLINE_CORRUPT_${label}_RECOVERY_FAILED file=${file.name} " +
                        "error=${error.javaClass.simpleName} recoveryError=${recovered.exceptionOrNull()?.javaClass?.simpleName}"
                )
            }
            // En cas d'échec, ne jamais réécrire par-dessus le fichier corrompu.
            LoadedFromDisk(fallback, canWrite = recovered.isSuccess)
        }
    }

    /** Les files partagées d'avant l'isolation ne sont jamais rejeuées sur une nouvelle instance. */
    private fun quarantineLegacyQueueFile() {
        if (!legacyQueueFile.exists()) return
        val recovered = runCatching { AtomicFileStore.moveToCorrupt(legacyQueueFile) }
        if (recovered.isSuccess) {
            ShaarliDiagLog.diag("OFFLINE_LEGACY_QUEUE_QUARANTINED file=${recovered.getOrThrow().name}")
        } else {
            ShaarliDiagLog.diag(
                "OFFLINE_LEGACY_QUEUE_QUARANTINE_FAILED file=${legacyQueueFile.name} " +
                    "error=${recovered.exceptionOrNull()?.javaClass?.simpleName}"
            )
        }
    }

    private fun loadFromDisk() {
        // Chaque fichier est isolé : une corruption ne fait pas perdre l'autre fichier valide.
        val loadedLinks = loadOrRecover(
            linksCacheFile,
            "LINKS",
            emptyList<ShaarliLink>()
        ) { parseLinksJson(it) }.value
        val queueLoad = loadOrRecover(
            queueFile,
            "QUEUE",
            emptyList<PendingLinkOperation>()
        ) { parseQueueJson(it, normalizedInstanceUrl) }
        val loadedQueue = queueLoad.value
        queueStorageBlocked = !queueLoad.canWrite
        _cachedLinks.value = loadedLinks
        if (loadedLinks.any { it.id <= 0 && it.localId.isBlank() }) {
            saveLinksToDisk(loadedLinks.map(::migrateLocalIdentity))
        }
        _pendingOperations.value = loadedQueue
        refreshPendingIndices(loadedQueue)
        if (queueFile.exists() && queueLoad.canWrite) {
            // Migre seulement une file valide ; une récupération échouée reste intacte.
            runCatching { writeAtomically(queueFile, serializeQueueJson(loadedQueue)) }
                .onFailure { error ->
                    ShaarliDiagLog.diag("OFFLINE_QUEUE_MIGRATION_FAILED error=${error.javaClass.simpleName}")
                }
        }
    }

    private fun sameStoredIdentity(cached: ShaarliLink, incoming: ShaarliLink): Boolean {
        if (incoming.localId.isNotBlank() && cached.localId == incoming.localId) return true
        if (incoming.id != 0 && cached.id == incoming.id) return true
        if (incoming.url.isNotBlank() && cached.url.equals(incoming.url, ignoreCase = true)) return true
        return false
    }

    private fun saveLinksToDisk(links: List<ShaarliLink>) {
        val identifiedLinks = links.map { incoming ->
            val existing = _cachedLinks.value.firstOrNull { sameStoredIdentity(it, incoming) }
                ?: _cachedLinks.value.firstOrNull { cached ->
                    incoming.url.isBlank() && cached.url.isBlank() &&
                        incoming.title == cached.title &&
                        (incoming.description == cached.description ||
                            incoming.description.isBlank() || cached.description.isBlank())
                }
            incoming.copy(localId = incoming.localId.ifBlank { existing?.localId.orEmpty() })
        }.map(::ensureLocalIdentity)
        writeAtomically(linksCacheFile, serializeLinksJson(identifiedLinks))
        cacheGeneration++
        _cachedLinks.value = identifiedLinks
    }

    private fun saveQueueToDisk(queue: List<PendingLinkOperation>) {
        if (!queueStorageBlocked) {
            writeAtomically(queueFile, serializeQueueJson(queue))
        } else {
            ShaarliDiagLog.diag("OFFLINE_QUEUE_WRITE_BLOCKED file=${queueFile.name}")
        }
        _pendingOperations.value = queue
        refreshPendingIndices(queue)
    }

    private suspend fun queuedSnapshotsFor(link: ShaarliLink): List<PendingLinkOperation> =
        stateMutex.withLock {
            _pendingOperations.value.filter { operation ->
                samePendingLinkIdentity(operation.link, link) &&
                    operation.instanceUrl?.let(::normalizeInstanceUrl) == normalizedInstanceUrl
            }
        }

    private suspend fun reconcileDirectlySynced(
        original: ShaarliLink,
        snapshots: List<PendingLinkOperation>
    ) {
        if (snapshots.isEmpty()) return
        stateMutex.withLock {
            val currentQueue = _pendingOperations.value
            val updatedQueue = reconcileDirectlySyncedOperations(
                currentQueue = currentQueue,
                original = original,
                instanceUrl = normalizedInstanceUrl,
                snapshots = snapshots
            )
            if (updatedQueue != currentQueue) saveQueueToDisk(updatedQueue)
        }
    }

    private suspend fun <T> callRemote(block: suspend () -> Result<T>): Result<T> {
        return try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /**
     * Enregistre localement une édition déjà confirmée par le serveur, sans refaire de PUT.
     * Cette mise à jour est nécessaire car ShaarliApp privilégie ce cache lors du fallback.
     */
    suspend fun applyDirectlySyncedLink(original: ShaarliLink, synced: ShaarliLink) {
        stateMutex.withLock {
            val currentLinks = _cachedLinks.value
            val currentQueue = _pendingOperations.value
            val updated = applyDirectlySyncedLinkState(
                currentLinks = currentLinks,
                currentQueue = currentQueue,
                original = original,
                synced = synced,
                instanceUrl = normalizedInstanceUrl
            )
            if (updated.links != currentLinks) saveLinksToDisk(updated.links)
            if (updated.queue != currentQueue) saveQueueToDisk(updated.queue)
        }
    }

    /** Ne remplace que la version locale exacte ; une modification concurrente est conservée. */
    private suspend fun applySyncedLink(original: ShaarliLink, synced: ShaarliLink) {
        stateMutex.withLock {
            val currentLinks = _cachedLinks.value
            val updated = currentLinks.map { cached ->
                if (sameLinkIdentity(cached, original)) synced else cached
            }
            if (updated != currentLinks) saveLinksToDisk(updated)
        }
    }

    /**
     * Crée ou note un lien en mode offline-first :
     * - Met à jour immédiatement le cache local (sans erreur réseau).
     * - Envoie au serveur si en ligne, sinon met en file d'attente pour rejeu automatique.
     */
    suspend fun createLinkOfflineFirst(draft: ShaarliLink): ShaarliLink {
        val localLink = ensureLocalIdentity(
            if (draft.id <= 0) {
                draft.copy(id = -((System.currentTimeMillis() % 1_000_000_000L).toInt().coerceAtLeast(1)))
            } else {
                draft
            }
        )

        stateMutex.withLock {
            saveLinksToDisk(listOf(localLink) + _cachedLinks.value.filterNot { it.id == localLink.id })
        }

        val queuedSnapshots = queuedSnapshotsFor(localLink)
        if (checkCurrentConnectivity()) {
            val remoteResult = callRemote { remoteAddLink(localLink) }
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow()
                val syncedWithIdentity = synced.copy(
                    localId = localLink.localId.ifBlank { synced.localId }
                )
                applySyncedLink(localLink, syncedWithIdentity)
                reconcileDirectlySynced(localLink, queuedSnapshots)
                ShaarliDiagLog.diag("OFFLINE_ADD_SYNCED id=${syncedWithIdentity.id}")
                return syncedWithIdentity
            }
            val reason = remoteResult.exceptionOrNull()?.message.orEmpty().take(120)
            if (isUnauthorizedError(remoteResult.exceptionOrNull())) {
                ShaarliDiagLog.diag("OFFLINE_ADD_401_QUEUED tempId=${localLink.id} reason=$reason")
            }
        }

        enqueueOperation(PendingActionType.ADD, localLink)
        ShaarliDiagLog.diag("OFFLINE_ADD_QUEUED tempId=${localLink.id}")
        return localLink
    }

    suspend fun updateLinkOfflineFirst(
        updated: ShaarliLink,
        original: ShaarliLink = updated
    ): ShaarliLink {
        val cachedUpdate = updated.copy(
            localId = updated.localId.ifBlank { original.localId }
        )
        stateMutex.withLock {
            saveLinksToDisk(
                _cachedLinks.value.map { cached ->
                    if (sameLinkIdentity(cached, original)) {
                        cachedUpdate.copy(localId = cached.localId.ifBlank { cachedUpdate.localId })
                    } else {
                        cached
                    }
                }
            )
        }

        val isTempOfflineLink = cachedUpdate.id < 0
        val queuedSnapshots = queuedSnapshotsFor(original)
        if (!isTempOfflineLink && checkCurrentConnectivity()) {
            val remoteResult = callRemote { remoteEditLink(cachedUpdate) }
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow()
                applySyncedLink(cachedUpdate, synced)
                reconcileDirectlySynced(cachedUpdate, queuedSnapshots)
                ShaarliDiagLog.diag("OFFLINE_EDIT_SYNCED id=${synced.id}")
                return synced.copy(localId = cachedUpdate.localId.ifBlank { synced.localId })
            }
            val reason = remoteResult.exceptionOrNull()?.message.orEmpty().take(120)
            enqueueOperation(PendingActionType.EDIT, cachedUpdate)
            ShaarliDiagLog.diag("OFFLINE_EDIT_QUEUED id=${cachedUpdate.id} reason=$reason")
            return cachedUpdate
        }

        enqueueOperation(PendingActionType.EDIT, cachedUpdate)
        ShaarliDiagLog.diag("OFFLINE_EDIT_QUEUED id=${cachedUpdate.id} reason=${if (isTempOfflineLink) "temp_id" else "offline"}")
        return cachedUpdate
    }

    suspend fun deleteLinkOfflineFirst(target: ShaarliLink) {
        val queuedSnapshots = queuedSnapshotsFor(target)
        val removedTempAdd = stateMutex.withLock {
            saveLinksToDisk(_cachedLinks.value.filterNot { sameLinkIdentity(it, target) })
            val pendingAddSnapshots = _pendingOperations.value.filter { operation ->
                operation.type == PendingActionType.ADD && sameLinkIdentity(operation.link, target) &&
                    operation.instanceUrl?.let(::normalizeInstanceUrl) == normalizedInstanceUrl
            }
            if (pendingAddSnapshots.isNotEmpty()) {
                val updatedQueue = reconcileDirectlySyncedOperations(
                    currentQueue = _pendingOperations.value,
                    original = target,
                    instanceUrl = normalizedInstanceUrl,
                    snapshots = pendingAddSnapshots
                )
                saveQueueToDisk(updatedQueue)
            }
            pendingAddSnapshots.isNotEmpty()
        }
        if (removedTempAdd) {
            ShaarliDiagLog.diag("OFFLINE_DEL_TEMP_DROPPED id=${target.id}")
            return
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = callRemote { remoteDeleteLink(target) }
            if (remoteResult.isSuccess || isNotFoundError(remoteResult.exceptionOrNull())) {
                reconcileDirectlySynced(target, queuedSnapshots)
                ShaarliDiagLog.diag("OFFLINE_DEL_SYNCED id=${target.id}")
                return
            }
            if (isUnauthorizedError(remoteResult.exceptionOrNull())) {
                ShaarliDiagLog.diag("OFFLINE_DEL_401_QUEUED id=${target.id}")
            }
        }

        enqueueOperation(PendingActionType.DELETE, target)
        ShaarliDiagLog.diag("OFFLINE_DEL_QUEUED id=${target.id}")
    }

    private suspend fun enqueueOperation(type: PendingActionType, link: ShaarliLink) {
        stateMutex.withLock {
            val updatedQueue = coalescePendingOperation(
                queue = _pendingOperations.value,
                type = type,
                link = link,
                opId = UUID.randomUUID().toString(),
                instanceUrl = normalizedInstanceUrl
            )
            saveQueueToDisk(updatedQueue)
        }
    }

    /**
     * Rejoue la file d'attente lorsque la connexion est disponible, puis rafraîchit le cache local
     * depuis le serveur si demandé. Chaque résultat est persisté avant de passer à la suivante.
     * Sans idempotence côté serveur, ce rejeu ne garantit pas exactement-once.
     */
    suspend fun flushQueueAndRefresh(refreshRemote: Boolean = true): Result<List<ShaarliLink>> {
        if (!checkCurrentConnectivity()) {
            return Result.success(_cachedLinks.value)
        }
        if (queueStorageBlocked) {
            return Result.failure(IllegalStateException("Le stockage de la file de synchronisation est bloqué"))
        }

        return syncMutex.withLock {
            _isSyncing.value = true
            try {
                var encountered401 = false
                val currentOps = stateMutex.withLock { _pendingOperations.value.toList() }

                for (op in currentOps) {
                    if (encountered401) break
                    if (op.instanceUrl?.let(::normalizeInstanceUrl) != normalizedInstanceUrl) {
                        ShaarliDiagLog.diag("OFFLINE_FLUSH_INSTANCE_SKIPPED op=${op.opId}")
                        continue
                    }
                    val isStillCurrent = stateMutex.withLock {
                        _pendingOperations.value.any { it == op }
                    }
                    if (!isStillCurrent) {
                        ShaarliDiagLog.diag("OFFLINE_FLUSH_SUPERSEDED op=${op.opId} revision=${op.revision}")
                        continue
                    }

                    var completed = false
                    when (op.type) {
                        PendingActionType.ADD -> {
                            val result = callRemote { remoteAddLink(op.link) }
                            if (result.isSuccess) {
                                val synced = result.getOrThrow()
                                applySyncedLink(op.link, synced)
                                completed = true
                                ShaarliDiagLog.diag("OFFLINE_ADD_SYNCED id=${synced.id}")
                            } else {
                                val error = result.exceptionOrNull()
                                if (isUnauthorizedError(error)) {
                                    encountered401 = true
                                    ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                                }
                            }
                        }

                        PendingActionType.EDIT -> {
                            if (op.link.id < 0) {
                                // Une ancienne file peut contenir cet état ; il sera coalescé avec son ADD.
                                continue
                            }
                            val result = callRemote { remoteEditLink(op.link) }
                            if (result.isSuccess) {
                                val synced = result.getOrThrow()
                                applySyncedLink(op.link, synced)
                                completed = true
                                ShaarliDiagLog.diag("OFFLINE_EDIT_SYNCED id=${synced.id}")
                            } else if (isNotFoundError(result.exceptionOrNull())) {
                                completed = true
                                ShaarliDiagLog.diag("OFFLINE_EDIT_404_DROPPED id=${op.link.id}")
                            } else if (isUnauthorizedError(result.exceptionOrNull())) {
                                encountered401 = true
                                ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                            }
                        }

                        PendingActionType.DELETE -> {
                            if (op.link.id < 0) {
                                completed = true
                                ShaarliDiagLog.diag("OFFLINE_DEL_TEMP_DROPPED id=${op.link.id}")
                            } else {
                                val result = callRemote { remoteDeleteLink(op.link) }
                                if (result.isSuccess || isNotFoundError(result.exceptionOrNull())) {
                                    completed = true
                                    ShaarliDiagLog.diag("OFFLINE_DEL_SYNCED id=${op.link.id}")
                                } else if (isUnauthorizedError(result.exceptionOrNull())) {
                                    encountered401 = true
                                    ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                                }
                            }
                        }
                    }

                    // Persiste aussi les échecs : la file courante, y compris les ajouts concurrents,
                    // est réécrite sans jamais réintroduire un snapshot obsolète.
                    stateMutex.withLock {
                        val currentQueue = _pendingOperations.value
                        val updatedQueue = reconcileFlushedOperation(currentQueue, op, completed)
                        saveQueueToDisk(updatedQueue)
                    }
                }

                val finalQueue = stateMutex.withLock { _pendingOperations.value.toList() }
                var refreshError: Throwable? = null
                if (refreshRemote && finalQueue.isEmpty() && !encountered401) {
                    val generationBeforeFetch = stateMutex.withLock { cacheGeneration }
                    val fetched = callRemote { remoteFetchAllLinks() }
                    if (fetched.isSuccess) {
                        val serverLinks = fetched.getOrThrow()
                        stateMutex.withLock {
                            if (_pendingOperations.value.isEmpty() && cacheGeneration == generationBeforeFetch) {
                                saveLinksToDisk(serverLinks)
                                ShaarliDiagLog.diag("OFFLINE_REFRESH_OK count=${serverLinks.size}")
                            } else {
                                ShaarliDiagLog.diag("OFFLINE_REFRESH_SKIPPED_CONCURRENT_CHANGE")
                            }
                        }
                    } else {
                        refreshError = fetched.exceptionOrNull()
                    }
                }

                if (finalQueue.isNotEmpty() || refreshError != null) {
                    Result.failure(
                        refreshError ?: IllegalStateException("Des opérations de synchronisation sont encore en attente")
                    )
                } else {
                    Result.success(_cachedLinks.value)
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    private fun linkToJson(link: ShaarliLink): JSONObject = JSONObject().apply {
        put("id", link.id)
        put("title", link.title)
        put("url", link.url)
        put("description", link.description)
        put("tags", JSONArray(link.tags))
        put("private", link.isPrivate)
        put("created", link.created)
        put("updated", link.updated)
        put("shorturl", link.shorturl)
        put("localId", link.localId)
    }

    private fun jsonToLink(obj: JSONObject): ShaarliLink {
        val tagsArray = obj.optJSONArray("tags") ?: JSONArray()
        val tags = buildList {
            for (i in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(i, "").trim()
                if (tag.isNotEmpty()) add(tag)
            }
        }
        val rawUrl = obj.optString("url", "")
        return ShaarliLink(
            id = obj.optInt("id", 0),
            title = obj.optString("title", "").ifBlank { rawUrl },
            url = rawUrl,
            description = obj.optString("description", ""),
            tags = tags,
            isPrivate = if (obj.has("private")) {
                obj.optBoolean("private", false)
            } else {
                obj.optBoolean("isPrivate", false)
            },
            created = obj.optString("created", ""),
            updated = obj.optString("updated", ""),
            shorturl = obj.optString("shorturl", "").trim(),
            localId = obj.optString("localId", "").trim()
        )
    }

    private fun serializeLinksJson(links: List<ShaarliLink>): String =
        JSONArray().apply { links.forEach { put(linkToJson(it)) } }.toString()

    private fun parseLinksJson(raw: String): List<ShaarliLink> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                // getJSONObject déclenche une corruption explicite au lieu d'ignorer une entrée.
                add(jsonToLink(arr.getJSONObject(i)))
            }
        }
    }

    private fun serializeQueueJson(queue: List<PendingLinkOperation>): String =
        JSONArray().apply {
            queue.forEach { op ->
                put(
                    JSONObject().apply {
                        put("opId", op.opId)
                        put("type", op.type.name)
                        put("link", linkToJson(op.link))
                        put("createdAtMs", op.createdAtMs)
                        put("revision", op.revision)
                        if (op.instanceUrl != null) put("instanceUrl", op.instanceUrl)
                    }
                )
            }
        }.toString()

    private fun parseQueueJson(raw: String, expectedInstanceUrl: String): List<PendingLinkOperation> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val type = PendingActionType.valueOf(obj.getString("type"))
                val linkObj = obj.getJSONObject("link")
                val link = migrateLocalIdentity(jsonToLink(linkObj))
                val persistedInstanceUrl = if (obj.has("instanceUrl") && !obj.isNull("instanceUrl")) {
                    obj.getString("instanceUrl")
                } else {
                    null
                }
                val normalizedPersistedInstance = persistedInstanceUrl?.let(::normalizeInstanceUrl)
                if (normalizedPersistedInstance != expectedInstanceUrl) {
                    // Une file sans instance ou appartenant à une autre instance est mise en quarantaine.
                    throw IllegalArgumentException("Operation belongs to another instance at index $i")
                }
                val legacyId = "legacy-${i}-${link.id}-${link.url.hashCode()}"
                add(
                    PendingLinkOperation(
                        opId = obj.optString("opId", "").ifBlank { legacyId },
                        type = type,
                        link = link,
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        revision = obj.optLong("revision", 1L).coerceAtLeast(1L),
                        instanceUrl = normalizedPersistedInstance
                    )
                )
            }
        }
    }
}
