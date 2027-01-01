package com.secondmind.app.data.search

import com.secondmind.app.data.art.SongLookup
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.movies.MovieLookup
import com.secondmind.app.data.movies.MovieNames
import com.secondmind.app.data.remote.EnrichedResult
import com.secondmind.app.data.remote.GitHubClient
import com.secondmind.app.data.remote.GitHubRepo
import com.secondmind.app.data.remote.NoProbe
import com.secondmind.app.data.remote.PageCheck
import com.secondmind.app.data.remote.PageProbe
import com.secondmind.app.data.remote.RepoLookup
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.TavilyException
import com.secondmind.app.data.remote.WebHit
import java.io.IOException
import java.net.URI

/** What kind of thing a link is, worked out from what the AI said, the address and the save's category. */
object LinkTypes {
    /** Pages of big platforms: a link to one of these inside a movie save is a real link, not a film. */
    private val PLATFORM_HOSTS = listOf(
        "netflix.com", "primevideo.com", "hotstar.com", "jiocinema.com", "zee5.com", "sonyliv.com", "youtube.com", "youtu.be",
        "bookmyshow.com", "imdb.com", "wikipedia.org", "justwatch.com", "rottentomatoes.com", "letterboxd.com", "aha.video",
        "sunnxt.com", "mxplayer.in", "apple.com", "disneyplus.com"
    )

    fun hostOf(url: String): String = runCatching { URI(url.trim()).host.orEmpty().removePrefix("www.").lowercase() }.getOrDefault("")

    private fun hostIs(url: String, domain: String): Boolean = hostOf(url).let { it == domain || it.endsWith(".$domain") }

    fun isPlayAppPage(url: String): Boolean =
        hostIs(url, "play.google.com") && runCatching { URI(url).path.orEmpty().startsWith("/store/apps") }.getOrDefault(false)

    fun of(link: ResolvedLinkEntity, category: String): String {
        val declared = link.entityType.trim().uppercase()
        if (declared == "SOURCE") return "SOURCE"
        if (declared == "GITHUB" || GitHubClient.parseRepoUrl(link.url) != null) return "GITHUB"
        if (declared == "MOVIE") return "MOVIE"
        val generic = declared == "WEBSITE" || declared.isEmpty()
        if (generic && isPlayAppPage(link.url)) return "ANDROID_APP"
        if (generic && category == VaultCategories.MOVIE && PLATFORM_HOSTS.none { hostIs(link.url, it) }) return "MOVIE"
        return declared.ifEmpty { "WEBSITE" }
    }

    /** An address that opens one YouTube video (not a search or a channel). */
    fun isYoutubeVideo(url: String): Boolean {
        val host = hostOf(url)
        val u = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (host == "youtu.be") return u.path.orEmpty().trim('/').length >= 6
        if (host == "youtube.com" || host.endsWith(".youtube.com")) {
            return u.path.orEmpty() == "/watch" && u.rawQuery.orEmpty().split('&').any { it.startsWith("v=") && it.length > 4 }
        }
        return false
    }

    /** A film link that already goes to a film's own page (Wikipedia, or a title page on IMDb): nothing to fix. */
    fun isTrustedMoviePage(url: String): Boolean {
        if (hostIs(url, "wikipedia.org")) return true
        if (hostIs(url, "imdb.com")) return runCatching { URI(url).path.orEmpty().startsWith("/title") }.getOrDefault(false)
        return false
    }
}

/**
 * Puts real links on a researched card. Gemini only names the tool, song, film or project; the address then comes from a
 * place that can be checked, never from a guess:
 *  - a GitHub project: the address from the video if GitHub knows it, otherwise GitHub's own search by name;
 *  - a film: its Wikipedia page (also gives the poster), otherwise an IMDb search;
 *  - an address the AI gave: kept (and marked verified when the page opens and carries the name);
 *    it is replaced only when the page does not exist;
 *  - an address that is only a search ("not sure") : a web search (Tavily) that matched the name, else a plain search link.
 * An address that is written in the video's own text counts as verified. Nothing is replaced by a random search result.
 */
