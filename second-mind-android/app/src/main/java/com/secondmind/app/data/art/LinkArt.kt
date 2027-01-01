package com.secondmind.app.data.art

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieNames
import com.secondmind.app.data.remote.GitHubClient
import com.secondmind.app.data.remote.PlayStoreClient
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.search.LinkTypes
import java.net.URI

/**
 * The picture that stands for a link: a film's poster, a song's cover, an app's icon, a GitHub owner's avatar, a site's icon.
 * Returns "" when there is none yet (the screen then shows the first letter on a coloured tile).
 */
/** One picture on a card: its address (blank while it is still being fetched), whether it is a tall poster, and a name for the lettered tile. */
data class ArtImage(val url: String, val poster: Boolean, val label: String)

object LinkArt {
    fun imageFor(link: ResolvedLinkEntity, category: String, movies: Map<String, MovieInfo>, art: Map<String, ArtEntry>): String {
        return when (LinkTypes.of(link, category)) {
            "MOVIE" -> movies[MovieInfo.keyOf(MovieNames.parse(link.label, link.description).name.ifBlank { link.label })]?.posterUrl.orEmpty()
            "SONG" -> art[ArtKeys.song(link.label)]?.imageUrl?.takeIf { it.isNotBlank() } ?: videoThumb(link.url)
            "ANDROID_APP" -> PlayStoreClient.packageOf(link.url)?.let { art[ArtKeys.app(it)]?.imageUrl }.orEmpty()
            "GITHUB" -> GitHubClient.parseRepoUrl(link.url)?.let { SearchLinks.githubAvatar(it.first) }.orEmpty()
            "WEBSITE", "PRODUCT" -> siteIcon(link.url)
            else -> ""
        }
    }

    /** Up to [max] different pictures for one save, in the order of its links (shown as a small stack on the card). */
    fun forItem(w: VaultItemWithLinks, movies: Map<String, MovieInfo>, art: Map<String, ArtEntry>, max: Int = 3): List<ArtImage> {
        val out = ArrayList<ArtImage>()
        for (l in w.links.sortedBy { it.sortOrder }) {
            val type = LinkTypes.of(l, w.item.category)
            val url = imageFor(l, w.item.category, movies, art)
            // A film, song or app whose picture is still being fetched keeps its place as a lettered tile.
            if (url.isBlank() && type !in WAITING_TYPES) continue
            val img = ArtImage(url, type == "MOVIE", l.label)
            if (out.none { (it.url.isNotBlank() && it.url == url) || (it.url.isBlank() && it.label == l.label) }) out += img
            if (out.size >= max) break
        }
        if (out.isEmpty() && w.item.category == VaultCategories.SONG) {
            val url = art[ArtKeys.song(w.item.title)]?.imageUrl.orEmpty()
            out += ArtImage(url, false, w.item.title)
        }
        return out
    }

    private val WAITING_TYPES = setOf("MOVIE", "SONG", "ANDROID_APP")

    /** Songs and apps of the vault that still need a cover or an icon (everything else needs no lookup). */
    fun requests(items: List<VaultItemWithLinks>): List<ArtRequest> {
        val out = ArrayList<ArtRequest>()
        for (w in items) {
            if (w.item.status != ItemStatus.READY) continue
            var hasSong = false
            for (l in w.links.sortedBy { it.sortOrder }) {
                when (LinkTypes.of(l, w.item.category)) {
                    "SONG" -> { hasSong = true; out += ArtRequest(ArtRequest.Kind.SONG, l.label) }
                    "ANDROID_APP" -> PlayStoreClient.packageOf(l.url)?.let { out += ArtRequest(ArtRequest.Kind.APP, it) }
                }
            }
            if (!hasSong && w.item.category == VaultCategories.SONG && w.item.title.isNotBlank()) {
                out += ArtRequest(ArtRequest.Kind.SONG, w.item.title)
            }
        }
        return out
    }

    /** The picture YouTube keeps for a video address, or "". */
    fun videoThumb(url: String): String {
        val id = videoId(url) ?: return ""
        return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    fun videoId(url: String): String? {
        if (!LinkTypes.isYoutubeVideo(url)) return null
        val u = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = LinkTypes.hostOf(url)
        val id = if (host == "youtu.be") u.path.orEmpty().trim('/') else
            u.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=").orEmpty()
        return id.takeIf { Regex("""[A-Za-z0-9_-]{6,15}""").matches(it) }
    }

    /** A site's own small icon, from Google's icon service (a plain picture address: nothing is fetched by the app itself). */
    fun siteIcon(url: String): String {
        if (SearchLinks.isAnySearch(url)) return ""
        val host = LinkTypes.hostOf(url)
        if (host.isBlank() || !host.contains('.')) return ""
        return SearchLinks.favicon(host)
    }
}
