package com.secondmind.app.data.art

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieShelf
import com.secondmind.app.data.remote.GitHubClient
import com.secondmind.app.data.remote.PlayStoreClient
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.search.LinkTypes

enum class MediaKind(val label: String, val single: String) {
    MOVIE("Movies", "Movie"),
    SONG("Songs", "Song"),
    APP("Apps", "App"),
    REPO("Repos", "Repo"),
    SITE("Sites", "Site")
}

/** One thing on the Library shelves: a film, song, app, project or site, with the picture that stands for it. */
data class MediaEntry(
    val kind: MediaKind,
    val key: String,
    val name: String,
    val subtitle: String,
    val imageUrl: String,
    /** Where the main button goes: IMDb page, YouTube video, Play Store page, repository, site. */
    val openUrl: String,
    val itemId: String,
    val saveTitle: String,
    val pinned: Boolean,
    val createdAt: Long
) {
    /** Unique over all kinds (used as the id of the sheet that is opened for it). */
    val id: String get() = "${kind.name}:$key"
}

object MediaShelf {
    fun build(items: List<VaultItemWithLinks>, movies: Map<String, MovieInfo>, art: Map<String, ArtEntry>): List<MediaEntry> {
        val out = LinkedHashMap<String, MediaEntry>()
        fun add(e: MediaEntry) {
            if (e.key.isBlank()) return
            val before = out[e.id]
            out[e.id] = if (before == null) e else before.copy(pinned = before.pinned || e.pinned)
        }

        for (m in MovieShelf.build(items, movies)) {
            add(
                MediaEntry(
                    MediaKind.MOVIE, m.key, m.name,
                    listOf(m.year, m.blurb).filter { it.isNotBlank() }.joinToString(" · "),
                    m.posterUrl, m.pageUrl, m.itemId, m.saveTitle, m.pinned, m.createdAt
                )
            )
        }

        for (w in items) {
            val item = w.item
            if (item.status != ItemStatus.READY) continue
            var hasSong = false
            for (l in w.links.sortedBy { it.sortOrder }) {
                when (LinkTypes.of(l, item.category)) {
                    "SONG" -> {
                        hasSong = true
                        add(song(l.label, l.url, l.description, w, art))
                    }
                    "ANDROID_APP" -> {
                        val pkg = PlayStoreClient.packageOf(l.url)
                        add(
                            MediaEntry(
                                MediaKind.APP, pkg?.lowercase() ?: l.label.lowercase().filter { it.isLetterOrDigit() }, l.label,
                                l.description.ifBlank { "Android app" },
                                pkg?.let { art[ArtKeys.app(it)]?.imageUrl }.orEmpty(),
                                l.url, item.id, item.title, item.isPinned, item.createdAt
                            )
                        )
                    }
                    "GITHUB" -> {
                        val parsed = GitHubClient.parseRepoUrl(l.url)
                        if (parsed != null) {
                            add(
                                MediaEntry(
                                    MediaKind.REPO, "${parsed.first}/${parsed.second}".lowercase(), parsed.second,
                                    parsed.first, SearchLinks.githubAvatar(parsed.first),
                                    l.url, item.id, item.title, item.isPinned, item.createdAt
                                )
                            )
                        }
                    }
                    "WEBSITE" -> {
                        val host = LinkTypes.hostOf(l.url)
                        if (host.contains('.') && !SearchLinks.isAnySearch(l.url)) {
                            add(
                                MediaEntry(
                                    MediaKind.SITE, host, l.label.ifBlank { host }, host, LinkArt.siteIcon(l.url),
                                    l.url, item.id, item.title, item.isPinned, item.createdAt
                                )
                            )
                        }
                    }
                }
            }
            if (!hasSong && item.category == VaultCategories.SONG && item.title.isNotBlank()) {
                add(song(item.title, item.primaryUrl, item.summary, w, art))
            }
        }
        return out.values.toList()
    }

    private fun song(label: String, url: String, description: String, w: VaultItemWithLinks, art: Map<String, ArtEntry>): MediaEntry {
        val entry = art[ArtKeys.song(label)]
        val (title, artist) = SongNames.parse(label)
        val open = when {
            LinkTypes.isYoutubeVideo(url) -> url
            entry != null && entry.linkUrl.isNotBlank() -> entry.linkUrl
            else -> SearchLinks.youtube(label)
        }
        val image = entry?.imageUrl?.takeIf { it.isNotBlank() } ?: LinkArt.videoThumb(open)
        return MediaEntry(
            MediaKind.SONG, ArtKeys.song(label).removePrefix(ArtKeys.SONG_PREFIX), title,
            (entry?.subtitle?.takeIf { it.isNotBlank() } ?: artist).ifBlank { description.take(40) },
            image, open, w.item.id, w.item.title, w.item.isPinned, w.item.createdAt
        )
    }

    fun of(entries: List<MediaEntry>, kind: MediaKind): List<MediaEntry> = entries.filter { it.kind == kind }
}
