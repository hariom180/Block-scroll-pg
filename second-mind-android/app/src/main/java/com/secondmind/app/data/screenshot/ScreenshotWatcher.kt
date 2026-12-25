package com.secondmind.app.data.screenshot

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.secondmind.app.R
import com.secondmind.app.SecondMindApp
import com.secondmind.app.share.ShareReceiverActivity
import java.util.concurrent.TimeUnit

/**
 * Offers to save a screenshot right after it is taken: a small "Save to Snag?" notification.
 *
 * Nothing runs all the time. Android wakes [ScreenshotWorker] only when a new picture lands in the gallery,
 * the worker looks at the newest screenshot only, and then waits for the next one.
 */
object ScreenshotWatcher {
    private const val WORK_NAME = "screenshot-watch"
    private const val CHANNEL_ID = "screenshot-prompt"
    private const val NOTIFICATION_ID = 4107
    private const val PREFS = "screenshot_watch"
    private const val KEY_LAST_ID = "last_offered_id"

    /** What the person must allow for this to work. */
    fun requiredPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun hasAccess(context: Context): Boolean =
        requiredPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** Starts (or restarts) the wait for the next new picture. */
    fun schedule(context: Context) = enqueue(context, ExistingWorkPolicy.REPLACE)

    /** Called by the worker itself when it is done, so the wait continues. */
    internal fun rearm(context: Context) = enqueue(context, ExistingWorkPolicy.APPEND_OR_REPLACE)

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    private fun enqueue(context: Context, policy: ExistingWorkPolicy) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(1, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(4, TimeUnit.SECONDS)
            .build()
        val request = OneTimeWorkRequestBuilder<ScreenshotWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    /** Looks for a screenshot taken in the last half minute that was not offered yet, and offers it. */
    internal fun offerNewestScreenshot(context: Context) {
        val found = newestFreshScreenshot(context) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_LAST_ID, -1L) == found.first) return
        prefs.edit().putLong(KEY_LAST_ID, found.first).apply()
        postPrompt(context, found.second)
    }

    private fun newestFreshScreenshot(context: Context): Pair<Long, Uri>? {
        val pathColumn =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, pathColumn)
        val since = System.currentTimeMillis() / 1000 - 30
        val cursor = context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Images.Media.DATE_ADDED} >= ?",
            arrayOf(since.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        ) ?: return null
        cursor.use { c ->
            val idIndex = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIndex = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val pathIndex = c.getColumnIndexOrThrow(pathColumn)
            var looked = 0
            while (c.moveToNext() && looked < 10) {
                looked++
                val name = c.getString(nameIndex).orEmpty()
                val path = c.getString(pathIndex).orEmpty()
                if (name.contains("screenshot", ignoreCase = true) || path.contains("screenshot", ignoreCase = true)) {
                    val id = c.getLong(idIndex)
                    return id to ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                }
            }
        }
        return null
    }

    private fun postPrompt(context: Context, uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Screenshot prompt", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Offers to save a screenshot to Snag right after you take it"
                setSound(null, null)
                enableVibration(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val open = Intent(context, ShareReceiverActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Screenshot", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pending = PendingIntent.getActivity(
            context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_snag_mark)
            .setContentTitle("Save this screenshot to Snag?")
            .setContentText("Tap to add it to your vault.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setTimeoutAfter(20_000L)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications were switched off in the meantime: nothing to show.
        }
    }
}

class ScreenshotWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SecondMindApp
        // Switched off, or access taken away: do nothing and do not wait for the next picture.
        if (!app.container.preferences.settings.value.screenshotPrompt || !ScreenshotWatcher.hasAccess(applicationContext)) {
            return Result.success()
        }
        runCatching { ScreenshotWatcher.offerNewestScreenshot(applicationContext) }
        ScreenshotWatcher.rearm(applicationContext)
        return Result.success()
    }
}
