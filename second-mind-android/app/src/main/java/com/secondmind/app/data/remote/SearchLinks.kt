package com.secondmind.app.data.remote

import java.net.URI
import java.net.URLEncoder

/**
 * Links that always work because they are searches, not guesses: a Maps search, a Play Store search, a YouTube search.
 * They are never marked "verified".
 */
object SearchLinks {
    private fun enc(q: String): String = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")

    fun google(q: String) = "https://www.google.com/search?q=${enc(q)}"
    fun maps(q: String) = "https://www.google.com/maps/search/?api=1&query=${enc(q)}"
    fun playStore(q: String) = "https://play.google.com/store/search?q=${enc(q)}&c=apps"
    fun spotify(q: String) = "https://open.spotify.com/search/${enc(q)}"
    fun youtube(q: String) = "https://www.youtube.com/results?search_query=${enc(q)}"
    fun wikipedia(q: String) = "https://en.wikipedia.org/wiki/Special:Search?search=${enc(q)}"
    fun favicon(host: String) = "https://www.google.com/s2/favicons?domain=${enc(host)}&sz=128"
    fun githubAvatar(owner: String) = "https://github.com/${enc(owner)}.png?size=160"

    fun github(q: String) = "https://github.com/search?q=${enc(q)}&type=repositories"
    fun imdb(q: String) = "https://www.imdb.com/find/?q=${enc(q)}&s=tt"
    fun trailer(name: String, year: String = "") = "https://www.youtube.com/results?search_query=${enc("$name $year official trailer")}"
    fun reviews(name: String, year: String = "") = google("$name $year movie review")
    fun whereToWatch(name: String) = "https://www.justwatch.com/in/search?q=${enc(name)}"

    fun forType(entityType: String, label: String): String = when (entityType.uppercase()) {
        "PLACE" -> maps(label)
        "ANDROID_APP" -> playStore(label)
        "SONG" -> youtube(label)
        "GITHUB" -> github(label)
        "MOVIE" -> imdb(label)
        else -> google(label)
    }

    /** True for an address that is only a search (Google, Play Store, Spotify), not the thing itself. */
    fun isAnySearch(url: String): Boolean {
        if (isGoogleSearch(url)) return true
        return runCatching {
            val u = URI(url)
            val host = u.host.orEmpty().removePrefix("www.")
            val path = u.path.orEmpty()
            (host == "play.google.com" && path.startsWith("/store/search")) ||
                (host == "open.spotify.com" && path.startsWith("/search")) ||
                (host == "youtube.com" && path.startsWith("/results")) ||
                (host == "github.com" && path.startsWith("/search")) ||
                (host == "imdb.com" && path.startsWith("/find")) ||
                (host == "google.com" && path.startsWith("/maps/search"))
        }.getOrDefault(false)
    }

    /** True for the "search Google" address Gemini falls back to when it is not sure of a link. */
    fun isGoogleSearch(url: String): Boolean = runCatching {
        val u = URI(url)
        u.host.orEmpty().removePrefix("www.") == "google.com" && u.path.orEmpty().trimEnd('/') == "/search"
    }.getOrDefault(false)
}
