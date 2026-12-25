package com.straangli.shaarli

import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ShaarliDiagLog {
    private const val PREFS_NAME = "shaarli_diag_prefs"
    private const val KEY_DEBUG_ENABLED = "diag_debug_enabled"
    private const val MAX_MEMORY_LINES = 250

    private val memoryEntries = ArrayDeque<String>(MAX_MEMORY_LINES)
    private val memoryLock = Any()

    @Volatile
    var enabled: Boolean = false
        private set

    private fun recordMemory(tag: String, message: String) {
        val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        synchronized(memoryLock) {
            if (memoryEntries.size >= MAX_MEMORY_LINES) {
                memoryEntries.removeFirst()
            }
            memoryEntries.addLast("$stamp [$tag] $message")
        }
    }

    fun recentLines(maxLines: Int = MAX_MEMORY_LINES): List<String> {
        val safeLimit = maxLines.coerceAtLeast(1)
        return synchronized(memoryLock) {
            memoryEntries.toList().takeLast(safeLimit)
        }
    }

    fun clearMemory() {
        synchronized(memoryLock) {
            memoryEntries.clear()
        }
    }

    fun exportRecentText(maxLines: Int = MAX_MEMORY_LINES): String {
        val lines = recentLines(maxLines)
        return if (lines.isEmpty()) {
            "Aucun log diagnostique enregistré dans cette session."
        } else {
            lines.joinToString("\n")
        }
    }

    fun init(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        enabled = prefs.getBoolean(KEY_DEBUG_ENABLED, false)
        ShaarliLocalLogFile.init(appContext)
    }

    fun setEnabled(context: Context, value: Boolean) {
        val appContext = context.applicationContext
        enabled = value
        appContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEBUG_ENABLED, value)
            .apply()
        ShaarliLocalLogFile.init(appContext)
        recordMemory("ShaarliDiagLog", "setEnabled=$value")
        ShaarliLocalLogFile.appendLine("ShaarliDiagLog", "setEnabled=$value")
    }

    fun jwt(message: String) {
        if (enabled) {
            val safeMessage = ShaarliLogSanitizer.sanitize(message)
            Log.d("ShaarliJwtDiag", safeMessage)
            recordMemory("ShaarliJwtDiag", safeMessage)
            ShaarliLocalLogFile.appendLine("ShaarliJwtDiag", safeMessage)
        }
    }

    fun http(message: String) {
        if (enabled) {
            val safeMessage = ShaarliLogSanitizer.sanitize(message)
            Log.d("ShaarliHttpDiag", safeMessage)
            recordMemory("ShaarliHttpDiag", safeMessage)
            ShaarliLocalLogFile.appendLine("ShaarliHttpDiag", safeMessage)
        }
    }

    fun diag(message: String) {
        if (enabled) {
            val safeMessage = ShaarliLogSanitizer.sanitize(message)
            Log.d("ShaarliDiag", safeMessage)
            recordMemory("ShaarliDiag", safeMessage)
            ShaarliLocalLogFile.appendLine("ShaarliDiag", safeMessage)
        }
    }
}