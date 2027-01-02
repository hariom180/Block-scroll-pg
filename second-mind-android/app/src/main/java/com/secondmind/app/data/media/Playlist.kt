package com.secondmind.app.data.media

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/** What a downloaded song is saved as. MP3 plays on practically every device ever made. */
enum class SongFormat(
    val label: String,
    val hint: String,
    val extension: String,
    val mime: String,
    val kbps: Int
) {
    MP3_192("MP3 · 192 kbps", "Plays on every device. Best all-round choice.", "mp3", "audio/mpeg", 192),
    MP3_128("MP3 · 128 kbps", "Plays everywhere, files about a third smaller.", "mp3", "audio/mpeg", 128),
    M4A("M4A · original sound", "No conversion, so it is the quickest. Plays on phones, iPhones and PCs.", "m4a", "audio/mp4", 0);

    val isMp3: Boolean get() = extension == "mp3"
}

data class PlaylistSong(val id: String, val title: String)

data class PlaylistInfo(
    val id: String,
    val title: String,
    val songs: List<PlaylistSong>,
    /** Private, deleted or repeated entries that were left out. */
    val skipped: Int
)

object PlaylistLinks {
    /** A playlist can be huge; one run takes at most this many songs. */
    const val MAX_SONGS = 500

    private val LIST_ID = Regex("[?&]list=([A-Za-z0-9_-]{10,})")

    /** The playlist id inside a pasted YouTube / YouTube Music link, or a sentence saying what is wrong. */
    fun listId(text: String): Result<String> {
        val pasted = text.trim()
        val low = pasted.lowercase()
        if (!(low.contains("youtube.com") || low.contains("youtu.be"))) {
            return Result.failure(IllegalArgumentException("Paste a YouTube playlist link."))
        }
        val id = LIST_ID.find(pasted)?.groupValues?.get(1)
            ?: return Result.failure(IllegalArgumentException("That link has no playlist in it. Open the playlist itself and copy its link."))
        // "Mix" playlists (RD + a video) never end. YouTube Music's own playlists (RDCLAK…) are normal ones.
        if (id.startsWith("RD") && !id.startsWith("RDCLAK")) {
            return Result.failure(IllegalArgumentException("That is a YouTube Mix, which never ends. Pick a normal playlist."))
        }
        return Result.success(id)
    }

    fun address(listId: String): String = "https://www.youtube.com/playlist?list=$listId"

    fun songAddress(songId: String): String = "https://www.youtube.com/watch?v=$songId"
}

object SongNames {
    private val BAD = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val SPACES = Regex("\\s+")

    /** A title made safe to be a file or folder name on any device. */
    fun safe(text: String, fallback: String = "Song", max: Int = 90): String {
        val cleaned = text.replace(BAD, " ").replace(SPACES, " ").trim().trim('.').trim()
        val cut = if (cleaned.length > max) cleaned.take(max).trim() else cleaned
        return cut.ifBlank { fallback }
    }
}

/** Reads what `yt-dlp -J --flat-playlist` prints. */
object PlaylistJson {
    private val GONE = setOf("[private video]", "[deleted video]")
    private val NOT_FREE = setOf("private", "needs_auth", "subscriber_only", "premium_only")

    fun parse(raw: String, listId: String): Result<PlaylistInfo> {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return Result.failure(IllegalStateException("YouTube sent nothing readable for that playlist."))
        }
        val obj = try {
            JSONObject(raw.substring(start, end + 1))
        } catch (e: Exception) {
            return Result.failure(IllegalStateException("YouTube sent nothing readable for that playlist."))
        }
        val entries = obj.optJSONArray("entries")
            ?: return Result.failure(IllegalStateException("That link is not a playlist."))
        val songs = ArrayList<PlaylistSong>()
        val seen = HashSet<String>()
        var skipped = 0
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i)
            if (entry == null) {
                skipped++
                continue
            }
            val id = entry.text("id")
            val title = entry.text("title")
            val unavailable = title.lowercase() in GONE || entry.text("availability") in NOT_FREE
            if (id.isBlank() || unavailable || !seen.add(id)) {
                skipped++
                continue
            }
            songs += PlaylistSong(id, title.ifBlank { "Song ${songs.size + 1}" })
        }
        if (songs.isEmpty()) {
            return Result.failure(IllegalStateException("No songs could be read from that playlist. It may be private."))
        }
        return Result.success(
            PlaylistInfo(
                id = listId,
                title = obj.text("title").ifBlank { "YouTube playlist" },
                songs = songs,
                skipped = skipped
            )
        )
    }

    private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name, "").trim()
}

