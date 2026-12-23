package com.straangli.shaarli.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.straangli.shaarli.ShaarliDiagLog
import java.io.File
import java.util.UUID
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
    val createdAtMs: Long = System.currentTimeMillis()
)

fun ShaarliLink.toNewShaarliLink(): NewShaarliLink = NewShaarliLink(
    url = url,
    title = title,
    description = description,
    tags = tags,
    isPrivate = isPrivate
)

class OfflineSyncManager(
    context: Context,
    private val remoteAddLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteEditLink: suspend (ShaarliLink) -> Result<ShaarliLink>,
    private val remoteDeleteLink: suspend (ShaarliLink) -> Result<Unit>,
    private val remoteFetchAllLinks: suspend () -> Result<List<ShaarliLink>>
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()
    private val syncMutex = Mutex()

    private val linksCacheFile = File(appContext.filesDir, "shaarli_links_cache.json")
    private val queueFile = File(appContext.filesDir, "shaarli_pending_queue.json")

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

    init {
        loadFromDisk()
        registerNetworkCallback()
        if (_isOnline.value) {
            scope.launch { flushQueueAndRefresh(refreshRemote = false) }
        }
    }

    private fun isUnauthorizedError(throwable: Throwable?): Boolean {
        val message = throwable?.message.orEmpty()
        return message.contains("401") || message.contains("Not authorized", ignoreCase = true)
    }

    private fun isNotFoundError(throwable: Throwable?): Boolean {
        val message = throwable?.message.orEmpty()
        return Regex("""\b404\b""").containsMatchIn(message)
    }

    private fun sameLinkIdentity(a: ShaarliLink, b: ShaarliLink): Boolean {
        if (a.id != 0 && b.id != 0 && a.id == b.id) return true
        val urlA = a.url.trim()
        val urlB = b.url.trim()
        return urlA.isNotEmpty() && urlA == urlB
    }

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
        runCatching {
            target.parentFile?.mkdirs()
            val tmpFile = File(target.parentFile, "${target.name}.tmp")
            tmpFile.writeText(content, Charsets.UTF_8)
            if (!tmpFile.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    private fun loadFromDisk() {
        val loadedLinks = if (linksCacheFile.exists()) {
            runCatching { parseLinksJson(linksCacheFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val loadedQueue = if (queueFile.exists()) {
            runCatching { parseQueueJson(queueFile.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        _cachedLinks.value = loadedLinks
        _pendingOperations.value = loadedQueue
        refreshPendingIndices(loadedQueue)
    }

    private fun saveLinksToDisk(links: List<ShaarliLink>) {
        _cachedLinks.value = links
        writeAtomically(linksCacheFile, serializeLinksJson(links))
    }

    private fun saveQueueToDisk(queue: List<PendingLinkOperation>) {
        _pendingOperations.value = queue
        refreshPendingIndices(queue)
        writeAtomically(queueFile, serializeQueueJson(queue))
    }

    /**
     * Crée ou note un lien en mode offline-first :
     * - Met à jour immédiatement le cache local (sans erreur réseau).
     * - Envoie au serveur si en ligne, sinon met en file d'attente pour rejeu automatique.
     */
    suspend fun createLinkOfflineFirst(draft: ShaarliLink): ShaarliLink {
        val localLink = if (draft.id <= 0) {
            draft.copy(id = -((System.currentTimeMillis() % 1_000_000_000L).toInt().coerceAtLeast(1)))
        } else {
            draft
        }

        stateMutex.withLock {
            saveLinksToDisk(listOf(localLink) + _cachedLinks.value.filterNot { it.id == localLink.id })
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = remoteAddLink(localLink)
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow()
                stateMutex.withLock {
                    saveLinksToDisk(
                        _cachedLinks.value.map {
                            if (it.id == localLink.id || (synced.url.isNotBlank() && it.url == synced.url)) {
                                synced
                            } else {
                                it
                            }
                        }
                    )
                }
                ShaarliDiagLog.diag("OFFLINE_ADD_SYNCED id=${synced.id}")
                return synced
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

    suspend fun updateLinkOfflineFirst(updated: ShaarliLink): ShaarliLink {
        stateMutex.withLock {
            saveLinksToDisk(
                _cachedLinks.value.map {
                    if (updated.id != 0 && it.id == updated.id) {
                        updated
                    } else if (updated.id == 0 && updated.url.isNotBlank() && it.url == updated.url) {
                        updated
                    } else {
                        it
                    }
                }
            )
        }

        val isTempOfflineLink = updated.id < 0
        if (!isTempOfflineLink && checkCurrentConnectivity()) {
            val remoteResult = remoteEditLink(updated)
            if (remoteResult.isSuccess) {
                val synced = remoteResult.getOrThrow()
                stateMutex.withLock {
                    saveLinksToDisk(
                        _cachedLinks.value.map {
                            if (it.id == updated.id || (synced.url.isNotBlank() && it.url == synced.url)) {
                                synced
                            } else {
                                it
                            }
                        }
                    )
                }
                ShaarliDiagLog.diag("OFFLINE_EDIT_SYNCED id=${synced.id}")
                return synced
            }
            val reason = remoteResult.exceptionOrNull()?.message.orEmpty().take(120)
            enqueueOperation(PendingActionType.EDIT, updated)
            ShaarliDiagLog.diag("OFFLINE_EDIT_QUEUED id=${updated.id} reason=$reason")
            return updated
        }

        enqueueOperation(PendingActionType.EDIT, updated)
        ShaarliDiagLog.diag("OFFLINE_EDIT_QUEUED id=${updated.id} reason=${if (isTempOfflineLink) "temp_id" else "offline"}")
        return updated
    }

    suspend fun deleteLinkOfflineFirst(target: ShaarliLink) {
        val removedTempAdd = stateMutex.withLock {
            saveLinksToDisk(_cachedLinks.value.filterNot { sameLinkIdentity(it, target) })
            val hadPendingAdd = target.id < 0 && _pendingOperations.value.any {
                it.type == PendingActionType.ADD && sameLinkIdentity(it.link, target)
            }
            if (hadPendingAdd) {
                saveQueueToDisk(
                    _pendingOperations.value.filterNot { sameLinkIdentity(it.link, target) }
                )
            }
            hadPendingAdd
        }
        if (removedTempAdd) {
            ShaarliDiagLog.diag("OFFLINE_DEL_TEMP_DROPPED id=${target.id}")
            return
        }

        if (checkCurrentConnectivity()) {
            val remoteResult = remoteDeleteLink(target)
            if (remoteResult.isSuccess || isNotFoundError(remoteResult.exceptionOrNull())) {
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
            val currentQueue = _pendingOperations.value
            if (type == PendingActionType.EDIT && link.id < 0) {
                val pendingAddIndex = currentQueue.indexOfFirst {
                    it.type == PendingActionType.ADD && sameLinkIdentity(it.link, link)
                }
                if (pendingAddIndex >= 0) {
                    val updatedQueue = currentQueue.toMutableList()
                    updatedQueue[pendingAddIndex] = currentQueue[pendingAddIndex].copy(link = link)
                    saveQueueToDisk(updatedQueue)
                    return@withLock
                }
            }

            val filteredQueue = when (type) {
                PendingActionType.EDIT -> currentQueue.filterNot { existing ->
                    existing.type == PendingActionType.EDIT && sameLinkIdentity(existing.link, link)
                }
                PendingActionType.DELETE -> currentQueue.filterNot { existing ->
                    sameLinkIdentity(existing.link, link)
                }
                PendingActionType.ADD -> currentQueue
            }
            val op = PendingLinkOperation(
                opId = UUID.randomUUID().toString(),
                type = type,
                link = link
            )
            saveQueueToDisk(filteredQueue + op)
        }
    }

    /**
     * Rejoue la file d'attente lorsque la connexion est disponible, puis rafraîchit le cache local
     * depuis le serveur si demandé. N'écrase pas les éléments encore en attente.
     */
    suspend fun flushQueueAndRefresh(refreshRemote: Boolean = true): Result<List<ShaarliLink>> {
        if (!checkCurrentConnectivity()) {
            return Result.success(_cachedLinks.value)
        }

        return syncMutex.withLock {
            _isSyncing.value = true
            try {
                val remaining = mutableListOf<PendingLinkOperation>()
                val currentOps = stateMutex.withLock { _pendingOperations.value.toList() }
                var encountered401 = false
                val processedOpIds = mutableSetOf<String>()

                for (op in currentOps) {
                    processedOpIds += op.opId
                    if (encountered401) {
                        remaining += op
                        continue
                    }

                    when (op.type) {
                        PendingActionType.ADD -> {
                            val res = remoteAddLink(op.link)
                            if (res.isSuccess) {
                                val synced = res.getOrThrow()
                                stateMutex.withLock {
                                    saveLinksToDisk(
                                        _cachedLinks.value.map {
                                            if (it.id == op.link.id || (op.link.url.isNotBlank() && it.url == op.link.url)) {
                                                synced
                                            } else {
                                                it
                                            }
                                        }
                                    )
                                }
                                ShaarliDiagLog.diag("OFFLINE_ADD_SYNCED id=${synced.id}")
                            } else {
                                if (isUnauthorizedError(res.exceptionOrNull())) {
                                    encountered401 = true
                                    ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                                }
                                remaining += op
                            }
                        }
                        PendingActionType.EDIT -> {
                            if (op.link.id < 0) {
                                remaining += op
                                continue
                            }
                            val res = remoteEditLink(op.link)
                            if (res.isSuccess) {
                                val synced = res.getOrThrow()
                                stateMutex.withLock {
                                    saveLinksToDisk(
                                        _cachedLinks.value.map {
                                            if (it.id == op.link.id || (synced.url.isNotBlank() && it.url == synced.url)) {
                                                synced
                                            } else {
                                                it
                                            }
                                        }
                                    )
                                }
                                ShaarliDiagLog.diag("OFFLINE_EDIT_SYNCED id=${synced.id}")
                            } else if (isNotFoundError(res.exceptionOrNull())) {
                                ShaarliDiagLog.diag("OFFLINE_EDIT_404_DROPPED id=${op.link.id}")
                            } else {
                                if (isUnauthorizedError(res.exceptionOrNull())) {
                                    encountered401 = true
                                    ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                                }
                                remaining += op
                            }
                        }
                        PendingActionType.DELETE -> {
                            if (op.link.id < 0) {
                                ShaarliDiagLog.diag("OFFLINE_DEL_TEMP_DROPPED id=${op.link.id}")
                                continue
                            }
                            val res = remoteDeleteLink(op.link)
                            if (res.isSuccess || isNotFoundError(res.exceptionOrNull())) {
                                ShaarliDiagLog.diag("OFFLINE_DEL_SYNCED id=${op.link.id}")
                            } else {
                                if (isUnauthorizedError(res.exceptionOrNull())) {
                                    encountered401 = true
                                    ShaarliDiagLog.diag("OFFLINE_FLUSH_401_DEFER op=${op.opId}")
                                }
                                remaining += op
                            }
                        }
                    }
                }

                val finalQueue = stateMutex.withLock {
                    val concurrentOps = _pendingOperations.value.filterNot { it.opId in processedOpIds }
                    val mergedQueue = remaining + concurrentOps
                    saveQueueToDisk(mergedQueue)
                    mergedQueue
                }

                if (refreshRemote && finalQueue.isEmpty() && !encountered401) {
                    val fetched = remoteFetchAllLinks()
                    if (fetched.isSuccess) {
                        val serverLinks = fetched.getOrThrow()
                        stateMutex.withLock {
                            val currentLinks = _cachedLinks.value
                            val mergedLinks = if (serverLinks.isEmpty() && currentLinks.isNotEmpty() && _pendingOperations.value.isNotEmpty()) {
                                currentLinks
                            } else {
                                val stillPendingAdds = _pendingOperations.value
                                    .filter { it.type == PendingActionType.ADD }
                                    .map { it.link }
                                (serverLinks + stillPendingAdds.filterNot { pending ->
                                    serverLinks.any { it.id == pending.id || (pending.url.isNotBlank() && it.url == pending.url) }
                                }).distinctBy { it.id }
                            }
                            saveLinksToDisk(mergedLinks)
                            ShaarliDiagLog.diag("OFFLINE_REFRESH_OK count=${mergedLinks.size}")
                            return@withLock Result.success(mergedLinks)
                        }
                    }
                }

                Result.success(_cachedLinks.value)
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
            shorturl = obj.optString("shorturl", "").trim()
        )
    }

    private fun serializeLinksJson(links: List<ShaarliLink>): String =
        JSONArray().apply { links.forEach { put(linkToJson(it)) } }.toString()

    private fun parseLinksJson(raw: String): List<ShaarliLink> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(jsonToLink(it)) }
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
                    }
                )
            }
        }.toString()

    private fun parseQueueJson(raw: String): List<PendingLinkOperation> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = runCatching { PendingActionType.valueOf(obj.optString("type")) }.getOrNull() ?: continue
                val linkObj = obj.optJSONObject("link") ?: continue
                add(
                    PendingLinkOperation(
                        opId = obj.optString("opId", UUID.randomUUID().toString()),
                        type = type,
                        link = jsonToLink(linkObj),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }
}