class LinkFinder(
    private val tavily: TavilyClient,
    private val github: GitHubClient? = null,
    private val movies: MovieLookup? = null,
    private val probe: PageProbe = NoProbe,
    private val songs: SongLookup? = null,
    private val settings: () -> UserSettings
) {
    private class Session(val key: String, val category: String, val source: String) {
        var searches = if (key.isBlank()) 0 else MAX_SEARCHES
        var tavilyStopped = false
        var probes = MAX_PROBES
        var githubCalls = MAX_GITHUB
        var movieLookups = MAX_MOVIES
        var moviesStopped = false
        var songLookups = MAX_SONGS
        var songsStopped = false
        fun canSearch() = searches > 0 && !tavilyStopped
    }

    fun improve(result: EnrichedResult, sourceText: String = ""): EnrichedResult {
        if (result.links.isEmpty()) return result
        val s = Session(settings().tavilyApiKey.trim(), result.category, SearchText.normalize(sourceText))

        val newLinks = result.links.map { improveOne(it, s) }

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

    /** For saves made before films got their own pages: only the film links that are not on a film page are redone. */
    fun repairMovieLinks(links: List<ResolvedLinkEntity>, category: String): List<ResolvedLinkEntity> {
        val s = Session("", category, "")
        return links.map {
            if (LinkTypes.of(it, category) == "MOVIE" && !LinkTypes.isTrustedMoviePage(it.url)) movieLink(it, s) else it
        }
    }

    /** For saves made before songs got a YouTube video: only the song links that are not a video yet are redone. */
    fun repairSongLinks(links: List<ResolvedLinkEntity>, category: String): List<ResolvedLinkEntity> {
        val s = Session("", category, "")
        return links.map {
            if (LinkTypes.of(it, category) == "SONG" && !LinkTypes.isYoutubeVideo(it.url)) songLink(it, s) else it
        }
    }

    private fun improveOne(link: ResolvedLinkEntity, s: Session): ResolvedLinkEntity {
        val type = LinkTypes.of(link, s.category)
        if (type == "SOURCE") return link
        if (type == "MOVIE") return if (LinkTypes.isTrustedMoviePage(link.url)) link else movieLink(link, s)
        if (type == "SONG") return if (LinkTypes.isYoutubeVideo(link.url)) link.copy(entityType = "SONG") else songLink(link, s)
        if (link.isVerified) return link
        // A Maps search finds a place by name better than a guessed address does, and costs nothing.
        if (type == "PLACE") return link.copy(url = SearchLinks.maps(link.label), isVerified = false)
        if (writtenInSource(link, s)) return link.copy(isVerified = true)
        if (type == "GITHUB") return githubLink(link, s)
        return addressed(link, type, s)
    }

    private fun writtenInSource(link: ResolvedLinkEntity, s: Session): Boolean {
        if (s.source.isEmpty() || SearchLinks.isAnySearch(link.url)) return false
        val key = SearchText.normalize(link.url).removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
        return key.length >= 8 && s.source.contains(key)
    }

    // ---- GitHub ----

    private fun githubLink(link: ResolvedLinkEntity, s: Session): ResolvedLinkEntity {
        val parsed = GitHubClient.parseRepoUrl(link.url)
        val gh = github
        if (gh == null) {
            return if (parsed != null) link.copy(url = "https://github.com/${parsed.first}/${parsed.second}", entityType = "GITHUB")
            else link.copy(url = SearchLinks.github(link.label), entityType = "GITHUB", isVerified = false)
        }
        if (parsed != null && s.githubCalls > 0) {
            s.githubCalls--
            when (val r = gh.repo(parsed.first, parsed.second)) {
                is RepoLookup.Found -> return repoLink(link, r.repo)
                RepoLookup.Unknown -> return link.copy(entityType = "GITHUB")
                RepoLookup.Missing -> Unit
            }
        } else if (parsed != null) {
            return link.copy(entityType = "GITHUB")
        }
        // The address from the AI does not exist (or there was none): look the project up by its name.
        if (s.githubCalls > 0 && link.label.isNotBlank()) {
            s.githubCalls--
            val best = GitHubClient.bestMatch(link.label, gh.search(link.label))
            if (best != null) return repoLink(link, best)
        }
        return link.copy(url = SearchLinks.github(link.label), entityType = "GITHUB", isVerified = false, ctaLabel = "Search GitHub")
    }

    private fun repoLink(link: ResolvedLinkEntity, repo: GitHubRepo) = link.copy(
        url = repo.url,
        entityType = "GITHUB",
        isVerified = true,
        label = link.label.ifBlank { repo.name },
        description = link.description.ifBlank { repo.description },
        ctaLabel = "Open repo"
    )

    // ---- Films ----

    private fun movieLink(link: ResolvedLinkEntity, s: Session): ResolvedLinkEntity {
        val req = MovieNames.parse(link.label, link.description)
        val lookup = movies
        if (lookup != null && s.movieLookups > 0 && !s.moviesStopped && req.name.isNotBlank()) {
            s.movieLookups--
            try {
                val info = lookup.lookup(req.name, req.year)
                if (info != null && info.found) {
                    return link.copy(
                        url = info.pageUrl,
                        entityType = "MOVIE",
                        isVerified = true,
                        ctaLabel = "Movie page",
                        description = link.description.ifBlank { info.blurb }
                    )
                }
            } catch (e: IOException) {
                s.moviesStopped = true
            }
        }
        return link.copy(
            url = SearchLinks.imdb(req.name.ifBlank { link.label }),
            entityType = "MOVIE",
            isVerified = false,
            ctaLabel = "Find on IMDb"
        )
    }

    // ---- Songs ----

    /** A song goes to its YouTube video. If the video cannot be found a YouTube search is kept (never marked verified). */
    private fun songLink(link: ResolvedLinkEntity, s: Session): ResolvedLinkEntity {
        val label = link.label.trim()
        val lookup = songs
        if (lookup != null && s.songLookups > 0 && !s.songsStopped && label.isNotEmpty()) {
            s.songLookups--
            try {
                val found = lookup.find(label)
                if (found != null && found.linkUrl.isNotBlank()) {
                    return link.copy(
                        url = found.linkUrl,
                        entityType = "SONG",
                        isVerified = true,
                        ctaLabel = "Play on YouTube",
                        description = link.description.ifBlank { found.subtitle }
                    )
                }
            } catch (e: IOException) {
                s.songsStopped = true
            }
        }
        return link.copy(
            url = SearchLinks.youtube(label.ifBlank { link.label }),
            entityType = "SONG",
            isVerified = false,
            ctaLabel = "Search on YouTube"
        )
    }

    // ---- Tools, apps, products ----

    private fun addressed(link: ResolvedLinkEntity, type: String, s: Session): ResolvedLinkEntity {
        val realAddress = !SearchLinks.isAnySearch(link.url)
        val openDomain = type != "ANDROID_APP"
        var dead = false

        if (realAddress && (openDomain || LinkTypes.isPlayAppPage(link.url))) {
            if (s.probes <= 0) return link
            s.probes--
            when (val check = probe.check(link.url)) {
                is PageCheck.Alive ->
                    return if (nameMatches(link.label, WebHit(check.title, link.url, "", 0.0))) link.copy(isVerified = true) else link
                PageCheck.Unknown -> return link
                PageCheck.Dead -> dead = true
            }
        }

        if (s.canSearch() && link.label.isNotBlank()) {
            s.searches--
            try {
                val hit = pick(link, type, tavily.search(s.key, queryFor(type, link.label), domainsFor(type), 5))
                if (hit != null) return link.copy(url = hit.url, isVerified = true)
            } catch (e: TavilyException) {
                // A wrong key, a used-up plan or no network: stop searching for the rest of this card.
                s.tavilyStopped = true
            }
        }
        return if (!realAddress || dead) link.copy(url = SearchLinks.forType(type, link.label), isVerified = false) else link
    }

    private fun queryFor(type: String, label: String): String = when (type) {
        "ANDROID_APP" -> "$label Android app"
        else -> "$label official website"
    }

    private fun domainsFor(type: String): List<String> = when (type) {
        "ANDROID_APP" -> listOf("play.google.com")
        else -> emptyList()
    }

    private fun pick(link: ResolvedLinkEntity, type: String, hits: List<WebHit>): WebHit? {
        val restricted = type == "ANDROID_APP"
        return hits.firstOrNull { hit ->
            (restricted || !isNotOfficial(hit.host)) && nameMatches(link.label, hit) && (restricted || isOwnSite(link.label, hit))
        }
    }

    private fun isNotOfficial(host: String): Boolean = NOT_OFFICIAL.any { host == it || host.endsWith(".$it") }

    companion object {
        const val MAX_SEARCHES = 4
        const val MAX_PROBES = 8
        const val MAX_GITHUB = 10
        const val MAX_MOVIES = 12
        const val MAX_SONGS = 12

        /** Hosts that talk about a tool but are never its own page. */
        private val NOT_OFFICIAL = listOf(
            "facebook.com", "instagram.com", "x.com", "twitter.com", "reddit.com", "quora.com",
            "pinterest.com", "linkedin.com", "medium.com", "youtube.com", "youtu.be", "tavily.com"
        )

        private val FILLER = setOf("app", "apps", "apk", "android", "official", "website", "site", "tool", "the", "for", "free", "and")

        private fun coreWords(label: String): List<String> {
            val words = SearchText.words(label.replace(Regex("""\(.*?\)"""), " "))
            return words.filter { it !in FILLER }.ifEmpty { words }
        }

        /** The page's title or address has to carry the name: all of its words, or three quarters of a long name. */
        fun nameMatches(label: String, hit: WebHit): Boolean {
            val core = coreWords(label)
            if (core.isEmpty()) return false
            val hay = SearchText.normalize(hit.title + " " + hit.url)
            val have = core.count { it in hay }
            val need = if (core.size <= 3) core.size else Math.ceil(core.size * 0.75).toInt()
            return have >= need
        }

        /** A one-word name ("Seen") matches far too much: its own site has the word in its address or opens its title with it. */
        fun isOwnSite(label: String, hit: WebHit): Boolean {
            val core = coreWords(label)
            if (core.size >= 2) return true
            val word = core.firstOrNull() ?: return false
            if (SearchText.normalize(hit.host).contains(word)) return true
            val firstPart = SearchText.words(hit.title.split(Regex("""\s[|\-–—:]\s""")).first())
            return firstPart == listOf(word)
        }
    }
}
