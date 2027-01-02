package com.secondmind.app.data.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** A title made safe to be a file name on any device. */
object FileNames {
    private val BAD = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val SPACES = Regex("\\s+")

    fun safe(text: String, fallback: String = "Sound", max: Int = 90): String {
        val cleaned = text.replace(BAD, " ").replace(SPACES, " ").trim().trim('.').trim()
        val cut = if (cleaned.length > max) cleaned.take(max).trim() else cleaned
        return cut.ifBlank { fallback }
    }
}

/**
 * Keeps a finished sound file where the phone's music player finds it: Music/Snag/<folder>.
 * Android 10 and newer: through MediaStore (no permission needed). Older phones: the app's own Music folder.
 */
class SoundSaver(context: Context) {
    private val app = context.applicationContext

    /** Where the files of [folder] end up, in words for the person. */
    fun locationText(folder: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Music/Snag/$folder" else legacyDir(folder).absolutePath

    /** Copies [file] in. The caller deletes [file] afterwards. Returns where it went. */
    fun save(file: File, folder: String, name: String, mime: String): Result<String> = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Snag/$folder")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = app.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("The phone would not make the file")
            try {
                val out = resolver.openOutputStream(uri) ?: error("Could not open the new file")
                out.use { stream -> file.inputStream().use { it.copyTo(stream) } }
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            Result.success("Music/Snag/$folder")
        } else {
            val dir = legacyDir(folder).apply { mkdirs() }
            val target = File(dir, name)
            file.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(app, arrayOf(target.absolutePath), null, null)
            Result.success(dir.absolutePath)
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun legacyDir(folder: String): File =
        File(app.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: app.filesDir, "Snag/$folder")
}
