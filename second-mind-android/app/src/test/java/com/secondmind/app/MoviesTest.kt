package com.secondmind.app

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieInfoStore
import com.secondmind.app.data.movies.MovieNames
import com.secondmind.app.data.movies.MovieShelf
import com.secondmind.app.data.movies.PosterService
import com.secondmind.app.data.remote.FilmInfo
import com.secondmind.app.data.remote.PageProbe
import com.secondmind.app.data.remote.HttpPageProbe
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.WikiPage
import com.secondmind.app.data.remote.WikipediaClient
import com.secondmind.app.ui.vault.HomeSections
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException

/** Posters from Wikipedia, the Movies wall, and the Home sections: plain logic checked without a phone. */
class MoviesTest {
    private val server = MockWebServer()
    private lateinit var wiki: WikipediaClient

    @Before
    fun start() {
        server.start()
        wiki = WikipediaClient("http://${server.hostName}:${server.port}")
    }

    @After
    fun stop() = server.shutdown()

    private val twoPages = """{"batchcomplete":true,"query":{"pages":[
        {"pageid":1,"ns":0,"title":"Irumudi 2","index":2,"description":"Indian film","fullurl":"https://en.wikipedia.org/wiki/Irumudi_2"},
        {"pageid":2,"ns":0,"title":"Irumudi (2026 film)","index":1,"description":"2026 Indian Tamil-language film","fullurl":"https://en.wikipedia.org/wiki/Irumudi_(2026_film)","thumbnail":{"source":"https://upload.wikimedia.org/p.jpg","width":300,"height":450}}]}}"""

    private val noResults = """{"batchcomplete":true}"""

    // ---- Wikipedia ----

    @Test
    fun theFilmPageAndPosterAreFound() {
        server.enqueue(MockResponse().setBody(twoPages))

        val film = wiki.findFilm("Irumudi", "2026")!!

        assertEquals("https://en.wikipedia.org/wiki/Irumudi_(2026_film)", film.pageUrl)
        assertEquals("https://upload.wikimedia.org/p.jpg", film.posterUrl)
        val req = server.takeRequest()
        assertEquals("Irumudi 2026 film", req.requestUrl?.queryParameter("gsrsearch"))
        assertTrue(req.getHeader("User-Agent").orEmpty().contains("Snag"))
    }

    @Test
    fun aPageThatIsNotAFilmIsNeverTaken() {
        val seen = """{"query":{"pages":[{"pageid":5,"title":"Seen","index":1,"description":"Past participle of see","fullurl":"https://en.wikipedia.org/wiki/Seen"}]}}"""
        server.enqueue(MockResponse().setBody(seen))
        server.enqueue(MockResponse().setBody(seen))

        assertNull(wiki.findFilm("Seen"))
        assertEquals(2, server.requestCount) // "film", then "television series"
    }

