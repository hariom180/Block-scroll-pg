package com.secondmind.app.data.movies

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.search.LinkTypes

/** One film or show on the Movies wall. [pageUrl] always opens something about this film. */
data class MovieEntry(
    val key: String,
    val name: String,
    val year: String,
    val blurb: String,
    val posterUrl: String,
    val pageUrl: String,
    /** The save this film came from, and that save's state. */
    val itemId: String,
    val saveTitle: String,
    val pinned: Boolean,
    val createdAt: Long
)

object MovieShelf {
    /**
     * Every film in the vault, newest save first (pinned saves first). A save that lists five films gives five entries;
     * a film saved twice appears once. A movie save with no film link yet shows under the save's own title.
     */
    fun build(items: List<VaultItemWithLinks>, info: Map<String, MovieInfo>): List<MovieEntry> {
        val out = LinkedHashMap<String, MovieEntry>()
        for (w in items) {
            val item = w.item
            if (item.status != ItemStatus.READY) continue
            val films = w.links.sortedBy { it.sortOrder }.filter { LinkTypes.of(it, item.category) == "MOVIE" }
            val entries = if (films.isNotEmpty()) {
                films.map { link ->
                    val req = MovieNames.parse(link.label, link.description)
                    entry(req.name.ifBlank { link.label }, req.year, link.description, link.url, w, info)
                }
            } else if (item.category == VaultCategories.MOVIE) {
                val req = MovieNames.parse(item.title, item.summary)
                listOf(entry(req.name.ifBlank { item.title }, req.year, item.summary, "", w, info))
            } else emptyList()

            for (e in entries) {
                if (e.key.isEmpty()) continue
                val before = out[e.key]
                out[e.key] = if (before == null) e else before.copy(pinned = before.pinned || e.pinned)
            }
        }
        return out.values.toList()
    }

    private fun entry(
        name: String,
        year: String,
        description: String,
        linkUrl: String,
        w: VaultItemWithLinks,
        info: Map<String, MovieInfo>
    ): MovieEntry {
        val key = MovieInfo.keyOf(name)
        val known = info[key]
        val page = when {
            known != null && known.found -> known.pageUrl
            LinkTypes.isTrustedMoviePage(linkUrl) -> linkUrl
            else -> SearchLinks.imdb(name)
        }
        return MovieEntry(
            key = key,
            name = name,
            year = year,
            blurb = description.ifBlank { known?.blurb.orEmpty() },
            posterUrl = known?.posterUrl.orEmpty(),
            pageUrl = page,
            itemId = w.item.id,
            saveTitle = w.item.title,
            pinned = w.item.isPinned,
            createdAt = w.item.createdAt
        )
    }

    fun requests(entries: List<MovieEntry>): List<MovieRequest> = entries.map { MovieRequest(it.name, it.year) }
}
