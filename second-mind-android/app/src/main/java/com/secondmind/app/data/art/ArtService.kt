package com.secondmind.app.data.art

import com.secondmind.app.data.remote.ItunesClient
import com.secondmind.app.data.remote.PlayStoreClient
import com.secondmind.app.data.remote.YouTubeClient
import java.io.IOException

/** One thing whose picture is wanted: a song (value = its label) or an app (value = its package name). */
data class ArtRequest(val kind: Kind, val value: String) {
    enum class Kind { SONG, APP }

    val key: String get() = if (kind == Kind.SONG) ArtKeys.song(value) else ArtKeys.app(value)
}

/**
 * Finds the cover and the direct YouTube video of a song, and the icon of an app, once each, and remembers them.
 * A source that cannot be reached never leaves a "nothing found" behind: that is only written when a source answered.
 */
class ArtService(
    private val itunes: ItunesClient,
    private val youtube: YouTubeClient,
    private val play: PlayStoreClient,
    private val store: ArtStore,
    private val clock: () -> Long = System::currentTimeMillis
) : SongLookup {

    /** The known entry when it is still good, else a fresh lookup. Throws [IOException] when nothing could be reached. */
    override fun find(label: String): ArtEntry? {
        val clean = label.trim()
        if (clean.isEmpty()) return null
        val key = ArtKeys.song(clean)
        val known = store.art(key)
        if (known != null && !known.isStale(clock())) return known

        val (title, artist) = SongNames.parse(clean)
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

        val video = tried { youtube.findSong(title, artist) }
        val hit = tried { itunes.song(title, artist) }
        val problem = failure
        if (answered == 0 && problem != null) throw problem

        val cover = hit?.let { ItunesClient.resize(it.artUrl, 600) } ?: video?.thumbnail.orEmpty()
        val entry = ArtEntry(
            key = key,
            imageUrl = cover,
            linkUrl = video?.url.orEmpty(),
            title = hit?.name ?: title,
            subtitle = hit?.artist ?: artist,
            checkedAt = clock()
        )
        store.putArt(entry)
        return entry
    }

    fun appIcon(packageName: String): ArtEntry? {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return null
        val key = ArtKeys.app(pkg)
        val known = store.art(key)
        if (known != null && !known.isStale(clock())) return known
        val icon = play.icon(pkg)
        val entry = ArtEntry(
            key = key,
            imageUrl = icon.orEmpty(),
            linkUrl = "https://play.google.com/store/apps/details?id=$pkg",
            title = "",
            subtitle = "",
            checkedAt = clock()
        )
        store.putArt(entry)
        return entry
    }

    /** Fills in what has no answer yet. Stops quietly at the first network problem. Returns how many were asked. */
    fun ensure(requests: List<ArtRequest>, limit: Int = 25): Int {
        var asked = 0
        val seen = HashSet<String>()
        for (r in requests) {
            if (asked >= limit) break
            if (r.value.isBlank() || !seen.add(r.key)) continue
            val known = store.art(r.key)
            if (known != null && !known.isStale(clock())) continue
            try {
                if (r.kind == ArtRequest.Kind.SONG) find(r.value) else appIcon(r.value)
                asked++
            } catch (e: IOException) {
                break
            }
        }
        return asked
    }
}