/** Plain-language reasons for a song or a playlist that did not come. */
object PlaylistErrors {
    fun explain(raw: String?): String {
        val text = raw.orEmpty()
        val low = text.lowercase()
        return when {
            low.contains("private video") -> "This song is private."
            low.contains("confirm your age") || low.contains("age-restricted") || low.contains("age restricted") ->
                "YouTube wants a login for this one (age limit)."
            low.contains("not a bot") -> "YouTube asked to prove you are not a robot. Try later or on another network."
            low.contains("in your country") || low.contains("geo") -> "This song is not available in your country."
            low.contains("video unavailable") || low.contains("has been removed") || low.contains("no longer available") ||
                low.contains("not available") -> "This video was removed or is not available."
            low.contains("429") || low.contains("too many requests") -> "YouTube is slowing you down. Wait a while and try again."
            low.contains("unable to download") || low.contains("urlopen") || low.contains("timed out") ||
                low.contains("name or service not known") || low.contains("network is unreachable") ->
                "The internet failed. Check it and try again."
            low.contains("ffmpeg") -> "The converter did not work on this song."
            text.isBlank() -> "YouTube would not give this song."
            else -> "Could not get it: " + text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(100)
        }
    }
}

/** Gets playlists and songs. The real one (yt-dlp) is in the full edition; the small edition has a stand-in. */
interface PlaylistDownloader {
    fun loadInfo(listId: String): Result<PlaylistInfo>

    /** Gets one song into [dir] as a finished audio file in [format]. [onPercent] reports 0..100. */
    fun fetchSong(songId: String, dir: File, format: SongFormat, onPercent: (Int) -> Unit): Result<File>

    /** Stops the song that is being fetched right now (its [fetchSong] then returns a failure). */
    fun cancelCurrent()
}

enum class PlaylistPhase { IDLE, LOADING, RUNNING, DONE, CANCELLED, PROBLEM }

data class PlaylistJobState(
    val phase: PlaylistPhase = PlaylistPhase.IDLE,
    val playlistTitle: String = "",
    val folder: String = "",
    val format: SongFormat = SongFormat.MP3_192,
    val total: Int = 0,
    val position: Int = 0,
    val songTitle: String = "",
    val percent: Int = 0,
    val saved: Int = 0,
    val already: Int = 0,
    val failed: Int = 0,
    val failedNotes: List<String> = emptyList(),
    val message: String? = null,
    val where: String = ""
) {
    val active: Boolean get() = phase == PlaylistPhase.LOADING || phase == PlaylistPhase.RUNNING

    /** How far the whole playlist is, 0..1. */
    val overall: Float
        get() = when {
            phase == PlaylistPhase.DONE -> 1f
            total <= 0 -> 0f
            else -> (((position - 1).coerceAtLeast(0) + percent.coerceIn(0, 100) / 100f) / total).coerceIn(0f, 1f)
        }
}

object PlaylistText {
    fun summary(state: PlaylistJobState): String {
        val parts = ArrayList<String>()
        parts += "${state.saved} saved"
        if (state.already > 0) parts += "${state.already} already there"
        if (state.failed > 0) parts += "${state.failed} failed"
        return parts.joinToString(" · ")
    }
}

/** What the playlist download is doing now, shared between the worker that runs it and the screen that shows it. */
class PlaylistJobs {
    private val _state = MutableStateFlow(PlaylistJobState())
    val state: StateFlow<PlaylistJobState> = _state.asStateFlow()

    @Volatile
    private var preview: PlaylistInfo? = null

    fun set(value: PlaylistJobState) {
        _state.value = value
    }

    fun update(change: (PlaylistJobState) -> PlaylistJobState) {
        _state.update(change)
    }

    /** The screen has already read the playlist; the worker reuses it instead of asking YouTube again. */
    fun keepPreview(info: PlaylistInfo) {
        preview = info
    }

    fun takePreview(listId: String): PlaylistInfo? {
        val kept = preview
        preview = null
        return kept?.takeIf { it.id == listId }
    }
}