    @Test
    fun aWikipediaOutageIsAnErrorNotAnAnswerOfNoFilm() {
        server.enqueue(MockResponse().setResponseCode(503))
        try {
            wiki.findFilm("Anything")
            fail("expected an IOException")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("503"))
        }
    }

    @Test
    fun pagesCanComeAsAnArrayOrAsAnObject() {
        val asObject = """{"query":{"pages":{"12":{"pageid":12,"title":"Kalki 2898 AD","index":1,"description":"2024 Indian film","fullurl":"https://en.wikipedia.org/wiki/Kalki_2898_AD"}}}}"""
        assertEquals("Kalki 2898 AD", WikipediaClient.parse(asObject).single().title)
        assertEquals(2, WikipediaClient.parse(twoPages).size)
        assertTrue(WikipediaClient.parse("not json").isEmpty())
    }

    @Test
    fun theRightYearAndAPosterWinBetweenTwoFilmsWithTheSameName() {
        fun page(title: String, desc: String, thumb: String, rank: Int) = WikiPage(title, rank, desc, thumb, "https://en.wikipedia.org/wiki/${title.replace(' ', '_')}")
        val pages = listOf(
            page("Mandaadi (2011 film)", "2011 Indian film", "https://u/a.jpg", 1),
            page("Mandaadi (2026 film)", "2026 Indian film", "https://u/b.jpg", 2)
        )
        assertEquals("https://u/b.jpg", WikipediaClient.pick("Mandaadi", "2026", pages)!!.posterUrl)
        assertEquals("https://u/a.jpg", WikipediaClient.pick("Mandaadi", "", pages)!!.posterUrl)
        assertNull(WikipediaClient.pick("Mandaadi 2", "", pages))
    }

    // ---- Poster cache ----

    private class MemStore : MovieInfoStore {
        val map = HashMap<String, MovieInfo>()
        override fun get(key: String) = map[key]
        override fun put(info: MovieInfo) { map[info.key] = info }
    }

    private val day = 24L * 60 * 60 * 1000

    @Test
    fun eachFilmIsLookedUpOnceAndRemembered() {
        val store = MemStore()
        val service = PosterService(wiki, store) { 1_000L }
        server.enqueue(MockResponse().setBody(twoPages))

        val first = service.lookup("Irumudi", "2026")!!
        val second = service.lookup("Irumudi", "2026")!!

        assertTrue(first.found)
        assertEquals(first, second)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aFilmWikipediaLacksIsAskedAgainOnlyAfterAFewDays() {
        var now = 1_000L
        val store = MemStore()
        val service = PosterService(wiki, store) { now }
        repeat(2) { server.enqueue(MockResponse().setBody(noResults)) }

        assertFalse(service.lookup("Zorblax", "")!!.found)
        assertEquals(2, server.requestCount)

        now += day
        service.lookup("Zorblax", "")
        assertEquals(2, server.requestCount) // still remembered

        now += 3 * day
        repeat(2) { server.enqueue(MockResponse().setBody(noResults)) }
        service.lookup("Zorblax", "")
        assertEquals(4, server.requestCount)
    }

    @Test
    fun noNetworkRemembersNothingAndStopsQuietly() {
        val store = MemStore()
        val service = PosterService(wiki, store) { 1L }
        server.enqueue(MockResponse().setResponseCode(500))

        val asked = service.ensure(listOf(com.secondmind.app.data.movies.MovieRequest("A"), com.secondmind.app.data.movies.MovieRequest("B")))

        assertEquals(0, asked)
        assertTrue(store.map.isEmpty())
        assertEquals(1, server.requestCount)
    }

    // ---- Names, keys, storage ----

    @Test
    fun filmNamesAndYearsAreReadFromTheTitleOrTheDescription() {
        assertEquals("Irumudi" to "2026", MovieNames.parse("Irumudi (2026)").let { it.name to it.year })
        assertEquals("Seen" to "2026", MovieNames.parse("Seen", "2026 action comedy movie").let { it.name to it.year })
        assertEquals("Kalki 2898 AD" to "", MovieNames.parse("Kalki 2898 AD", "sci-fi epic").let { it.name to it.year })
    }

    @Test
    fun theSameFilmWrittenTwoWaysGivesTheSameKey() {
        assertEquals(MovieInfo.keyOf("Om: Chapter 1"), MovieInfo.keyOf("om chapter 1"))
    }

    @Test
    fun filmInfoSurvivesSavingAndLoading() {
        val a = MovieInfo("irumudi", "Irumudi", "https://p/1.jpg", "https://w/1", "2026 film", 5L)
        val b = MovieInfo("seen", "Seen", "", "", "", 6L)
        val back = MovieInfo.fromJson(MovieInfo.toJson(listOf(a, b)))
        assertEquals(a, back["irumudi"])
        assertEquals(b, back["seen"])
        assertTrue(MovieInfo.fromJson("garbage").isEmpty())
        assertFalse(b.found)
        assertTrue(b.isStale(6L + 4 * day))
        assertFalse(a.isStale(6L + 40 * day)) // a film with a poster is final
    }

    @Test
    fun aPageTitleIsReadFromTheStartOfAPage() {
        assertEquals("Tom & Jerry – Home", HttpPageProbe.titleOf("<html><head><TITLE>\n Tom &amp; Jerry –\n Home </TITLE></head>"))
        assertEquals("", HttpPageProbe.titleOf("<html>no title</html>"))
    }

    // ---- The wall ----

    private fun save(
        id: String, title: String, category: String, created: Long, pinned: Boolean = false,
        status: String = ItemStatus.READY, links: List<ResolvedLinkEntity> = emptyList()
    ) = VaultItemWithLinks(VaultItemEntity(id = id, title = title, category = category, createdAt = created, isPinned = pinned, status = status), links)

    private fun film(itemId: String, label: String, order: Int = 0, desc: String = "", type: String = "MOVIE", url: String = SearchLinks.google(label)) =
        ResolvedLinkEntity(itemId = itemId, label = label, description = desc, entityType = type, url = url, sortOrder = order)

    @Test
    fun aSaveWithFiveFilmsGivesFiveEntriesWithTheirPostersAndPages() {
        val names = listOf("Om Chapter 1", "Irumudi", "Mandaadi", "Seen", "Raakshasa")
        val item = save("a", "Top 5 South Movies", VaultCategories.MOVIE, 10, links = names.mapIndexed { i, n -> film("a", n, i, "2026 film") })
        val info = mapOf(MovieInfo.keyOf("Irumudi") to MovieInfo("irumudi", "Irumudi", "https://p/i.jpg", "https://en.wikipedia.org/wiki/Irumudi", "", 1L))

        val shelf = MovieShelf.build(listOf(item), info)

        assertEquals(names, shelf.map { it.name })
        val irumudi = shelf[1]
        assertEquals("https://p/i.jpg", irumudi.posterUrl)
        assertEquals("https://en.wikipedia.org/wiki/Irumudi", irumudi.pageUrl)
        assertEquals("2026", irumudi.year)
        assertEquals(SearchLinks.imdb("Seen"), shelf[3].pageUrl) // no page known yet: an IMDb search, never a random site
        assertEquals("", shelf[3].posterUrl)
    }

    @Test
    fun aFilmSavedTwiceShowsOnceAndIsPinnedIfEitherSaveIs() {
        val a = save("a", "Reel A", VaultCategories.MOVIE, 20, pinned = false, links = listOf(film("a", "Kalki 2898 AD")))
        val b = save("b", "Reel B", VaultCategories.MOVIE, 10, pinned = true, links = listOf(film("b", "kalki 2898 ad")))

        val shelf = MovieShelf.build(listOf(a, b), emptyMap())

        assertEquals(1, shelf.size)
        assertTrue(shelf.single().pinned)
        assertEquals("a", shelf.single().itemId) // the newest save
    }

    @Test
    fun aMovieSaveWithoutFilmLinksShowsUnderItsOwnTitleAndOtherSavesAreLeftOut() {
        val platformOnly = save("a", "Jawan (2023)", VaultCategories.MOVIE, 5, links = listOf(film("a", "Netflix", type = "WEBSITE", url = "https://www.netflix.com/in/")))
        val tool = save("b", "Cool Tool", VaultCategories.TOOL, 6, links = listOf(film("b", "Cool Tool", type = "WEBSITE")))
        val researching = save("c", "Researching link...", VaultCategories.MOVIE, 7, status = ItemStatus.RESEARCHING)

        val shelf = MovieShelf.build(listOf(platformOnly, tool, researching), emptyMap())

        assertEquals(listOf("Jawan"), shelf.map { it.name })
        assertEquals("2023", shelf.single().year)
    }

    @Test
    fun aFilmLinkInsideAnotherKindOfSaveStillShowsOnTheWall() {
        val study = save("a", "Film school tips", VaultCategories.STUDY, 5, links = listOf(film("a", "Parasite", type = "MOVIE")))
        assertEquals(listOf("Parasite"), MovieShelf.build(listOf(study), emptyMap()).map { it.name })
    }

    // ---- Home sections ----

    @Test
    fun homeIsSplitIntoPinnedRecentAndEarlierWithNothingShownTwice() {
        val items = (1..10).map { save("s$it", "Save $it", VaultCategories.TOOL, it.toLong(), pinned = it == 2 || it == 9) }

        val sections = HomeSections.of(items)

        assertEquals(listOf("s9", "s2"), sections.pinned.map { it.item.id })
        assertEquals(listOf("s10", "s8", "s7", "s6", "s5", "s4"), sections.recent.map { it.item.id })
        assertEquals(listOf("s3", "s1"), sections.earlier.map { it.item.id })
        val all = sections.pinned + sections.recent + sections.earlier
        assertEquals(10, all.map { it.item.id }.toSet().size)
        assertNotNull(sections)
    }

    @Test
    fun withFewSavesEverythingIsRecentAndEarlierIsEmpty() {
        val sections = HomeSections.of(listOf(save("a", "A", VaultCategories.TOOL, 1), save("b", "B", VaultCategories.TOOL, 2)))
        assertTrue(sections.pinned.isEmpty())
        assertEquals(listOf("b", "a"), sections.recent.map { it.item.id })
        assertTrue(sections.earlier.isEmpty())
    }
}
