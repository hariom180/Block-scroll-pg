package com.secondmind.app.data.movies

import com.secondmind.app.data.remote.WikipediaClient
import java.io.IOException

/**
 * Gets a film's page and poster from Wikipedia once and remembers it on the phone, so each film costs one lookup
 * (and a film Wikipedia does not have is not asked about again for a few days).
 */
class PosterService(
    private val wiki: WikipediaClient,
    private val store: MovieInfoStore,
    private val clock: () -> Long = System::currentTimeMillis
) : MovieLookup {

    /** Info already known and still good, or a fresh lookup. Throws [IOException] without remembering anything. */
    override fun lookup(name: String, year: String): MovieInfo? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val now = clock()
        val known = store.get(MovieInfo.keyOf(clean))
        if (known != null && !known.isStale(now)) return known
        val film = wiki.findFilm(clean, year)
        val info = MovieInfo.from(clean, film, now)
        store.put(info)
        return info
    }

    /** Fills in the films that have no answer yet. Stops quietly at the first network problem. Returns how many were asked. */
    fun ensure(requests: List<MovieRequest>, limit: Int = 30): Int {
        var asked = 0
        val seen = HashSet<String>()
        for (r in requests) {
            if (asked >= limit) break
            val key = MovieInfo.keyOf(r.name)
            if (key.isEmpty() || !seen.add(key)) continue
            val known = store.get(key)
            if (known != null && !known.isStale(clock())) continue
            try {
                lookup(r.name, r.year)
                asked++
            } catch (e: IOException) {
                break
            }
        }
        return asked
    }
}
