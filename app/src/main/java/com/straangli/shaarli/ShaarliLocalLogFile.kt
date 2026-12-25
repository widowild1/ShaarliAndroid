package com.straangli.shaarli

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.straangli.shaarli.data.AtomicFileStore
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Retourne une fin valide en UTF-8 dont la taille ne dépasse pas [maxBytes].
 * Le début peut couper un code point ; il est alors avancé jusqu'au prochain caractère complet.
 */
private fun isValidUtf8(bytes: ByteArray, start: Int): Boolean {
    return try {
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes, start, bytes.size - start))
        true
    } catch (_: CharacterCodingException) {
        false
    }
}

internal fun utf8TailBytes(bytes: ByteArray, maxBytes: Int): ByteArray {
    require(maxBytes >= 0) { "maxBytes doit être positif ou nul" }
    if (maxBytes == 0) return ByteArray(0)

    var start = maxOf(0, bytes.size - maxBytes)
    while (start < bytes.size) {
        if (isValidUtf8(bytes, start)) return bytes.copyOfRange(start, bytes.size)
        start++
        while (start < bytes.size && (bytes[start].toInt() and 0xC0) == 0x80) {
            start++
        }
    }
    return ByteArray(0)
}

/** Applique la rotation en octets sans jamais couper un caractère UTF-8. */
internal fun rotateLogBytes(
    current: ByteArray,
    incoming: ByteArray,
    maxBytes: Int,
    retainedBytes: Int
): ByteArray {
    require(maxBytes >= 0) { "maxBytes doit être positif ou nul" }
    require(retainedBytes >= 0) { "retainedBytes doit être positif ou nul" }
    if (incoming.size >= maxBytes) return utf8TailBytes(incoming, maxBytes)

    val shouldRotate = current.size > maxBytes || current.size > maxBytes - incoming.size
    val kept = if (shouldRotate) {
        utf8TailBytes(current, minOf(retainedBytes, maxBytes - incoming.size))
    } else {
        current
    }
    val combined = kept + incoming
    return if (combined.size <= maxBytes && isValidUtf8(combined, 0)) {
        combined
    } else {
        utf8TailBytes(combined, maxBytes)
    }
}

object ShaarliLocalLogFile {
    private const val PREFS_NAME = "shaarli_local_log_prefs"
    private const val KEY_FILE_LOG_ENABLED = "file_log_enabled"
    private const val LOG_DIR_NAME = "diag_logs"
    private const val LOG_FILE_NAME = "shaarli_diagnostic_full.log"
    private const val MAX_FILE_BYTES = 8L * 1024L * 1024L // 8 Mo max en local
    private const val RETAINED_TAIL_BYTES = 2L * 1024L * 1024L

    private val fileLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var isEnabled: Boolean = false
        private set

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isEnabled = prefs.getBoolean(KEY_FILE_LOG_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val ctx = context.applicationContext
        appContext = ctx
        isEnabled = enabled
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FILE_LOG_ENABLED, enabled)
            .apply()
        if (enabled) {
            appendLine("LOCAL_LOG", "FILE_LOGGING_ENABLED path=${logFile(ctx).absolutePath}")
        } else {
            appendLine("LOCAL_LOG", "FILE_LOGGING_DISABLED")
        }
    }

    fun logFile(context: Context? = null): File {
        val ctx = (context ?: appContext)?.applicationContext
            ?: error("ShaarliLocalLogFile non initialisé")
        appContext = ctx
        val dir = File(ctx.filesDir, LOG_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
        return File(dir, LOG_FILE_NAME)
    }

    fun appendLine(tag: String, message: String) {
        if (!isEnabled && tag != "LOCAL_LOG") return
        val ctx = appContext ?: return
        runCatching {
            synchronized(fileLock) {
                val file = logFile(ctx)
                val snapshot = if (file.exists()) file.readBytes() else ByteArray(0)
                val safeTag = ShaarliLogSanitizer.sanitize(tag)
                val safeMessage = ShaarliLogSanitizer.sanitize(message)
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val line = "$ts [$safeTag] $safeMessage\n".toByteArray(Charsets.UTF_8)
                val maxBytes = MAX_FILE_BYTES.toInt()
                val needsRotation = line.size >= maxBytes || snapshot.size > maxBytes ||
                    snapshot.size > maxBytes - line.size
                if (needsRotation) {
                    val rotated = rotateLogBytes(
                        current = snapshot,
                        incoming = line,
                        maxBytes = maxBytes,
                        retainedBytes = RETAINED_TAIL_BYTES.toInt()
                    )
                    AtomicFileStore.writeBytesAtomic(file, rotated)
                } else {
                    FileOutputStream(file, true).use { output ->
                        output.write(line)
                        output.flush()
                    }
                }
            }
        }
    }

    fun readLogContent(context: Context? = null): String {
        val file = logFile(context)
        val snapshot = synchronized(fileLock) {
            if (file.exists()) file.readBytes() else ByteArray(0)
        }
        return ShaarliLogSanitizer.sanitize(String(snapshot, Charsets.UTF_8))
    }

    fun clearLogFile(context: Context? = null) {
        runCatching {
            synchronized(fileLock) {
                val file = logFile(context)
                if (file.exists()) {
                    AtomicFileStore.writeBytesAtomic(file, ByteArray(0))
                }
            }
        }
    }

    fun shareLogFile(context: Context, chooserTitle: String = "Partager le fichier .log") {
        // Le partage utilise un instantané cohérent, sans lecture concurrente pendant un append.
        val snapshot = synchronized(fileLock) {
            val file = logFile(context)
            if (file.exists()) String(file.readBytes(), Charsets.UTF_8) else ""
        }
        val shareFile = File(logFile(context).parentFile, "shaarli_diagnostic_share.log")
        AtomicFileStore.writeTextAtomic(
            shareFile,
            ShaarliLogSanitizer.sanitize(snapshot)
        )
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, shareFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, LOG_FILE_NAME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
