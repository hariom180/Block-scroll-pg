package com.secondmind.app.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One video from a YouTube search page. */
data class YouTubeVideo(val id: String, val title: String, val channel: String) {
    val url: String get() = watchUrl(id)
    val thumbnail: String get() = "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    companion object {
        fun watchUrl(id: String) = "https://www.youtube.com/watch?v=$id"
    }
}

/**
 * Finds the one video of a song. YouTube has no free key-less search, so this reads the public search page the way a
 * browser does and takes the best video whose title carries the song's name. If the page changes or cannot be read,
 * the answer is just "none" and the app shows a YouTube search link instead.
 */
class YouTubeClient(
    private val baseUrl: String = "https://www.youtube.com"
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Null when no video clearly is the song. Throws [IOException] when YouTube could not be reached. */
    fun findSong(title: String, artist: String): YouTubeVideo? {
        val term = "$title $artist".trim()
        if (term.isEmpty()) return null
        val url = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("results")
            .addQueryParameter("search_query", "$term official audio".take(150))
            .addQueryParameter("sp", "EgIQAQ==") // videos only (no channels, playlists or shorts shelves)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ImdbClient.BROWSER_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cookie", "CONSENT=YES+1; SOCS=CAI")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("YouTube answered ${response.code}")
            return best(title, artist, parse(text))
        }
    }

    companion object {
        private val ID = Regex("""^[A-Za-z0-9_-]{11}$""")
        private val DATA_START = Regex("""ytInitialData\s*=\s*""")
        private val RENDERER_ID = Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"")

        private val BAD_WORDS = listOf("cover", "remix", "reaction", "karaoke", "slowed", "reverb", "8d", "nightcore", "tutorial", "status", "shorts", "mashup", "ringtone")

        /** Videos in the order YouTube lists them. Reads the page's data block; if that fails, only the video ids are taken. */
        fun parse(html: String): List<YouTubeVideo> {
            val fromData = runCatching { fromData(html) }.getOrDefault(emptyList())
            if (fromData.isNotEmpty()) return fromData
            return RENDERER_ID.findAll(html).map { it.groupValues[1] }.distinct().take(8).map { YouTubeVideo(it, "", "") }.toList()
        }

        private fun fromData(html: String): List<YouTubeVideo> {
            val start = DATA_START.find(html) ?: return emptyList()
            val json = extractObject(html, start.range.last + 1) ?: return emptyList()
            val root = try {
                JSONObject(json)
            } catch (e: JSONException) {
                return emptyList()
            }
            val out = ArrayList<YouTubeVideo>()
            collect(root, out, 0)
            return out.distinctBy { it.id }.take(10)
        }

        /** The text of one {...} block starting at [from], found by counting braces (skipping braces inside strings). */
        private fun extractObject(text: String, from: Int): String? {
            if (from >= text.length || text[from] != '{') return null
            var depth = 0
            var inString = false
            var i = from
            while (i < text.length) {
                val c = text[i]
                if (inString) {
                    if (c == '\\') i++ else if (c == '"') inString = false
                } else when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(from, i + 1)
                    }
                }
                i++
            }
            return null
        }

        private fun collect(node: Any?, out: MutableList<YouTubeVideo>, depth: Int) {
            if (depth > 40 || out.size >= 12) return
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("videoRenderer")
                    if (renderer != null) {
                        val id = renderer.optString("videoId", "")
                        if (ID.matches(id)) out += YouTubeVideo(id, text(renderer.optJSONObject("title")), text(renderer.optJSONObject("ownerText")))
                    } else {
                        val keys = node.keys()
                        while (keys.hasNext()) collect(node.opt(keys.next()), out, depth + 1)
                    }
                }
                is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), out, depth + 1)
            }
        }

        private fun text(node: JSONObject?): String {
            if (node == null) return ""
            node.optString("simpleText", "").takeIf { it.isNotBlank() }?.let { return it }
            val runs = node.optJSONArray("runs") ?: return ""
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text", "").orEmpty() }
        }

        private fun words(text: String): List<String> =
            text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }

        /**
         * The video that is this song. Its title must carry the song's name (every word); an official-looking upload by the
         * artist ranks first, covers, remixes and reactions are passed over. With titles unknown (page changed) the first video is used.
         */
        fun best(title: String, artist: String, videos: List<YouTubeVideo>): YouTubeVideo? {
            if (videos.isEmpty()) return null
            if (videos.all { it.title.isBlank() }) return videos.first()
            val songWords = words(title).filter { it.length > 1 }.ifEmpty { words(title) }
            if (songWords.isEmpty()) return null
            val artistWords = words(artist).filter { it.length > 2 }
            val scored = videos.mapIndexedNotNull { i, v ->
                val t = v.title.lowercase()
                val titleWords = words(v.title)
                if (!songWords.all { it in titleWords }) return@mapIndexedNotNull null
                var score = 100 - i * 3
                val hay = t + " " + v.channel.lowercase()
                if (artistWords.any { it in hay }) score += 25
                if ("official" in hay || "vevo" in hay || "t-series" in hay || "topic" in hay) score += 15
                if (BAD_WORDS.any { it in titleWords && it !in songWords }) score -= 60
                if ("live" in titleWords && "live" !in songWords) score -= 15
                if ("lyric" in t || "lyrics" in t) score -= 5
                score to v
            }
            return scored.maxByOrNull { it.first }?.second
        }
    }
}
