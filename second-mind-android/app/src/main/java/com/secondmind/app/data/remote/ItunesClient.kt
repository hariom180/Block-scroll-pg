package com.secondmind.app.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One result from Apple's open search: a film poster or a song's album cover. */
data class ItunesHit(
    val name: String,
    val artist: String,
    val album: String,
    val year: String,
    val artUrl: String,
    val pageUrl: String
)

/**
 * Apple's public search (itunes.apple.com/search): no key, no sign-up. Gives film posters and the cover of a song's album.
 * Used as a second source after IMDb for posters and as the first source for song covers.
 */
class ItunesClient(
    private val baseUrl: String = "https://itunes.apple.com"
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    /** A film's poster, or null. Throws [IOException] when Apple could not be reached. */
    fun moviePoster(name: String, year: String = ""): ItunesHit? {
        val hits = search(name, "movie", "movie", "us")
        return pickMovie(name, year, hits)
    }

    /** A song's cover. [title] and [artist] come from a label like "Kesariya – Arijit Singh". */
    fun song(title: String, artist: String): ItunesHit? {
        val hits = search("$title $artist".trim(), "music", "song", "in")
        return pickSong(title, artist, hits) ?: if (artist.isNotBlank()) pickSong(artist, title, hits) else null
    }

    private fun search(term: String, media: String, entity: String, country: String): List<ItunesHit> {
        val url = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("search")
            .addQueryParameter("term", term.take(150))
            .addQueryParameter("media", media)
            .addQueryParameter("entity", entity)
            .addQueryParameter("country", country)
            .addQueryParameter("limit", "8")
            .build()
        val request = Request.Builder().url(url).header("User-Agent", "Snag-Android/1.0").build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Apple search answered ${response.code}")
            return parse(text)
        }
    }

    companion object {
        fun parse(raw: String): List<ItunesHit> {
            val results = try {
                JSONObject(raw).optJSONArray("results")
            } catch (e: JSONException) {
                null
            } ?: return emptyList()
            val out = ArrayList<ItunesHit>()
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                val name = o.optString("trackName", "").trim()
                val art = o.optString("artworkUrl100", "").trim()
                if (name.isEmpty() || !art.startsWith("https://")) continue
                out += ItunesHit(
                    name = name,
                    artist = o.optString("artistName", "").trim(),
                    album = o.optString("collectionName", "").trim(),
                    year = o.optString("releaseDate", "").take(4),
                    artUrl = art,
                    pageUrl = o.optString("trackViewUrl", "").trim()
                )
            }
            return out
        }

        /** Apple's pictures come as ".../100x100bb.jpg" and can be asked for at another size by changing those numbers. */
        fun resize(url: String, width: Int, height: Int = width): String =
            url.replace(Regex("""/\d+x\d+(bb|cc|sr)?\.(jpg|png)$""")) { "/${width}x${height}${it.groupValues[1].ifEmpty { "bb" }}.${it.groupValues[2]}" }

        private fun squash(text: String): String {
            val s = text.lowercase().replace(Regex("""\(.*?\)|\[.*?\]"""), " ").filter { it.isLetterOrDigit() }
            return if (s.startsWith("the") && s.length > 3) s.removePrefix("the") else s
        }

        fun pickMovie(name: String, year: String, hits: List<ItunesHit>): ItunesHit? {
            val want = squash(name)
            if (want.isEmpty()) return null
            val good = hits.filter { squash(it.name) == want }
            if (good.isEmpty()) return null
            return good.firstOrNull { year.isNotBlank() && it.year == year } ?: good.first()
        }

        /** The hit whose title is the song's and whose artist shares a word with the wanted artist (when one is known). */
        fun pickSong(title: String, artist: String, hits: List<ItunesHit>): ItunesHit? {
            val want = squash(title)
            if (want.isEmpty()) return null
            val artistWords = artist.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length > 2 }
            val titled = hits.filter {
                val got = squash(it.name)
                got == want || got.startsWith(want) || want.startsWith(got) && got.length >= 4
            }
            if (titled.isEmpty()) return null
            // The song with exactly this title comes before one that only starts with it ("Kesariya" before "Kesariya Remix").
            val ordered = titled.filter { squash(it.name) == want } + titled.filter { squash(it.name) != want }
            if (artistWords.isEmpty()) return ordered.first()
            return ordered.firstOrNull { h -> artistWords.any { h.artist.lowercase().contains(it) } }
        }
    }
}
