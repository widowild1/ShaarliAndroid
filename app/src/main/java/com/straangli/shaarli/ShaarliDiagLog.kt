package com.straangli.shaarli

import android.util.Log

object ShaarliDiagLog {
    @Volatile
    var enabled: Boolean = BuildConfig.DEBUG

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
}