package com.secondmind.app.data.movies

import com.secondmind.app.data.remote.ImdbClient
import com.secondmind.app.data.remote.ItunesClient
import com.secondmind.app.data.remote.WikipediaClient
import java.io.IOException

/**
 * Finds a film's page and poster and remembers them on the phone, so each film costs one lookup (and a film nobody
 * has is not asked about again for a day). Sources, in this order, each used only if the one before gave no poster:
 *  1. IMDb's search box (poster and the film's own IMDb page),
 *  2. Wikipedia (page and short description; the poster from its picture search, then from the article's info box),
 *  3. Apple's film search (poster only).
 * When no source could be reached at all, nothing is remembered.
 */
class PosterService(
    private val wiki: WikipediaClient,
    private val store: MovieInfoStore,
    private val imdb: ImdbClient? = null,
    private val itunes: ItunesClient? = null,
    private val clock: () -> Long = System::currentTimeMillis
) : MovieLookup {

    /** Info already known and still good, or a fresh lookup. Throws [IOException] without remembering anything. */
    override fun lookup(name: String, year: String): MovieInfo? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val now = clock()
        val known = store.get(MovieInfo.keyOf(clean))
        if (known != null && !known.isStale(now)) return known

        var answered = 0
        var failure: IOException? = null
        fun <T> tried(block: () -> T?): T? = try {
            val r = block()
            answered++
            r
        } catch (e: IOException) {
            failure = e
            null
        }

        val title = imdb?.let { client -> tried { client.find(clean, year) } }
        var poster = title?.posterUrl.orEmpty()
        var pageUrl = title?.pageUrl.orEmpty()
        var shownTitle = title?.title.orEmpty()
        var blurb = title?.blurb.orEmpty()

        if (poster.isBlank() || pageUrl.isBlank()) {
            val film = tried { wiki.findFilm(clean, year) }
            if (film != null) {
                if (pageUrl.isBlank()) pageUrl = film.pageUrl
                if (shownTitle.isBlank()) shownTitle = film.title
                if (blurb.isBlank()) blurb = film.blurb
                if (poster.isBlank()) poster = film.posterUrl
                if (poster.isBlank()) poster = tried { wiki.infoboxPoster(film.title) }.orEmpty()
            }
        }
        if (poster.isBlank()) {
            poster = itunes?.let { client -> tried { client.moviePoster(clean, year) } }?.let { ItunesClient.resize(it.artUrl, 400, 600) }.orEmpty()
        }

        val problem = failure
        if (answered == 0 && problem != null) throw problem

        val info = MovieInfo(
            key = MovieInfo.keyOf(clean),
            title = shownTitle.ifBlank { clean },
            posterUrl = poster,
            pageUrl = pageUrl,
            blurb = blurb,
            checkedAt = now
        )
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
