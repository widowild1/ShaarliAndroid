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
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        enabled = prefs.getBoolean(KEY_DEBUG_ENABLED, false)
    }

    fun setEnabled(context: Context, value: Boolean) {
        enabled = value
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEBUG_ENABLED, value)
            .apply()
    }

    fun jwt(message: String) {
        if (enabled) {
            Log.d("ShaarliJwtDiag", message)
        }
    }

    fun http(message: String) {
        if (enabled) {
            Log.d("ShaarliHttpDiag", message)
        }
    }

    fun diag(message: String) {
        if (enabled) {
            Log.d("ShaarliDiag", message)
        }
    }
}