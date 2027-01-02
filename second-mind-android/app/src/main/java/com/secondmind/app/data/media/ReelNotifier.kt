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

    /**
     * Tells the person that a reel's sound was not there for Gemini, and why. It stays in the notification list
     * (one for each reel) until swiped away, quietly, and disappears by itself after a day.
     */
    fun missed(itemId: String, reason: String) {
        try {
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannel(MISSED_CHANNEL_ID, "Reel sound problems", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Tells you when Snag could not get the sound of a reel you saved"
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            val open = PendingIntent.getActivity(
                app, 4,
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val text = ReelSoundNotice.text(reason)
            val notification = NotificationCompat.Builder(app, MISSED_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_snag_mark)
                .setContentTitle(ReelSoundNotice.TITLE)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(24L * 60 * 60 * 1000)
                .setSilent(true)
                .build()
            manager.notify(MISSED_BASE_ID + (itemId.hashCode() and 0xFFFF), notification)
        } catch (_: Exception) {
            // Only a courtesy; the save goes on without it.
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
        const val MISSED_CHANNEL_ID = "reel-sound-missed"
        const val MISSED_BASE_ID = 100_000
    }
}
