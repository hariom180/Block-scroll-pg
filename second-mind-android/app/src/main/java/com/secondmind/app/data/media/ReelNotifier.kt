package com.secondmind.app.data.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.secondmind.app.MainActivity
import com.secondmind.app.R

/**
 * The small progress notification shown while a reel's sound is fetched and Gemini listens.
 * It is quiet, cannot be swiped away while it runs, and disappears when the work is done.
 * If notifications are not allowed, it silently does nothing.
 */
class ReelNotifier(context: Context) {
    private val app = context.applicationContext
    private val manager: NotificationManager = app.getSystemService(NotificationManager::class.java)
    private var lastStage: AudioStage? = null
    private var lastPercent = -1
    private var lastAt = 0L

    fun update(stage: AudioStage, percent: Int) {
        val now = System.currentTimeMillis()
        val changedStep = stage != lastStage
        // Same step: only a new percentage, and not more than about twice a second.
        if (!changedStep && (percent == lastPercent || now - lastAt < 500)) return
        lastStage = stage
        lastPercent = percent
        lastAt = now
        try {
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Reel sound", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows progress while Snag listens to a reel you saved"
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            val open = PendingIntent.getActivity(
                app, 2,
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val measurable = ReelProgressText.isMeasurable(stage)
            val notification = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_snag_mark)
                .setContentTitle("Snag is listening to a reel")
                .setContentText(ReelProgressText.of(stage, percent))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setProgress(100, if (measurable) percent.coerceIn(0, 100) else 0, !measurable)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Notifications are only a courtesy; the save goes on without them.
        }
    }

    fun finish() {
        try {
            manager.cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
        }
        lastStage = null
        lastPercent = -1
    }

    private companion object {
        const val CHANNEL_ID = "reel-sound"
        const val NOTIFICATION_ID = 4108
    }
}
