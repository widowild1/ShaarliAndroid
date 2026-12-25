package com.straangli.shaarli

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShaarliLocalLogFile {
    private const val PREFS_NAME = "shaarli_local_log_prefs"
    private const val KEY_FILE_LOG_ENABLED = "file_log_enabled"
    private const val LOG_DIR_NAME = "diag_logs"
    private const val LOG_FILE_NAME = "shaarli_diagnostic_full.log"
    private const val MAX_FILE_BYTES = 8L * 1024L * 1024L // 8 Mo max en local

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
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    val keepTail = file.readText(Charsets.UTF_8).takeLast(2 * 1024 * 1024)
                    file.writeText(keepTail, Charsets.UTF_8)
                }
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val safeMessage = ShaarliLogSanitizer.sanitize(message)
                file.appendText("$ts [$tag] $safeMessage\n", Charsets.UTF_8)
            }
        }
    }

    fun readLogContent(context: Context? = null): String {
        val file = logFile(context)
        if (!file.exists()) return ""
        return runCatching {
            synchronized(fileLock) {
                file.readText(Charsets.UTF_8)
            }
        }.getOrDefault("").let { ShaarliLogSanitizer.sanitize(it) }
    }

    fun clearLogFile(context: Context? = null) {
        runCatching {
            synchronized(fileLock) {
                val file = logFile(context)
                if (file.exists()) {
                    file.writeText("", Charsets.UTF_8)
                }
            }
        }
    }

    fun shareLogFile(context: Context, chooserTitle: String = "Partager le fichier .log") {
        val file = synchronized(fileLock) {
            val target = logFile(context)
            if (!target.exists()) {
                target.writeText("", Charsets.UTF_8)
            }
            target
        }
        val shareFile = File(file.parentFile, "shaarli_diagnostic_share.log")
        shareFile.writeText(ShaarliLogSanitizer.sanitize(file.readText()), Charsets.UTF_8)
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, shareFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}