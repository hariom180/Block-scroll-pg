package com.secondmind.app.data.media

import java.io.File
import java.net.URI

/** The sound of one video, saved as a small audio file, ready to send to Gemini. */
class AudioClip(val file: File, val mimeType: String) {
    val sizeBytes: Long get() = file.length()

    fun base64(): String = java.util.Base64.getEncoder().encodeToString(file.readBytes())

    fun delete() {
        runCatching { file.delete() }
    }

    companion object {
        /** Gemini takes at most 20 MB in one request; base64 adds a third, so the sound itself stays under this. */
        const val MAX_BYTES = 12L * 1024 * 1024

        fun mimeFor(extension: String): String = when (extension.lowercase()) {
            "aac" -> "audio/aac"
            "mp3" -> "audio/mp3"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "m4a" -> "audio/m4a"
            "mp4" -> "video/mp4"
            "webm" -> "audio/webm"
            else -> "audio/aac"
        }
    }
}

/** Which saved links are worth listening to. YouTube is not here: Gemini opens YouTube links by itself. */
object ReelSites {
    private val HOSTS = listOf(
        "instagram.com", "instagr.am", "facebook.com", "fb.watch", "fb.com",
        "twitter.com", "x.com", "reddit.com", "redd.it", "snapchat.com"
    )

    fun wantsAudio(sourcePlatform: String, url: String): Boolean {
        if (sourcePlatform == "YOUTUBE") return false
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        val host = runCatching { URI(url.trim()).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")
        if (host.isEmpty()) return false
        return HOSTS.any { host == it || host.endsWith(".$it") }
    }
}

/** The words of the "no sound" notification, so the person always knows why Gemini had only the link and notes. */
object ReelSoundNotice {
    const val TITLE = "Reel sound not available"

    /** Why no sound was even tried. */
    fun whyNotTried(fullEdition: Boolean): String =
        if (fullEdition) "Reel sound is switched off in Settings." else "This is the small edition of Snag, which cannot get reel sound."

    /** The notification text: the reason, then what Gemini used instead. */
    fun text(reason: String): String {
        val why = reason.trim().ifEmpty { "The sound could not be fetched." }
        val stop = if (why.last() in ".!?") "" else "."
        return "$why$stop Gemini used only the link and what you added."
    }
}

/** Where a reel is in its way to Gemini, for the progress notification. */
enum class AudioStage { STARTING, DOWNLOADING, CONVERTING, LISTENING }

object ReelProgressText {
    fun of(stage: AudioStage, percent: Int): String = when (stage) {
        AudioStage.STARTING -> "Getting ready…"
        AudioStage.DOWNLOADING -> "Getting the sound… ${percent.coerceIn(0, 100)}%"
        AudioStage.CONVERTING -> "Making the sound file…"
        AudioStage.LISTENING -> "Gemini is listening…"
    }

    /** Only a download has a real percentage; the other steps show a moving bar. */
    fun isMeasurable(stage: AudioStage): Boolean = stage == AudioStage.DOWNLOADING
}

sealed interface AudioFetchResult {
    data class Heard(val clip: AudioClip) : AudioFetchResult

    /** [reason] is already in plain words, safe to show on the card. */
    data class Missed(val reason: String) : AudioFetchResult
}

interface AudioFetcher {
    /** Blocking. Call off the main thread. Never throws: a failure comes back as [AudioFetchResult.Missed]. */
    fun fetch(itemId: String, url: String, onProgress: (AudioStage, Int) -> Unit = { _, _ -> }): AudioFetchResult

    /** Gets the newest yt-dlp, because Instagram and others change often. Blocking. */
    fun update(): Result<String>
}

/** Turns yt-dlp's technical errors into one plain sentence. */
object AudioFetchErrors {
    fun explain(raw: String?): String {
        val text = raw.orEmpty()
        val low = text.lowercase()
        return when {
            low.contains("login") || low.contains("log in") || low.contains("cookies") ||
                low.contains("empty media response") || low.contains("rate-limit") || low.contains("rate limit") ->
                "The site asks for a login for this post, so Snag could not listen to it."
            low.contains("private") || low.contains("not available") || low.contains("unavailable") ->
                "This video is private or no longer available."
            low.contains("unsupported url") || low.contains("no video") ->
                "There is no video in this link."
            low.contains("unable to download") || low.contains("urlopen") || low.contains("timed out") ||
                low.contains("name or service not known") || low.contains("network is unreachable") ->
                "Could not download the video. Check the internet and try again."
            text.isBlank() -> "Could not get the sound of this video."
            else -> "Could not get the sound: " + text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(120)
        }
    }
}
