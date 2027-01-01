package com.secondmind.app.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One film or show from IMDb's own search box suggestions: its title page and its poster. */
data class ImdbTitle(
    val id: String,
    val title: String,
    val year: String,
    val kind: String,
    val cast: String,
    val posterUrl: String,
    val rank: Int
) {
    val pageUrl: String get() = "https://www.imdb.com/title/$id/"

    /** "2010 · Leonardo DiCaprio, Joseph Gordon-Levitt" */
    val blurb: String get() = listOf(year, cast).filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * Finds a film's IMDb page and poster through the same address IMDb's search box uses while you type.
 * No key and no sign-up. It is not a documented API, so every answer is checked (the title must be the film's own name)
 * and a failure is just "no answer from IMDb": the other sources take over.
 */
class ImdbClient(
    private val baseUrl: String = "https://v2.sg.media-imdb.com"
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Null when IMDb has no film of this name. Throws [IOException] when IMDb could not be reached. */
    fun find(name: String, year: String = ""): ImdbTitle? {
        val query = clean(name)
        if (query.isEmpty()) return null
        val first = query.first().let { if (it.code < 128) it else 'x' }
        val url = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("suggestion")
            .addPathSegment(first.toString())
            .addPathSegment("$query.json")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("IMDb answered ${response.code}")
            return pick(name, year, parse(text))
        }
    }

    companion object {
        const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

        private val SKIP_KINDS = setOf("videogame", "tvepisode", "podcastseries", "podcastepisode", "musicvideo")

        /** What IMDb wants in the address: lower-case words, no punctuation. */
        fun clean(name: String): String =
            name.lowercase().replace(Regex("""[^\p{L}\p{N} ]"""), " ").replace(Regex("""\s+"""), " ").trim().take(80)

        fun parse(raw: String): List<ImdbTitle> {
            val list = try {
                JSONObject(raw).optJSONArray("d")
            } catch (e: JSONException) {
                null
            } ?: return emptyList()
            val out = ArrayList<ImdbTitle>()
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                if (!id.startsWith("tt")) continue
                val title = o.optString("l", "").trim()
                if (title.isEmpty()) continue
                out += ImdbTitle(
                    id = id,
                    title = title,
                    year = if (o.has("y")) o.optInt("y", 0).takeIf { it > 0 }?.toString().orEmpty() else "",
                    kind = o.optString("qid", o.optString("q", "")),
                    cast = o.optString("s", "").trim(),
                    posterUrl = resize(o.optJSONObject("i")?.optString("imageUrl", "").orEmpty()),
                    rank = i + 1
                )
            }
            return out
        }

        /** IMDb keeps posters at full size (thousands of pixels); the address can ask for a smaller picture. */
        fun resize(url: String, width: Int = 400): String {
            if (!url.startsWith("https://")) return ""
            val m = Regex("""^(.*\._V1_)[^/]*\.jpg$""").find(url) ?: return url
            return "${m.groupValues[1]}UX${width}_.jpg"
        }

        /** The title that is this film: the whole name must match, the year (when known) breaks ties. */
        fun pick(name: String, year: String, titles: List<ImdbTitle>): ImdbTitle? {
            val want = squash(name)
            if (want.isEmpty()) return null
            val good = titles.filter { it.kind.lowercase() !in SKIP_KINDS && squash(it.title) == want }
            if (good.isEmpty()) return null
            val wantYear: Int? = year.trim().toIntOrNull()
            return good.sortedWith(
                compareByDescending<ImdbTitle> { wantYear != null && it.year.toIntOrNull() == wantYear }
                    .thenByDescending { t -> wantYear != null && (t.year.toIntOrNull()?.let { y -> kotlin.math.abs(y - wantYear) <= 1 } ?: false) }
                    .thenByDescending { it.posterUrl.isNotBlank() }
                    .thenBy { it.rank }
            ).first()
        }

        private fun squash(text: String): String {
            val s = text.lowercase().filter { it.isLetterOrDigit() }
            return if (s.startsWith("the") && s.length > 3) s.removePrefix("the") else s
        }
    }
}
