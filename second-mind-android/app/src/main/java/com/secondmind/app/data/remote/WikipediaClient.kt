package com.secondmind.app.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One article from a Wikipedia search. */
data class WikiPage(
    val title: String,
    val rank: Int,
    val description: String,
    val thumbnail: String,
    val url: String
)

/** A film or show found on Wikipedia: its page and its poster (the picture in the article's info box). */
data class FilmInfo(val title: String, val pageUrl: String, val posterUrl: String, val blurb: String)

/**
 * Finds a film's page and official poster on Wikipedia. No key and no sign-up: Wikipedia's search is open.
 * A page counts only if its title is the film's name and its short description says it is a film or a show.
 */
class WikipediaClient(
    private val baseUrl: String = "https://en.wikipedia.org"
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    /** Null when Wikipedia has no such film. Throws [IOException] when Wikipedia could not be reached (so nobody remembers a "no"). */
    fun findFilm(name: String, year: String = ""): FilmInfo? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val attempts = buildList {
            if (year.isNotBlank()) add("$clean $year film")
            add("$clean film")
            add("$clean television series")
        }
        for (query in attempts) {
            val pick = pick(clean, year, search(query))
            if (pick != null) return pick
        }
        return null
    }

    /**
     * The poster in the article's info box. Wikipedia's picture search skips posters (they are not free pictures), but
     * the article itself always shows one. Null when the article has none. Throws [IOException] when Wikipedia could not be reached.
     */
    fun infoboxPoster(title: String): String? {
        if (title.isBlank()) return null
        val url = "${baseUrl.trimEnd('/')}/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "parse")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .addQueryParameter("page", title.take(200))
            .addQueryParameter("prop", "text")
            .addQueryParameter("section", "0")
            .addQueryParameter("redirects", "1")
            .addQueryParameter("disablelimitreport", "1")
            .addQueryParameter("disableeditsection", "1")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Snag-Android/1.0 (personal second-memory app)")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("Wikipedia answered ${response.code}")
            return posterInArticle(text)
        }
    }

    private fun search(query: String): List<WikiPage> {
        val url = "${baseUrl.trimEnd('/')}/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("format", "json")
            .addQueryParameter("formatversion", "2")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", query.take(200))
            .addQueryParameter("gsrlimit", "6")
            .addQueryParameter("prop", "pageimages|description|info")
            .addQueryParameter("piprop", "thumbnail")
            .addQueryParameter("pithumbsize", "480")
            .addQueryParameter("inprop", "url")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Snag-Android/1.0 (personal second-memory app)")
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Wikipedia answered ${response.code}")
            return parse(text)
        }
    }

    companion object {
        private val IMG_SRC = Regex("<img[^>]+src=\"([^\"]+)\"", RegexOption.IGNORE_CASE)

        /** The first picture of the info box in a parsed article (a JSON answer holding the page's HTML). */
        fun posterInArticle(raw: String): String? {
            val html = try {
                JSONObject(raw).optJSONObject("parse")?.optString("text", "").orEmpty()
            } catch (e: JSONException) {
                ""
            }
            val box = html.indexOf("infobox")
            if (box < 0) return null
            for (m in IMG_SRC.findAll(html.substring(box))) {
                var src = m.groupValues[1].replace("&amp;", "&")
                if (src.startsWith("//")) src = "https:$src"
                if (!src.startsWith("https://upload.wikimedia.org/")) continue
                if (src.endsWith(".svg", true) || src.contains(".svg/", true)) continue
                return src
            }
            return null
        }

        private val FILM_WORDS = listOf("film", "movie", "television series", "tv series", "web series", "miniseries", "anime", "documentary", "series")

        /** Reads a search answer (pages as an array, or as an object keyed by page number). */
        fun parse(raw: String): List<WikiPage> {
            val pages = try {
                JSONObject(raw).optJSONObject("query")?.opt("pages")
            } catch (e: JSONException) {
                null
            }
            val objects: List<JSONObject> = when (pages) {
                is JSONArray -> (0 until pages.length()).mapNotNull { pages.optJSONObject(it) }
                is JSONObject -> pages.keys().asSequence().mapNotNull { pages.optJSONObject(it) }.toList()
                else -> emptyList()
            }
            return objects.mapIndexed { i, o ->
                WikiPage(
                    title = o.optString("title", "").trim(),
                    rank = if (o.has("index")) o.optInt("index", i + 1) else i + 1,
                    description = o.optString("description", "").trim(),
                    thumbnail = o.optJSONObject("thumbnail")?.optString("source", "").orEmpty().trim(),
                    url = o.optString("fullurl", "").ifBlank { o.optString("canonicalurl", "") }.trim()
                )
            }.filter { it.title.isNotEmpty() && it.url.startsWith("https://") }
        }

        /** The page that is this film, or null when none of the results clearly is. */
        fun pick(name: String, year: String, pages: List<WikiPage>): FilmInfo? {
            val want = squash(name)
            if (want.isEmpty()) return null
            val good = pages.filter { isFilmPage(it) && titleIsName(want, it.title) }
            if (good.isEmpty()) return null
            val best = good.sortedWith(
                compareByDescending<WikiPage> { year.isNotBlank() && it.description.contains(year) }
                    .thenByDescending { it.thumbnail.isNotBlank() }
                    .thenBy { it.rank }
            ).first()
            return FilmInfo(best.title, best.url, best.thumbnail, best.description)
        }

        private fun isFilmPage(p: WikiPage): Boolean {
            val d = p.description.lowercase()
            if (d.isBlank()) return p.title.lowercase().let { it.endsWith("film)") || it.endsWith("series)") }
            return FILM_WORDS.any { d.contains(it) }
        }

        /** "Irumudi (2026 film)" is "Irumudi". A different title ("Irumudi 2") is another film, so only the whole name counts. */
        private fun titleIsName(want: String, title: String): Boolean {
            val core = squash(title.replace(Regex("""\s*\(.*?\)\s*$"""), ""))
            return core.removePrefix("the") == want.removePrefix("the")
        }

        private fun squash(text: String): String =
            text.lowercase().filter { it.isLetterOrDigit() }
    }
}
