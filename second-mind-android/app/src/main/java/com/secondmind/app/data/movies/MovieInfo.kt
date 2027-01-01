package com.secondmind.app.data.movies

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * What Snag knows about one film or show: its Wikipedia page and poster. An empty [pageUrl] means
 * "looked, found nothing" (asked again after a few days, so a film that gets a page later still gets its poster).
 */
data class MovieInfo(
    val key: String,
    val title: String,
    val posterUrl: String,
    val pageUrl: String,
    val blurb: String,
    val checkedAt: Long,
    /** Which poster search made this entry; an entry from an older search that found no poster is searched again at once. */
    val version: Int = CURRENT_VERSION
) {
    val found: Boolean get() = pageUrl.isNotBlank()
    val hasPoster: Boolean get() = posterUrl.isNotBlank()

    fun isStale(now: Long): Boolean = when {
        posterUrl.isNotBlank() -> false
        version < CURRENT_VERSION -> true
        else -> now - checkedAt > RETRY_AFTER_MS
    }

    companion object {
        const val CURRENT_VERSION = 2
        const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000
        const val MAX_KEPT = 400

        /** The same film written two ways ("Om: Chapter 1", "om chapter 1") gives the same key. */
        fun keyOf(name: String): String = name.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), "")

        fun toJson(all: Collection<MovieInfo>): String {
            val arr = JSONArray()
            all.sortedByDescending { it.checkedAt }.take(MAX_KEPT).forEach {
                arr.put(
                    JSONObject().put("k", it.key).put("t", it.title).put("p", it.posterUrl)
                        .put("u", it.pageUrl).put("b", it.blurb).put("c", it.checkedAt).put("v", it.version)
                )
            }
            return arr.toString()
        }

        fun fromJson(raw: String?): Map<String, MovieInfo> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
                    val key = o.optString("k", "")
                    if (key.isEmpty()) null
                    else MovieInfo(
                        key = key,
                        title = o.optString("t", ""),
                        posterUrl = o.optString("p", ""),
                        pageUrl = o.optString("u", ""),
                        blurb = o.optString("b", ""),
                        checkedAt = o.optLong("c", 0L),
                        version = o.optInt("v", 1)
                    )
                }.associateBy { it.key }
            }.getOrDefault(emptyMap())
        }
    }
}

/** Where film info is kept on the phone (a small file of preferences). */
interface MovieInfoStore {
    fun get(key: String): MovieInfo?
    fun put(info: MovieInfo)
}

/** Looks a film up by name. May throw [IOException] when the internet is not there. */
fun interface MovieLookup {
    fun lookup(name: String, year: String): MovieInfo?
}

/** A film name with the release year when it is known. */
data class MovieRequest(val name: String, val year: String = "")

object MovieNames {
    private val trailingYear = Regex("""\s*[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]\s*$""")
    private val anyYear = Regex("""\b((?:19|20)\d{2})\b""")

    /** "Irumudi (2026)" gives ("Irumudi", "2026"); the year is also taken from "2026 action thriller..." when the title has none. */
    fun parse(label: String, description: String = ""): MovieRequest {
        val m = trailingYear.find(label.trim())
        val name = label.trim().replace(trailingYear, "").trim()
        val year = m?.groupValues?.get(1) ?: anyYear.find(description)?.groupValues?.get(1).orEmpty()
        return MovieRequest(name, year)
    }
}
