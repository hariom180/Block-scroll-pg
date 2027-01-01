package com.secondmind.app

import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieLookup
import com.secondmind.app.data.remote.EnrichedResult
import com.secondmind.app.data.remote.GitHubClient
import com.secondmind.app.data.remote.PageCheck
import com.secondmind.app.data.remote.PageProbe
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.WebHit
import com.secondmind.app.data.search.LinkFinder
import com.secondmind.app.data.search.LinkTypes
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * The link of a GitHub project, a film or an app must be that thing itself. Nothing is swapped for a random search result:
 * the old behaviour that put a wedding site on a film and lost the GitHub address.
 */
class LinkKindsTest {
    private val tavilyServer = MockWebServer()
    private val githubServer = MockWebServer()
    private var settings = UserSettings(tavilyApiKey = "tvly-key")

    @Before
    fun start() {
        tavilyServer.start()
        githubServer.start()
    }

    @After
    fun stop() {
        tavilyServer.shutdown()
        githubServer.shutdown()
    }

    private fun base(s: MockWebServer) = "http://${s.hostName}:${s.port}"

    private fun finder(movies: MovieLookup? = null, probe: PageProbe = PageProbe { PageCheck.Unknown }) = LinkFinder(
        TavilyClient(baseUrl = base(tavilyServer)),
        github = GitHubClient(baseUrl = base(githubServer)),
        movies = movies,
        probe = probe
    ) { settings }

    private fun link(label: String, type: String, url: String = SearchLinks.google(label), verified: Boolean = false, desc: String = "") =
        ResolvedLinkEntity(itemId = "1", label = label, description = desc, entityType = type, url = url, isVerified = verified)

    private fun card(category: String, vararg links: ResolvedLinkEntity) = EnrichedResult(
        title = "Card", summary = "s", category = category, primaryCtaLabel = "Open",
        primaryUrl = links.first().url, isPrimaryVerified = false, tags = emptyList(), links = links.toList()
    )

    private fun repoJson(full: String, stars: Int = 10, desc: String = "A project") = JSONObject()
        .put("full_name", full).put("html_url", "https://github.com/$full").put("description", desc).put("stargazers_count", stars)

    // ---- GitHub ----

    @Test
    fun aGithubAddressFromTheVideoIsCheckedAndKept() {
        githubServer.enqueue(MockResponse().setBody(repoJson("open-webui/open-webui", 90000, "User-friendly AI interface").toString()))

        val out = finder().improve(card("Tool / Website", link("Open WebUI", "WEBSITE", "https://github.com/open-webui/open-webui", desc = "")))

        val l = out.links.single()
        assertEquals("https://github.com/open-webui/open-webui", l.url)
        assertEquals("GITHUB", l.entityType)
        assertTrue(l.isVerified)
        assertEquals("Open repo", l.ctaLabel)
        assertEquals("User-friendly AI interface", l.description)
        assertEquals(0, tavilyServer.requestCount) // never goes to a general web search
        assertEquals("/repos/open-webui/open-webui", githubServer.takeRequest().path)
    }

    @Test
    fun aGithubAddressThatDoesNotExistIsFoundByNameInstead() {
        githubServer.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        githubServer.enqueue(
            MockResponse().setBody(
                JSONObject().put("items", JSONArray().put(repoJson("someone/comfyui-fork", 5)).put(repoJson("comfyanonymous/ComfyUI", 60000))).toString()
            )
        )

        val l = finder().improve(card("Tool / Website", link("ComfyUI", "GITHUB", "https://github.com/wrong/ComfyUI"))).links.single()

        assertEquals("https://github.com/comfyanonymous/ComfyUI", l.url)
        assertTrue(l.isVerified)
    }

    @Test
    fun whenGithubCannotBeReachedTheAddressIsKeptUnverifiedNotReplaced() {
        githubServer.enqueue(MockResponse().setResponseCode(500))

        val l = finder().improve(card("Tool / Website", link("Some Repo", "GITHUB", "https://github.com/me/some-repo"))).links.single()

        assertEquals("https://github.com/me/some-repo", l.url)
        assertFalse(l.isVerified)
        assertEquals(0, tavilyServer.requestCount)
    }

    @Test
    fun aGithubProjectNamedOnlyByLabelIsSearchedOnGithubAndNeverOnTheWeb() {
        githubServer.enqueue(MockResponse().setBody(JSONObject().put("items", JSONArray().put(repoJson("ollama/ollama", 100000))).toString()))

        val l = finder().improve(card("Tool / Website", link("Ollama", "GITHUB"))).links.single()

        assertEquals("https://github.com/ollama/ollama", l.url)
        assertEquals(0, tavilyServer.requestCount)
    }

