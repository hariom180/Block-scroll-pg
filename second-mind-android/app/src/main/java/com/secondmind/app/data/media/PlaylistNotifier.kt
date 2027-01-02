package com.secondmind.app.data.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.secondmind.app.MainActivity
import com.secondmind.app.R

/**
 * The notification shown while a playlist downloads (it keeps the download alive in the background),
 * and the short summary left behind when it ends. If notifications are not allowed the download still runs.
 */
class PlaylistNotifier(context: Context) {
    private val app = context.applicationContext
    private val manager: NotificationManager = app.getSystemService(NotificationManager::class.java)
    private var lastText = ""
    private var lastPercent = -1
    private var lastAt = 0L

    private fun channel() {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Playlist downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows progress while Snag saves a YouTube playlist as songs"
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun open(): PendingIntent = PendingIntent.getActivity(
        app, 3,
        Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun progressNotification(title: String, text: String, percent: Int, indeterminate: Boolean): Notification =
        NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_snag_mark)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .build()

    /** What the worker hands to Android so the download may keep going with the screen off. */
    fun foregroundInfo(title: String, text: String): ForegroundInfo {
        try {
            channel()
        } catch (_: Exception) {
        }
        val notification = progressNotification(title, text, 0, true)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    fun update(playlist: String, position: Int, total: Int, song: String, percent: Int) {
        val now = System.currentTimeMillis()
        val text = "Song $position of $total · $song"
        val overall = if (total <= 0) 0 else (((position - 1).coerceAtLeast(0) * 100 + percent.coerceIn(0, 100)) / total)
        if (text == lastText && (overall == lastPercent || now - lastAt < 700)) return
        lastText = text
        lastPercent = overall
        lastAt = now
        try {
            if (!manager.areNotificationsEnabled()) return
            manager.notify(NOTIFICATION_ID, progressNotification(playlist, text, overall, false))
        } catch (_: Exception) {
        }
    }

    /** The last message: stays until the person swipes it away. */
    fun done(title: String, text: String) {
        try {
            if (!manager.areNotificationsEnabled()) return
            channel()
            val notification = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_snag_mark)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open())
                .setAutoCancel(true)
                .setSilent(true)
                .build()
            manager.notify(DONE_ID, notification)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val CHANNEL_ID = "playlist-download"
        const val NOTIFICATION_ID = 4120
        const val DONE_ID = 4121
    }
}
