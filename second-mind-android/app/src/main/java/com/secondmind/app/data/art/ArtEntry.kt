package com.secondmind.app.data.art

import org.json.JSONArray
import org.json.JSONObject

/**
 * The picture (and direct link) found for one song or one app, kept on the phone so each is looked up once.
 * For a song [imageUrl] is its cover and [linkUrl] its YouTube video; for an app [imageUrl] is its Play Store icon.
 * An entry with nothing found is asked again after a day.
 */
data class ArtEntry(
    val key: String,
    val imageUrl: String,
    val linkUrl: String,
    val title: String,
    val subtitle: String,
    val checkedAt: Long
) {
    val hasImage: Boolean get() = imageUrl.isNotBlank()

    /** Nothing more to find: a picture (and, for a song, its video). */
    val complete: Boolean get() = hasImage && (!key.startsWith(ArtKeys.SONG_PREFIX) || linkUrl.isNotBlank())

    fun isStale(now: Long): Boolean = !complete && now - checkedAt > RETRY_AFTER_MS

    companion object {
        const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000
        const val MAX_KEPT = 600

        fun toJson(all: Collection<ArtEntry>): String {
            val arr = JSONArray()
            all.sortedByDescending { it.checkedAt }.take(MAX_KEPT).forEach {
                arr.put(
                    JSONObject().put("k", it.key).put("i", it.imageUrl).put("l", it.linkUrl)
                        .put("t", it.title).put("s", it.subtitle).put("c", it.checkedAt)
                )
            }
            return arr.toString()
        }

        fun fromJson(raw: String?): Map<String, ArtEntry> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
                    val key = o.optString("k", "")
                    if (key.isEmpty()) null
                    else ArtEntry(
                        key = key,
                        imageUrl = o.optString("i", ""),
                        linkUrl = o.optString("l", ""),
                        title = o.optString("t", ""),
                        subtitle = o.optString("s", ""),
                        checkedAt = o.optLong("c", 0L)
                    )
                }.associateBy { it.key }
            }.getOrDefault(emptyMap())
        }
    }
}

/** Where song covers and app icons are kept on the phone. */
interface ArtStore {
    fun art(key: String): ArtEntry?
    fun putArt(entry: ArtEntry)
}

/** Looks a song up by its label ("Kesariya – Arijit Singh"). May throw [java.io.IOException] when the internet is not there. */
fun interface SongLookup {
    fun find(label: String): ArtEntry?
}

object ArtKeys {
    const val SONG_PREFIX = "song:"
    const val APP_PREFIX = "app:"

    private fun squash(text: String): String = text.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), "")

    fun song(label: String): String = SONG_PREFIX + squash(label)
    fun app(packageName: String): String = APP_PREFIX + packageName.trim().lowercase()
}

/** "Kesariya – Arijit Singh" gives title "Kesariya" and artist "Arijit Singh". */
object SongNames {
    private val separators = listOf(" – ", " — ", " - ", " | ", " by ", " By ", " ft. ")

    fun parse(label: String): Pair<String, String> {
        val clean = label.trim().replace(Regex("""\s+"""), " ")
        for (sep in separators) {
            val i = clean.indexOf(sep)
            if (i > 0) {
                val title = clean.substring(0, i).trim()
                val artist = clean.substring(i + sep.length).trim()
                if (title.isNotEmpty()) return title to artist
            }
        }
        return clean to ""
    }
}
