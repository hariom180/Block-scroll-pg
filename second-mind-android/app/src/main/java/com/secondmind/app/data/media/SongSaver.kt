package com.secondmind.app.data.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Puts a finished song where the phone's music player finds it: the Music folder, in a folder named after the playlist.
 * Android 10 and newer: through MediaStore (no permission needed). Older phones: the app's own Music folder.
 */
class SongSaver(context: Context) {
    private val app = context.applicationContext

    /** Where the songs of [folder] end up, in words for the person. */
    fun locationText(folder: String): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Music/Snag/$folder"
        else "${legacyDir(folder).absolutePath}"

    /** True when this song was already saved in an earlier run (so a repeated download skips it). */
    fun exists(folder: String, name: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cursor = app.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?",
                arrayOf(name, relative(folder) + "/"),
                null
            )
            cursor?.use { it.count > 0 } ?: false
        } else {
            File(legacyDir(folder), name).exists()
        }
    } catch (_: Exception) {
        false
    }

    /** Copies [file] in. The caller deletes [file] afterwards. */
    fun save(file: File, folder: String, name: String, format: SongFormat): Result<String> = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, format.mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relative(folder))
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
            Result.success(relative(folder))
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

    private fun relative(folder: String) = "Music/Snag/$folder"

    private fun legacyDir(folder: String): File =
        File(app.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: app.filesDir, "Snag/$folder")
}
