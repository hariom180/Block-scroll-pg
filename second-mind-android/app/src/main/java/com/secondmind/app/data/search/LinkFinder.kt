package com.secondmind.app.data.search

import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.remote.EnrichedResult
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.TavilyException
import com.secondmind.app.data.remote.WebHit

/**
 * Puts real links on a researched card. Gemini only names the tool, song or place; the address then comes from a
 * real web search (Tavily), so it is never invented. A link counts as verified only when a search result's own
 * page matched the name. Without a Tavily key, or when nothing matches, the link stays unverified and falls back to
 * a plain search link that always works.
 */
class LinkFinder(
    private val tavily: TavilyClient,
    private val settings: () -> UserSettings
) {
    fun improve(result: EnrichedResult): EnrichedResult {
        if (result.links.isEmpty()) return result
        val key = settings().tavilyApiKey.trim()
        var budget = if (key.isBlank()) 0 else MAX_SEARCHES
        var stopped = false

        val newLinks = ArrayList<ResolvedLinkEntity>(result.links.size)
        for (link in result.links) {
            newLinks.add(improveOne(link, key, canSearch = budget > 0 && !stopped, onSearch = { budget-- }, onFail = { stopped = true }))
        }

        // The main button follows whichever link it pointed at.
        val byOldUrl = result.links.indices.associate { result.links[it].url to newLinks[it] }
        val target = byOldUrl[result.primaryUrl]
            ?: if (SearchLinks.isGoogleSearch(result.primaryUrl)) newLinks.firstOrNull() else null
        return result.copy(
            links = newLinks,
            primaryUrl = target?.url ?: result.primaryUrl,
            isPrimaryVerified = if (target != null) target.isVerified else result.isPrimaryVerified
        )
    }

    private fun improveOne(
        link: ResolvedLinkEntity,
        key: String,
        canSearch: Boolean,
        onSearch: () -> Unit,
        onFail: () -> Unit
    ): ResolvedLinkEntity {
        val type = link.entityType.uppercase()
        if (link.isVerified || type == "SOURCE") return link
        // A Maps search finds a place by name better than a guessed address does, and costs nothing.
        if (type == "PLACE") return link.copy(url = SearchLinks.maps(link.label), isVerified = false)

        if (canSearch && link.label.isNotBlank()) {
            onSearch()
            try {
                val hit = pick(link, tavily.search(key, queryFor(type, link.label), domainsFor(type), 5))
                if (hit != null) return link.copy(url = hit.url, isVerified = true)
            } catch (e: TavilyException) {
                // A wrong key, a used-up plan or no network: stop searching for the rest of this card.
                onFail()
            }
        }
        return if (SearchLinks.isGoogleSearch(link.url)) link.copy(url = SearchLinks.forType(type, link.label)) else link
    }

    private fun queryFor(type: String, label: String): String = when (type) {
        "ANDROID_APP" -> "$label Android app"
        "SONG" -> "$label song"
        else -> "$label official website"
    }

    private fun domainsFor(type: String): List<String> = when (type) {
        "ANDROID_APP" -> listOf("play.google.com")
        "SONG" -> listOf("open.spotify.com", "music.youtube.com")
        else -> emptyList()
    }

    private fun pick(link: ResolvedLinkEntity, hits: List<WebHit>): WebHit? {
        val type = link.entityType.uppercase()
        val storeOrMusic = type == "ANDROID_APP" || type == "SONG"
        return hits.firstOrNull { hit -> (storeOrMusic || !isNotOfficial(hit.host)) && nameMatches(link.label, hit) }
    }

    private fun isNotOfficial(host: String): Boolean = NOT_OFFICIAL.any { host == it || host.endsWith(".$it") }

    companion object {
        const val MAX_SEARCHES = 4

        /** Hosts that talk about a tool but are never its own page. */
        private val NOT_OFFICIAL = listOf(
            "facebook.com", "instagram.com", "x.com", "twitter.com", "reddit.com", "quora.com",
            "pinterest.com", "linkedin.com", "medium.com", "youtube.com", "youtu.be"
        )

        private val FILLER = setOf("app", "apps", "apk", "android", "official", "website", "site", "tool", "the", "for", "free", "and")

        /** The page's title or address has to carry the name: all of its words, or three quarters of a long name. */
        fun nameMatches(label: String, hit: WebHit): Boolean {
            val words = SearchText.words(label.replace(Regex("""\(.*?\)"""), " "))
            val core = words.filter { it !in FILLER }.ifEmpty { words }
            if (core.isEmpty()) return false
            val hay = SearchText.normalize(hit.title + " " + hit.url)
            val have = core.count { it in hay }
            val need = if (core.size <= 3) core.size else Math.ceil(core.size * 0.75).toInt()
            return have >= need
        }
    }
}
