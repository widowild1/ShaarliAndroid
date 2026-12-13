package com.straangli.shaarli

import android.content.Context
import android.util.Log

object ShaarliDiagLog {
    private const val PREFS_NAME = "shaarli_diag_prefs"
    private const val KEY_DEBUG_ENABLED = "diag_debug_enabled"

    @Volatile
    var enabled: Boolean = false
        private set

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
        ShaarliLocalLogFile.appendLine("ShaarliDiagLog", "setEnabled=$value")
    }

    fun jwt(message: String) {
        if (enabled) {
            Log.d("ShaarliJwtDiag", message)
            ShaarliLocalLogFile.appendLine("ShaarliJwtDiag", message)
        }
    }

    fun http(message: String) {
        if (enabled) {
            Log.d("ShaarliHttpDiag", message)
            ShaarliLocalLogFile.appendLine("ShaarliHttpDiag", message)
        }
    }

    fun diag(message: String) {
        if (enabled) {
            Log.d("ShaarliDiag", message)
            ShaarliLocalLogFile.appendLine("ShaarliDiag", message)
        }
    }
}