    @Test
    fun aGithubProjectGithubDoesNotKnowBecomesAGithubSearchLink() {
        githubServer.enqueue(MockResponse().setBody(JSONObject().put("items", JSONArray().put(repoJson("x/unrelated-thing"))).toString()))

        val l = finder().improve(card("Tool / Website", link("Zorblax", "GITHUB"))).links.single()

        assertEquals(SearchLinks.github("Zorblax"), l.url)
        assertFalse(l.isVerified)
    }

    @Test
    fun githubAddressParsing() {
        assertEquals("owner" to "name", GitHubClient.parseRepoUrl("https://github.com/owner/name"))
        assertEquals("owner" to "name", GitHubClient.parseRepoUrl("https://www.github.com/owner/name/tree/main/src"))
        assertEquals("owner" to "name", GitHubClient.parseRepoUrl("https://github.com/owner/name.git"))
        assertEquals(null, GitHubClient.parseRepoUrl("https://github.com/owner"))
        assertEquals(null, GitHubClient.parseRepoUrl("https://github.com/topics/android"))
        assertEquals(null, GitHubClient.parseRepoUrl("https://github.com/search?q=x"))
        assertEquals(null, GitHubClient.parseRepoUrl("https://gitlab.com/owner/name"))
        assertEquals(null, GitHubClient.parseRepoUrl("not a url"))
    }

    // ---- Films ----

    private fun found(name: String) = MovieInfo(MovieInfo.keyOf(name), name, "https://upload.wikimedia.org/p.jpg", "https://en.wikipedia.org/wiki/$name", "2026 film", 1L)

    @Test
    fun aFilmWithARandomVerifiedLinkGetsItsWikipediaPage() {
        // This is the screenshot's case: a film name that had been given a wedding website as its "verified" link.
        val wrong = link("Irumudi", "WEBSITE", "https://www.theknot.com/marketplace/irumudi", verified = true, desc = "2026 emotional drama film")
        var asked: Pair<String, String>? = null
        val movies = MovieLookup { name, year -> asked = name to year; found(name) }

        val l = finder(movies).improve(card(VaultCategories.MOVIE, wrong)).links.single()

        assertEquals("https://en.wikipedia.org/wiki/Irumudi", l.url)
        assertEquals("MOVIE", l.entityType)
        assertTrue(l.isVerified)
        assertEquals("Movie page", l.ctaLabel)
        assertEquals("Irumudi" to "2026", asked)
        assertEquals(0, tavilyServer.requestCount) // films never spend a web-search credit
    }

    @Test
    fun aFilmWikipediaDoesNotHaveGetsAnImdbSearchNotAGuess() {
        val movies = MovieLookup { name, _ -> MovieInfo(MovieInfo.keyOf(name), name, "", "", "", 1L) }

        val l = finder(movies).improve(card(VaultCategories.MOVIE, link("Seen", "MOVIE", desc = "2026 action comedy"))).links.single()

        assertEquals(SearchLinks.imdb("Seen"), l.url)
        assertFalse(l.isVerified)
        assertEquals("MOVIE", l.entityType)
    }

    @Test
    fun whenWikipediaCannotBeReachedTheRestOfTheFilmsAreNotTriedAgain() {
        var calls = 0
        val movies = MovieLookup { _, _ -> calls++; throw IOException("offline") }

        val out = finder(movies).improve(card(VaultCategories.MOVIE, link("One", "MOVIE"), link("Two", "MOVIE"), link("Three", "MOVIE")))

        assertEquals(1, calls)
        assertEquals(listOf(SearchLinks.imdb("One"), SearchLinks.imdb("Two"), SearchLinks.imdb("Three")), out.links.map { it.url })
    }

    @Test
    fun repairingOldSavesOnlyTouchesFilmLinksThatAreNotOnAFilmPage() {
        val movies = MovieLookup { name, _ -> found(name) }
        val wrong = link("Mandaadi", "WEBSITE", "https://www.theknot.com/x", verified = true)
        val good = link("Kalki", "MOVIE", "https://en.wikipedia.org/wiki/Kalki_2898_AD", verified = true)
        val platform = link("Netflix", "WEBSITE", "https://www.netflix.com/in/")

        val fixed = finder(movies).repairMovieLinks(listOf(wrong, good, platform), VaultCategories.MOVIE)

        assertEquals("https://en.wikipedia.org/wiki/Mandaadi", fixed[0].url)
        assertEquals(good, fixed[1])
        assertEquals(platform, fixed[2]) // a streaming service is a real link, not a film
    }

