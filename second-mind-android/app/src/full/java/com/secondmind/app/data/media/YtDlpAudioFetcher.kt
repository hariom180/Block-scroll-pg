package com.secondmind.app.data.media

import android.content.Context
import com.secondmind.app.data.local.AiLogEntry
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Gets only the sound of a reel, on the phone, with yt-dlp (no server, nothing uploaded except to Gemini later).
 * The file is tiny (about 1 MB a minute), is deleted right after Gemini has listened, and a video longer than
 * five minutes is skipped. Every failure becomes a plain sentence and the save carries on without sound.
 */
class YtDlpAudioFetcher(
    context: Context,
    private val onLog: (AiLogEntry) -> Unit = {}
) : AudioFetcher {
    private val app = context.applicationContext
    private val lock = Any()
    private var ready = false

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

    override fun fetch(itemId: String, url: String, onProgress: (AudioStage, Int) -> Unit): AudioFetchResult {
        val startedAt = System.currentTimeMillis()
        // A broken notification must never break a save.
        fun report(stage: AudioStage, percent: Int) {
            try {
                onProgress(stage, percent)
            } catch (_: Exception) {
            }
        }
        report(AudioStage.STARTING, 0)
        val problem = start()
        if (problem != null) {
            log(startedAt, -1, problem)
            return AudioFetchResult.Missed(problem)
        }

        val dir = File(app.cacheDir, "reel-audio").apply { mkdirs() }
        clean(dir, itemId)
        try {
            val request = YoutubeDLRequest(url.trim())
            request.addOption("--no-playlist")
            request.addOption("--no-warnings")
            request.addOption("--no-cache-dir")
            request.addOption("--no-mtime")
            request.addOption("--socket-timeout", "20")
            request.addOption("--retries", "2")
            request.addOption("--max-filesize", "40M")
            request.addOption("--match-filter", "duration<=?$MAX_SECONDS")
            request.addOption("-x")
            request.addOption("--audio-format", "aac")
            request.addOption("-o", File(dir, "$itemId.%(ext)s").absolutePath)
            YoutubeDL.getInstance().execute(request) { progress, _, line ->
                if (line.contains("[ExtractAudio]") || line.contains("[ffmpeg]") || line.contains("[Fixup")) {
                    report(AudioStage.CONVERTING, 100)
                } else if (progress >= 0f && progress <= 100f) {
                    report(AudioStage.DOWNLOADING, progress.toInt())
                }
            }
        } catch (e: Exception) {
            val why = AudioFetchErrors.explain(e.message)
            log(startedAt, 1, why)
            clean(dir, itemId)
            return AudioFetchResult.Missed(why)
        } catch (e: Throwable) {
            val why = "yt-dlp stopped unexpectedly (${e.javaClass.simpleName})."
            log(startedAt, -1, why)
            clean(dir, itemId)
            return AudioFetchResult.Missed(why)
        }

        val sound = dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("$itemId.") && it.extension.lowercase() in AUDIO_EXTENSIONS }
            ?.maxByOrNull { it.length() }
        // Whatever else yt-dlp left behind (the video, half files) is not needed.
        dir.listFiles()?.filter { it.name.startsWith("$itemId.") && it != sound }?.forEach { runCatching { it.delete() } }

        if (sound == null || sound.length() == 0L) {
            val why = "No sound was saved. The video may be longer than ${MAX_SECONDS / 60} minutes."
            log(startedAt, 1, why)
            return AudioFetchResult.Missed(why)
        }
        if (sound.length() > AudioClip.MAX_BYTES) {
            sound.delete()
            val why = "The sound is too big to send (over ${AudioClip.MAX_BYTES / (1024 * 1024)} MB)."
            log(startedAt, 1, why)
            return AudioFetchResult.Missed(why)
        }
        log(startedAt, 200, "Heard ${sound.length() / 1024} KB of sound")
        return AudioFetchResult.Heard(AudioClip(sound, AudioClip.mimeFor(sound.extension)))
    }

    override fun update(): Result<String> {
        val problem = start()
        if (problem != null) return Result.failure(IllegalStateException(problem))
        return try {
            Result.success("yt-dlp update: ${YoutubeDL.getInstance().updateYoutubeDL(app)}")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Could not update yt-dlp: ${e.message.orEmpty().take(120)}"))
        }
    }

    private fun clean(dir: File, itemId: String) {
        dir.listFiles()?.filter { it.name.startsWith("$itemId.") }?.forEach { runCatching { it.delete() } }
    }

    private fun log(startedAt: Long, code: Int, note: String) {
        onLog(AiLogEntry(startedAt, "yt-dlp", code, System.currentTimeMillis() - startedAt, note))
    }

    companion object {
        /** True in the full edition, which carries yt-dlp. */
        const val AVAILABLE = true
        const val MAX_SECONDS = 300
        private val AUDIO_EXTENSIONS = setOf("aac", "m4a", "mp3", "ogg", "opus", "wav", "flac", "webm")
    }
}
