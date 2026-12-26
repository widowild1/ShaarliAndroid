package com.straangli.shaarli.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.straangli.shaarli.MainActivity
import com.straangli.shaarli.R

class SyncNotificationManager(context: Context) {
    private val appContext = context.applicationContext
    private val notificationManager = NotificationManagerCompat.from(appContext)

    init {
        // minSdk 26 : le canal de notification est toujours disponible.
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.sync_notification_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        appContext.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    fun notifySyncCompleted(count: Int) {
        val message = appContext.resources.getQuantityString(
            R.plurals.sync_notification_links_synchronized,
            count,
            count
        )
        showNotification(
            SYNC_COMPLETED_NOTIFICATION_ID,
            appContext.getString(R.string.sync_notification_completed_title),
            message
        )
    }

    fun notifySyncError(message: String) {
        showNotification(
            SYNC_ERROR_NOTIFICATION_ID,
            appContext.getString(R.string.sync_notification_error_title),
            message
        )
    }

    fun areNotificationsEnabled(): Boolean =
        notificationManager.areNotificationsEnabled() && hasNotificationPermission()

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun showNotification(id: Int, title: String, message: String) {
        if (!areNotificationsEnabled()) return

        val contentIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.shaarli_logo)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            notificationManager.notify(id, notification)
        } catch (_: SecurityException) {
            // The permission may have been revoked between the check and notify.
        }
    }

    private companion object {
        const val CHANNEL_ID = "sync_notifications"
        const val SYNC_COMPLETED_NOTIFICATION_ID = 1001
        const val SYNC_ERROR_NOTIFICATION_ID = 1002
    }
}