    @Test
    fun linkTypesAreWorkedOutFromTheAiTheAddressAndTheCategory() {
        assertEquals("GITHUB", LinkTypes.of(link("x", "WEBSITE", "https://github.com/a/b"), "Tool / Website"))
        assertEquals("MOVIE", LinkTypes.of(link("x", "WEBSITE"), VaultCategories.MOVIE))
        assertEquals("WEBSITE", LinkTypes.of(link("x", "WEBSITE"), "Tool / Website"))
        assertEquals("ANDROID_APP", LinkTypes.of(link("x", "WEBSITE", "https://play.google.com/store/apps/details?id=a.b"), "Tool / Website"))
        assertEquals("SOURCE", LinkTypes.of(link("x", "SOURCE", "https://instagram.com/p/1"), VaultCategories.MOVIE))
        assertEquals("WEBSITE", LinkTypes.of(link("Netflix", "WEBSITE", "https://www.netflix.com/in/"), VaultCategories.MOVIE))
    }

    // ---- Everything else: kept unless it is proved wrong ----

    @Test
    fun anAddressTheAiGaveIsNeverReplacedByARandomSearchResult() {
        val given = "https://seen.example.org/home"

        val out = finder().improve(card("Tool / Website", link("Seen", "WEBSITE", given)))

        assertEquals(given, out.links.single().url)
        assertFalse(out.links.single().isVerified)
        assertEquals(0, tavilyServer.requestCount)
    }

    @Test
    fun anAddressThatOpensAndCarriesTheNameIsMarkedVerified() {
        val probe = PageProbe { PageCheck.Alive("remove.bg – Remove Image Background") }

        val l = finder(probe = probe).improve(card("Tool / Website", link("remove.bg", "WEBSITE", "https://www.remove.bg/"))).links.single()

        assertTrue(l.isVerified)
        assertEquals("https://www.remove.bg/", l.url)
    }

    @Test
    fun anAddressThatOpensButIsAboutSomethingElseStaysUnverified() {
        val probe = PageProbe { PageCheck.Alive("Buy cheap shoes online") }

        val l = finder(probe = probe).improve(card("Tool / Website", link("remove.bg", "WEBSITE", "https://shoes.example.com/"))).links.single()

        assertFalse(l.isVerified)
        assertEquals("https://shoes.example.com/", l.url)
    }

    @Test
    fun aPageThatDoesNotExistIsReplacedByAMatchingSearchResultOrASearchLink() {
        val dead = PageProbe { PageCheck.Dead }
        tavilyServer.enqueue(
            MockResponse().setBody(
                JSONObject().put("results", JSONArray().put(JSONObject().put("title", "remove.bg – Remove Background").put("url", "https://www.remove.bg/").put("content", "").put("score", 0.9))).toString()
            )
        )
        val first = finder(probe = dead).improve(card("Tool / Website", link("remove.bg", "WEBSITE", "https://removebg-fake.example.com/"))).links.single()
        assertEquals("https://www.remove.bg/", first.url)
        assertTrue(first.isVerified)

        settings = settings.copy(tavilyApiKey = "")
        val second = finder(probe = dead).improve(card("Tool / Website", link("remove.bg", "WEBSITE", "https://removebg-fake.example.com/"))).links.single()
        assertEquals(SearchLinks.google("remove.bg"), second.url)
        assertFalse(second.isVerified)
    }

    @Test
    fun anAddressWrittenInTheVideosOwnTextIsTrustedAsItIs() {
        val l = finder().improve(
            card("Tool / Website", link("Cool Tool", "WEBSITE", "https://cooltool.example.com/start")),
            sourceText = "Link in bio: cooltool.example.com/start - free forever"
        ).links.single()

        assertTrue(l.isVerified)
        assertEquals("https://cooltool.example.com/start", l.url)
    }

    @Test
    fun aOneWordNameNeedsItsOwnSiteNotAnyPageThatMentionsTheWord() {
        fun hit(title: String, url: String) = WebHit(title, url, "", 0.5)
        assertFalse(LinkFinder.isOwnSite("Seen", hit("What have you seen lately? - Knowledge Base", "https://tavily.com/knowledge/seen")))
        assertTrue(LinkFinder.isOwnSite("Notion", hit("Notion: Notes, Tasks, AI", "https://www.notion.so/")))
        assertTrue(LinkFinder.isOwnSite("Canva", hit("Canva - Visual Suite", "https://www.canva.com/")))
        assertTrue(LinkFinder.isOwnSite("remove.bg", hit("Anything", "https://x.com/")))
    }
}
