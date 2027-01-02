package com.secondmind.app.data.media

import android.content.Context
import com.secondmind.app.data.local.AiLogEntry
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Saves whole YouTube playlists as songs, on the phone, with yt-dlp. ffmpeg (inside the full edition) turns the sound
 * into MP3, and puts the title, artist and cover picture into the file. If the cover or the tags fail, the song is
 * tried once more without them, so one odd video never costs the song.
 */
class YtDlpPlaylist(
    context: Context,
    private val onLog: (AiLogEntry) -> Unit = {}
) : PlaylistDownloader {
    private val app = context.applicationContext
    private val lock = Any()
    private var ready = false

    @Volatile
    private var currentProcess: String? = null

    /** Starts yt-dlp and ffmpeg the first time (unpacks them, a few seconds). Null = ready, else why not. */
    private fun start(): String? = synchronized(lock) {
        if (ready) {
            null
        } else {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                ready = true
                null
            } catch (e: Throwable) {
                "yt-dlp could not start on this phone (${e.message.orEmpty().take(100)})."
            }
        }
    }

    override fun loadInfo(listId: String): Result<PlaylistInfo> {
        val startedAt = System.currentTimeMillis()
        val problem = start()
        if (problem != null) return Result.failure(IllegalStateException(problem))
        return try {
            val request = YoutubeDLRequest(PlaylistLinks.address(listId))
            request.addOption("-J")
            request.addOption("--flat-playlist")
            request.addOption("--no-warnings")
            request.addOption("--no-cache-dir")
            request.addOption("--playlist-end", PlaylistLinks.MAX_SONGS.toString())
            request.addOption("--socket-timeout", "20")
            request.addOption("--retries", "2")
            val out = YoutubeDL.getInstance().execute(request).out
            PlaylistJson.parse(out, listId)
        } catch (e: Throwable) {
            val why = PlaylistErrors.explain(e.message)
            log(startedAt, 1, "Playlist list failed: $why")
            Result.failure(IllegalStateException(why))
        }
    }

    override fun fetchSong(songId: String, dir: File, format: SongFormat, onPercent: (Int) -> Unit): Result<File> {
        val startedAt = System.currentTimeMillis()
        val problem = start()
        if (problem != null) return Result.failure(IllegalStateException(problem))
        dir.mkdirs()
        clean(dir, songId)

        var lastError: String? = null
        // First with the cover picture and tags; if that trips, the plain song.
        for (decorated in listOf(true, false)) {
            try {
                download(songId, dir, format, decorated, onPercent)
                val song = find(dir, songId, format)
                if (song != null) {
                    log(startedAt, 200, "Song saved (${song.length() / 1024} KB ${format.extension})")
                    return Result.success(song)
                }
                lastError = "No audio file was made."
            } catch (e: Throwable) {
                lastError = e.message
            }
            clean(dir, songId)
            // Stopped by the person: do not start the plain try.
            if (currentProcess == null && stopped) break
        }
        val why = PlaylistErrors.explain(lastError)
        log(startedAt, 1, "Song failed: $why")
        return Result.failure(IllegalStateException(why))
    }

    @Volatile
    private var stopped = false

    override fun cancelCurrent() {
        stopped = true
        val id = currentProcess ?: return
        try {
            YoutubeDL.getInstance().destroyProcessById(id)
        } catch (_: Throwable) {
        }
    }

    private fun download(songId: String, dir: File, format: SongFormat, decorated: Boolean, onPercent: (Int) -> Unit) {
        val request = YoutubeDLRequest(PlaylistLinks.songAddress(songId))
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--no-cache-dir")
        request.addOption("--no-mtime")
        request.addOption("--socket-timeout", "20")
        request.addOption("--retries", "3")
        request.addOption(
            "-f",
            if (format.isMp3) "bestaudio/best" else "bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]/bestaudio/best"
        )
        request.addOption("-x")
        request.addOption("--audio-format", format.extension)
        if (format.isMp3) request.addOption("--audio-quality", "${format.kbps}K")
        if (decorated) {
            request.addOption("--embed-metadata")
            request.addOption("--embed-thumbnail")
            request.addOption("--convert-thumbnails", "jpg")
        }
        request.addOption("-o", File(dir, "$songId.%(ext)s").absolutePath)

        val process = "song-$songId-${System.nanoTime()}"
        stopped = false
        currentProcess = process
        try {
            YoutubeDL.getInstance().execute(request, process) { progress, _, _ ->
                if (progress >= 0f && progress <= 100f) onPercent(progress.toInt())
            }
        } finally {
            currentProcess = null
        }
    }

    private fun find(dir: File, songId: String, format: SongFormat): File? =
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("$songId.") && it.extension.equals(format.extension, ignoreCase = true) && it.length() > 0 }
            ?.maxByOrNull { it.length() }

    private fun clean(dir: File, songId: String) {
        dir.listFiles()?.filter { it.name.startsWith("$songId.") }?.forEach { runCatching { it.delete() } }
    }

    private fun log(startedAt: Long, code: Int, note: String) {
        onLog(AiLogEntry(startedAt, "yt-dlp", code, System.currentTimeMillis() - startedAt, note))
    }
}
