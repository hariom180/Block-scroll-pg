package com.secondmind.app.data.remote

import java.net.URI
import java.net.URLEncoder

/**
 * Links that always work because they are searches, not guesses: a Maps search, a Play Store search, a Spotify search.
 * They are never marked "verified".
 */
object SearchLinks {
    private fun enc(q: String): String = URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")

    fun google(q: String) = "https://www.google.com/search?q=${enc(q)}"
    fun maps(q: String) = "https://www.google.com/maps/search/?api=1&query=${enc(q)}"
    fun playStore(q: String) = "https://play.google.com/store/search?q=${enc(q)}&c=apps"
    fun spotify(q: String) = "https://open.spotify.com/search/${enc(q)}"

    fun forType(entityType: String, label: String): String = when (entityType.uppercase()) {
        "PLACE" -> maps(label)
        "ANDROID_APP" -> playStore(label)
        "SONG" -> spotify(label)
        else -> google(label)
    }

    /** True for the "search Google" address Gemini falls back to when it is not sure of a link. */
    fun isGoogleSearch(url: String): Boolean = runCatching {
        val u = URI(url)
        u.host.orEmpty().removePrefix("www.") == "google.com" && u.path.orEmpty().trimEnd('/') == "/search"
    }.getOrDefault(false)
}
