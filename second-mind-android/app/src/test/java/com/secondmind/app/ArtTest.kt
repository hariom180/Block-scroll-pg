package com.secondmind.app

import com.secondmind.app.data.art.ArtEntry
import com.secondmind.app.data.art.ArtKeys
import com.secondmind.app.data.art.ArtRequest
import com.secondmind.app.data.art.ArtService
import com.secondmind.app.data.art.ArtStore
import com.secondmind.app.data.art.LinkArt
import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.art.MediaShelf
import com.secondmind.app.data.art.SongLookup
import com.secondmind.app.data.art.SongNames
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieInfoStore
import com.secondmind.app.data.movies.PosterService
import com.secondmind.app.data.remote.EnrichedResult
import com.secondmind.app.data.remote.ImdbClient
import com.secondmind.app.data.remote.ItunesClient
import com.secondmind.app.data.remote.PlayStoreClient
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.WikipediaClient
import com.secondmind.app.data.remote.YouTubeClient
import com.secondmind.app.data.search.LinkFinder
import com.secondmind.app.data.search.LinkTypes
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException

/** Posters, song covers with their YouTube video, and app icons: every source is read and checked without a phone. */
class ArtTest {
    private val server = MockWebServer()
    private fun base() = "http://${server.hostName}:${server.port}"

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private class MemMovies : MovieInfoStore {
        val map = HashMap<String, MovieInfo>()
        override fun get(key: String) = map[key]
        override fun put(info: MovieInfo) { map[info.key] = info }
    }

    private class MemArt : ArtStore {
        val map = HashMap<String, ArtEntry>()
        override fun art(key: String) = map[key]
        override fun putArt(entry: ArtEntry) { map[entry.key] = entry }
    }

    // ---- IMDb ----

    private val imdbAnswer = """{"d":[
        {"i":{"height":3000,"imageUrl":"https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg","width":2000},"id":"tt1375666","l":"Inception","q":"feature","qid":"movie","rank":10,"s":"Leonardo DiCaprio, Joseph Gordon-Levitt","y":2010},
        {"id":"nm0000138","l":"Leonardo DiCaprio","q":"","rank":20,"s":"Actor"},
        {"id":"tt0000001","l":"Inception: The Cobol Job","qid":"short","rank":30,"y":2010}],"q":"inception","v":1}"""

    @Test
    fun imdbGivesThePosterAndTheFilmsOwnPage() {
        server.enqueue(MockResponse().setBody(imdbAnswer))

        val t = ImdbClient(base()).find("Inception", "2010")!!

        assertEquals("https://www.imdb.com/title/tt1375666/", t.pageUrl)
        assertEquals("https://m.media-amazon.com/images/M/MV5Babc@._V1_UX400_.jpg", t.posterUrl)
        assertEquals("2010 · Leonardo DiCaprio, Joseph Gordon-Levitt", t.blurb)
        val req = server.takeRequest()
        assertEquals("/suggestion/i/inception.json", req.path)
        assertTrue(req.getHeader("User-Agent").orEmpty().contains("Mozilla"))
    }

    @Test
    fun imdbNeverTakesAPersonOrAnotherTitle() {
        val list = ImdbClient.parse(imdbAnswer)
        assertEquals(listOf("tt1375666", "tt0000001"), list.map { it.id }) // the actor is not a title
        assertNull(ImdbClient.pick("Inception 2", "", list))
        assertNull(ImdbClient.pick("Cobol", "", list))
        assertTrue(ImdbClient.parse("not json").isEmpty())
    }

    @Test
    fun theRightYearWinsBetweenTwoFilmsWithTheSameName() {
        val a = ImdbClient.parse("""{"d":[{"id":"tt1","l":"Dhurandhar","qid":"movie","y":1990,"i":{"imageUrl":"https://m/a@._V1_.jpg"}},{"id":"tt2","l":"Dhurandhar","qid":"movie","y":2025,"i":{"imageUrl":"https://m/b@._V1_.jpg"}}]}""")
        assertEquals("tt2", ImdbClient.pick("Dhurandhar", "2025", a)!!.id)
        assertEquals("tt1", ImdbClient.pick("Dhurandhar", "", a)!!.id) // no year: the first one IMDb lists
        assertEquals("tt2", ImdbClient.pick("Dhurandhar", "2026", a)!!.id) // a year off by one still counts
    }

    // ---- Apple ----

    private val appleSong = """{"resultCount":2,"results":[
        {"trackName":"Kesariya Remix","artistName":"DJ Someone","collectionName":"Remixes","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Music/r/100x100bb.jpg","trackViewUrl":"https://music.apple.com/r","releaseDate":"2022-07-20T07:00:00Z"},
        {"trackName":"Kesariya","artistName":"Pritam & Arijit Singh","collectionName":"Brahmastra","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Music/k/100x100bb.jpg","trackViewUrl":"https://music.apple.com/k","releaseDate":"2022-07-17T07:00:00Z"}]}"""

    @Test
    fun aSongsCoverIsTheOneWithItsTitleAndArtist() {
        server.enqueue(MockResponse().setBody(appleSong))
        val hit = ItunesClient(base()).song("Kesariya", "Arijit Singh")!!
        assertEquals("Brahmastra", hit.album)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/k/600x600bb.jpg", ItunesClient.resize(hit.artUrl, 600))
        val req = server.takeRequest()
        assertEquals("song", req.requestUrl?.queryParameter("entity"))
        assertEquals("Kesariya Arijit Singh", req.requestUrl?.queryParameter("term"))
    }

    @Test
    fun aCoverFromAnotherArtistIsNotTaken() {
        val hits = ItunesClient.parse(appleSong)
        assertNull(ItunesClient.pickSong("Kesariya", "Nobody Else Entirely", hits))
        assertEquals("Brahmastra", ItunesClient.pickSong("Kesariya", "", hits)!!.album) // the exact title, not "Kesariya Remix"
    }

    @Test
    fun aLabelWrittenArtistFirstStillFindsTheCover() {
        server.enqueue(MockResponse().setBody(appleSong))
        assertEquals("Kesariya", ItunesClient(base()).song("Arijit Singh", "Kesariya")!!.name)
    }

    @Test
    fun aFilmPosterNeedsTheWholeTitle() {
        val hits = ItunesClient.parse("""{"results":[{"trackName":"Kalki 2898 AD (Hindi)","artistName":"Nag Ashwin","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Video/p/100x100bb.jpg","releaseDate":"2024-06-27T07:00:00Z"}]}""")
        assertEquals("Nag Ashwin", ItunesClient.pickMovie("Kalki 2898 AD", "2024", hits)!!.artist)
        assertNull(ItunesClient.pickMovie("Kalki", "2024", hits))
    }

    // ---- Play Store ----

    @Test
    fun anAppIconIsReadFromItsPlayPage() {
        val page = """<html><head><meta property="og:title" content="VN"/><script type="application/ld+json">{"@type":"SoftwareApplication","name":"VN","image":"https://play-lh.googleusercontent.com/abcDEF=w480-h960-rw"}</script></head></html>"""
        assertEquals("https://play-lh.googleusercontent.com/abcDEF=s256-rw", PlayStoreClient.iconFrom(page))
        val og = """<meta property="og:image" content="https://play-lh.googleusercontent.com/zzz=s512-rw">"""
        assertEquals("https://play-lh.googleusercontent.com/zzz=s256-rw", PlayStoreClient.iconFrom(og))
        assertNull(PlayStoreClient.iconFrom("""<meta property="og:image" content="https://evil.example.com/x.png">"""))
        assertNull(PlayStoreClient.iconFrom("<html></html>"))
    }

    @Test
    fun thePackageNameIsReadOnlyFromARealPlayAddress() {
        assertEquals("com.vnapp.editor", PlayStoreClient.packageOf("https://play.google.com/store/apps/details?id=com.vnapp.editor&hl=en"))
        assertNull(PlayStoreClient.packageOf("https://play.google.com/store/search?q=vn&c=apps"))
        assertNull(PlayStoreClient.packageOf("https://example.com/store/apps/details?id=com.vnapp.editor"))
    }

    @Test
    fun theIconIsFetchedFromThePlayPage() {
        server.enqueue(MockResponse().setBody("""<meta name="twitter:image" content="https://play-lh.googleusercontent.com/q=w240-h480-rw">"""))
        assertEquals("https://play-lh.googleusercontent.com/q=s256-rw", PlayStoreClient(base()).icon("com.vnapp.editor"))
        assertEquals("/store/apps/details?id=com.vnapp.editor&hl=en&gl=in", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(PlayStoreClient(base()).icon("com.nothing.here"))
    }

    // ---- YouTube ----

    private fun results(vararg rows: Triple<String, String, String>): String {
        val items = rows.joinToString(",") { (id, title, channel) ->
            """{"videoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]},"ownerText":{"runs":[{"text":"$channel"}]}}}"""
        }
        return """<html><script nonce="x">var ytInitialData = {"contents":{"twoColumn":{"list":[{"shelf":[$items]}]}},"note":"a } brace { in text"};</script><script>other()</script></html>"""
    }

    @Test
    fun theOfficialVideoBeatsACoverAndARemix() {
        val page = results(
            Triple("aaaaaaaaaaa", "Kesariya cover by Riya", "Riya Sings"),
            Triple("bbbbbbbbbbb", "Kesariya (Full Video) - Brahmastra | Arijit Singh", "Sony Music India"),
            Triple("ccccccccccc", "Kesariya remix", "DJ X")
        )
        val videos = YouTubeClient.parse(page)
        assertEquals(3, videos.size)
        assertEquals("bbbbbbbbbbb", YouTubeClient.best("Kesariya", "Arijit Singh", videos)!!.id)
        assertEquals("https://www.youtube.com/watch?v=bbbbbbbbbbb", YouTubeClient.best("Kesariya", "Arijit Singh", videos)!!.url)
    }

    @Test
    fun aVideoThatIsAnotherSongIsNeverTaken() {
        val videos = YouTubeClient.parse(results(Triple("ddddddddddd", "Apna Bana Le", "T-Series")))
        assertNull(YouTubeClient.best("Kesariya", "Arijit Singh", videos))
    }

    @Test
    fun ifThePageChangedTheFirstVideoIdIsStillUsed() {
        val odd = """<html>{"videoRenderer":{"videoId":"eeeeeeeeeee","thumbnail":{}}} {"videoRenderer":{"videoId":"fffffffffff"}}</html>"""
        val videos = YouTubeClient.parse(odd)
        assertEquals(listOf("eeeeeeeeeee", "fffffffffff"), videos.map { it.id })
        assertEquals("eeeeeeeeeee", YouTubeClient.best("Anything", "", videos)!!.id)
        assertTrue(YouTubeClient.parse("<html>nothing</html>").isEmpty())
    }

    @Test
    fun theSearchAsksForVideosOnly() {
        server.enqueue(MockResponse().setBody(results(Triple("bbbbbbbbbbb", "Kesariya Official Audio", "Sony Music"))))
        val v = YouTubeClient(base()).findSong("Kesariya", "Arijit Singh")!!
        assertEquals("bbbbbbbbbbb", v.id)
        val req = server.takeRequest()
        assertEquals("EgIQAQ==", req.requestUrl?.queryParameter("sp"))
        assertEquals("Kesariya Arijit Singh official audio", req.requestUrl?.queryParameter("search_query"))
        assertTrue(req.getHeader("Cookie").orEmpty().contains("CONSENT"))
    }

    // ---- Posters: the chain ----

    private val wikiFilmNoThumb = """{"query":{"pages":[{"pageid":2,"title":"Irumudi (2026 film)","index":1,"description":"2026 Indian Tamil-language film","fullurl":"https://en.wikipedia.org/wiki/Irumudi_(2026_film)"}]}}"""
    private val wikiArticle = """{"parse":{"title":"Irumudi (2026 film)","pageid":2,"text":"<div><table class=\"infobox vevent\"><tbody><tr><td><span><img alt=\"\" src=\"//upload.wikimedia.org/wikipedia/en/thumb/a/ab/Irumudi.jpg/220px-Irumudi.jpg\" width=\"220\" height=\"326\"></span></td></tr></tbody></table></div>"}}"""

    @Test
    fun theInfoboxPosterIsReadFromTheArticle() {
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/en/thumb/a/ab/Irumudi.jpg/220px-Irumudi.jpg",
            WikipediaClient.posterInArticle(wikiArticle)
        )
        assertNull(WikipediaClient.posterInArticle("""{"parse":{"text":"<p>No box here <img src=\"//upload.wikimedia.org/x.jpg\"></p>"}}"""))
        assertNull(WikipediaClient.posterInArticle("garbage"))
    }

    @Test
    fun imdbIsTriedFirstAndWikipediaIsSkippedWhenItHasThePoster() {
        server.enqueue(MockResponse().setBody(imdbAnswer))
        val store = MemMovies()
        val service = PosterService(WikipediaClient(base()), store, imdb = ImdbClient(base()), itunes = ItunesClient(base())) { 5L }

        val info = service.lookup("Inception", "2010")!!

        assertEquals("https://www.imdb.com/title/tt1375666/", info.pageUrl)
        assertTrue(info.posterUrl.startsWith("https://m.media-amazon.com/"))
        assertEquals(1, server.requestCount)
        assertEquals(info, store.get(MovieInfo.keyOf("Inception")))
    }

    @Test
    fun withoutAnImdbPosterWikipediasArticleSuppliesIt() {
        server.enqueue(MockResponse().setBody("""{"d":[{"id":"tt9","l":"Irumudi","qid":"movie","y":2026,"s":"A, B"}]}"""))
        server.enqueue(MockResponse().setBody(wikiFilmNoThumb))
        server.enqueue(MockResponse().setBody(wikiArticle))
        val service = PosterService(WikipediaClient(base()), MemMovies(), imdb = ImdbClient(base()), itunes = null) { 5L }

        val info = service.lookup("Irumudi", "2026")!!

        assertEquals("https://www.imdb.com/title/tt9/", info.pageUrl) // IMDb's own page stays the main link
        assertEquals("https://upload.wikimedia.org/wikipedia/en/thumb/a/ab/Irumudi.jpg/220px-Irumudi.jpg", info.posterUrl)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun appleIsTheLastResortForAPoster() {
        server.enqueue(MockResponse().setBody("""{"d":[]}"""))
        repeat(3) { server.enqueue(MockResponse().setBody("""{"query":{}}""")) } // Wikipedia: "film", "film", "television series"
        server.enqueue(MockResponse().setBody("""{"results":[{"trackName":"Seen","artistName":"X","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/Video/s/100x100bb.jpg","releaseDate":"2026-01-01T00:00:00Z"}]}"""))
        val service = PosterService(WikipediaClient(base()), MemMovies(), imdb = ImdbClient(base()), itunes = ItunesClient(base())) { 5L }

        val info = service.lookup("Seen", "2026")!!

        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Video/s/400x600bb.jpg", info.posterUrl)
        assertEquals("", info.pageUrl) // no page, but the poster shows
        assertTrue(info.hasPoster)
    }

    @Test
    fun ifNoSourceCanBeReachedNothingIsRemembered() {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(500)) }
        val store = MemMovies()
        val service = PosterService(WikipediaClient(base()), store, imdb = ImdbClient(base()), itunes = ItunesClient(base())) { 5L }
        try {
            service.lookup("Anything", "")
            fail("expected an IOException")
        } catch (e: IOException) {
            assertTrue(store.map.isEmpty())
        }
    }

    @Test
    fun anOldAnswerWithoutAPosterIsSearchedAgainAtOnceButOneWithAPosterIsFinal() {
        val old = MovieInfo("irumudi", "Irumudi", "", "https://en.wikipedia.org/wiki/Irumudi", "", 1_000L, version = 1)
        assertTrue(old.isStale(1_001L))
        val withPoster = old.copy(posterUrl = "https://p/x.jpg")
        assertFalse(withPoster.isStale(Long.MAX_VALUE / 2))
        val back = MovieInfo.fromJson("""[{"k":"irumudi","t":"Irumudi","p":"","u":"u","b":"","c":5}]""")["irumudi"]!!
        assertEquals(1, back.version) // saved by v1.0.17, before posters came from IMDb
    }

    // ---- Songs ----

    @Test
    fun aSongLabelSplitsIntoTitleAndArtist() {
        assertEquals("Kesariya" to "Arijit Singh", SongNames.parse("Kesariya – Arijit Singh"))
        assertEquals("Kesariya" to "Arijit Singh", SongNames.parse("Kesariya - Arijit Singh"))
        assertEquals("Apna Bana Le" to "", SongNames.parse("Apna Bana Le"))
        assertEquals(ArtKeys.song("kesariya – arijit  singh"), ArtKeys.song("Kesariya - Arijit Singh"))
    }

    @Test
    fun aSongGetsItsCoverAndItsDirectVideoAndIsAskedOnlyOnce() {
        server.enqueue(MockResponse().setBody(results(Triple("bbbbbbbbbbb", "Kesariya Official Audio | Arijit Singh", "Sony Music"))))
        server.enqueue(MockResponse().setBody(appleSong))
        val store = MemArt()
        val service = ArtService(ItunesClient(base()), YouTubeClient(base()), PlayStoreClient(base()), store) { 9L }

        val first = service.find("Kesariya – Arijit Singh")!!
        val second = service.find("Kesariya – Arijit Singh")!!

        assertEquals("https://www.youtube.com/watch?v=bbbbbbbbbbb", first.linkUrl)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/Music/k/600x600bb.jpg", first.imageUrl)
        assertEquals(first, second)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun withoutAnAppleCoverTheVideosOwnPictureIsUsed() {
        server.enqueue(MockResponse().setBody(results(Triple("bbbbbbbbbbb", "Lofi Beat Official Audio", "Chill"))))
        server.enqueue(MockResponse().setBody("""{"results":[]}"""))
        val service = ArtService(ItunesClient(base()), YouTubeClient(base()), PlayStoreClient(base()), MemArt()) { 9L }

        val e = service.find("Lofi Beat")!!

        assertEquals("https://i.ytimg.com/vi/bbbbbbbbbbb/hqdefault.jpg", e.imageUrl)
        assertTrue(e.complete)
    }

    @Test
    fun aSongNobodyKnowsIsAskedAgainOnlyTheNextDayAndOfflineLeavesNoTrace() {
        var now = 1_000L
        val store = MemArt()
        val service = ArtService(ItunesClient(base()), YouTubeClient(base()), PlayStoreClient(base()), store) { now }
        server.enqueue(MockResponse().setBody("<html></html>"))
        server.enqueue(MockResponse().setBody("""{"results":[]}"""))
        assertFalse(service.find("Zorblax Song")!!.complete)
        now += 1_000
        service.find("Zorblax Song")
        assertEquals(2, server.requestCount) // still remembered
        now += 2L * 24 * 60 * 60 * 1000
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(500))
        try {
            service.find("Zorblax Song")
            fail("expected an IOException")
        } catch (e: IOException) {
            assertEquals(1, store.map.size)
            assertEquals(1_000L, store.map.values.single().checkedAt) // the old "nothing" was not overwritten
        }
    }

    @Test
    fun ensureStopsAtTheFirstNetworkProblem() {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setResponseCode(500))
        val service = ArtService(ItunesClient(base()), YouTubeClient(base()), PlayStoreClient(base()), MemArt()) { 9L }
        val asked = service.ensure(listOf(ArtRequest(ArtRequest.Kind.SONG, "A"), ArtRequest(ArtRequest.Kind.APP, "com.a.b")))
        assertEquals(0, asked)
        assertEquals(2, server.requestCount)
    }

    // ---- Links: songs go to YouTube ----

    private fun link(label: String, type: String, url: String = SearchLinks.google(label), verified: Boolean = false, desc: String = "", order: Int = 0) =
        ResolvedLinkEntity(itemId = "1", label = label, description = desc, entityType = type, url = url, isVerified = verified, sortOrder = order)

    private fun card(category: String, vararg links: ResolvedLinkEntity) = EnrichedResult(
        title = "t", summary = "s", category = category, primaryCtaLabel = "Open", primaryUrl = links.first().url,
        isPrimaryVerified = false, tags = emptyList(), aliases = emptyList(), links = links.toList()
    )

    private fun finder(songs: SongLookup?) =
        LinkFinder(TavilyClient(baseUrl = base()), songs = songs) { UserSettings(tavilyApiKey = "") }

    @Test
    fun aSongLinkBecomesItsYoutubeVideo() {
        var asked = ""
        val songs = SongLookup { label -> asked = label; ArtEntry(ArtKeys.song(label), "https://i/c.jpg", "https://www.youtube.com/watch?v=bbbbbbbbbbb", "Kesariya", "Arijit Singh", 1L) }

        val l = finder(songs).improve(card(VaultCategories.SONG, link("Kesariya – Arijit Singh", "SONG", SearchLinks.spotify("Kesariya")))).links.single()

        assertEquals("https://www.youtube.com/watch?v=bbbbbbbbbbb", l.url)
        assertTrue(l.isVerified)
        assertEquals("SONG", l.entityType)
        assertEquals("Play on YouTube", l.ctaLabel)
        assertEquals("Kesariya – Arijit Singh", asked)
        assertEquals(0, server.requestCount) // no web-search credit is spent on songs
    }

    @Test
    fun aSongNotFoundKeepsAnHonestYoutubeSearchAndAVideoFromTheAiIsKept() {
        val none = SongLookup { null }
        val l = finder(none).improve(card(VaultCategories.SONG, link("Lofi Beat", "SONG"))).links.single()
        assertEquals(SearchLinks.youtube("Lofi Beat"), l.url)
        assertFalse(l.isVerified)

        val video = link("Lofi Beat", "SONG", "https://youtu.be/bbbbbbbbbbb")
        assertEquals(video.url, finder(none).improve(card(VaultCategories.SONG, video)).links.single().url)
    }

    @Test
    fun repairingOldSongSavesOnlyTouchesLinksThatAreNotAVideo() {
        val songs = SongLookup { label -> ArtEntry(ArtKeys.song(label), "", "https://www.youtube.com/watch?v=zzzzzzzzzzz", "", "", 1L) }
        val old = link("Kesariya", "SONG", SearchLinks.spotify("Kesariya"))
        val good = link("Apna Bana Le", "SONG", "https://www.youtube.com/watch?v=abcdefghijk", verified = true)
        val site = link("Example", "WEBSITE", "https://www.example.com/")

        val fixed = finder(songs).repairSongLinks(listOf(old, good, site), VaultCategories.SONG)

        assertEquals("https://www.youtube.com/watch?v=zzzzzzzzzzz", fixed[0].url)
        assertEquals(good, fixed[1])
        assertEquals(site, fixed[2])
    }

    @Test
    fun youtubeVideosAreToldApartFromSearchesAndChannels() {
        assertTrue(LinkTypes.isYoutubeVideo("https://www.youtube.com/watch?v=abcdefghijk"))
        assertTrue(LinkTypes.isYoutubeVideo("https://youtu.be/abcdefghijk"))
        assertTrue(LinkTypes.isYoutubeVideo("https://music.youtube.com/watch?v=abcdefghijk&list=x"))
        assertFalse(LinkTypes.isYoutubeVideo("https://www.youtube.com/results?search_query=kesariya"))
        assertFalse(LinkTypes.isYoutubeVideo("https://www.youtube.com/@sonymusic"))
        assertFalse(LinkTypes.isYoutubeVideo("https://open.spotify.com/track/abc"))
        assertTrue(SearchLinks.isAnySearch(SearchLinks.youtube("kesariya")))
    }

    // ---- Which picture stands for which link ----

    private fun save(id: String, title: String, category: String, vararg links: ResolvedLinkEntity, pinned: Boolean = false, created: Long = 1L) =
        VaultItemWithLinks(
            VaultItemEntity(id = id, title = title, category = category, status = ItemStatus.READY, isPinned = pinned, createdAt = created),
            links.mapIndexed { i, l -> l.copy(itemId = id, sortOrder = i) }
        )

    @Test
    fun everyKindOfLinkHasItsOwnPicture() {
        val movies = mapOf(MovieInfo.keyOf("Irumudi") to MovieInfo("irumudi", "Irumudi", "https://p/i.jpg", "u", "", 1L))
        val art = mapOf(
            ArtKeys.song("Kesariya – Arijit Singh") to ArtEntry(ArtKeys.song("Kesariya – Arijit Singh"), "https://c/k.jpg", "https://www.youtube.com/watch?v=bbbbbbbbbbb", "", "", 1L),
            ArtKeys.app("com.vnapp.editor") to ArtEntry(ArtKeys.app("com.vnapp.editor"), "https://play-lh.googleusercontent.com/i=s256-rw", "", "", "", 1L)
        )
        fun img(l: ResolvedLinkEntity, cat: String) = LinkArt.imageFor(l, cat, movies, art)

        assertEquals("https://p/i.jpg", img(link("Irumudi", "MOVIE", "https://www.imdb.com/title/tt9/"), VaultCategories.MOVIE))
        assertEquals("https://c/k.jpg", img(link("Kesariya – Arijit Singh", "SONG", "https://www.youtube.com/watch?v=bbbbbbbbbbb"), VaultCategories.SONG))
        assertEquals("https://i.ytimg.com/vi/ccccccccccc/hqdefault.jpg", img(link("Other", "SONG", "https://youtu.be/ccccccccccc"), VaultCategories.SONG))
        assertEquals("https://play-lh.googleusercontent.com/i=s256-rw", img(link("VN", "ANDROID_APP", "https://play.google.com/store/apps/details?id=com.vnapp.editor"), VaultCategories.APP))
        assertEquals("", img(link("VN", "ANDROID_APP", SearchLinks.playStore("VN")), VaultCategories.APP)) // no package, no icon yet
        assertEquals("https://github.com/torvalds.png?size=160", img(link("linux", "GITHUB", "https://github.com/torvalds/linux"), VaultCategories.TOOL))
        assertEquals("https://www.google.com/s2/favicons?domain=remove.bg&sz=128", img(link("remove.bg", "WEBSITE", "https://www.remove.bg/"), VaultCategories.TOOL))
        assertEquals("", img(link("Cafe", "PLACE", SearchLinks.maps("Cafe")), VaultCategories.PLACE))
        assertEquals("", img(link("Search", "WEBSITE", SearchLinks.google("x")), VaultCategories.TOOL))
    }

    @Test
    fun aCardShowsUpToThreeDifferentPicturesAndKeepsPlaceForOnesStillLoading() {
        val s = save(
            "a", "Top songs", VaultCategories.SONG,
            link("One", "SONG", "https://youtu.be/aaaaaaaaaaa"), link("Two", "SONG", SearchLinks.youtube("Two")),
            link("Three", "SONG", "https://youtu.be/aaaaaaaaaaa"), link("Four", "SONG", "https://youtu.be/dddddddddd1")
        )
        val images = LinkArt.forItem(s, emptyMap(), emptyMap())
        assertEquals(3, images.size)
        assertEquals("https://i.ytimg.com/vi/aaaaaaaaaaa/hqdefault.jpg", images[0].url)
        assertEquals("", images[1].url) // "Two" has no picture yet: a lettered tile waits for it
        assertEquals("Two", images[1].label)
        assertTrue(LinkArt.forItem(save("b", "Plain", VaultCategories.IDEA, link("Cafe", "PLACE", SearchLinks.maps("Cafe"))), emptyMap(), emptyMap()).isEmpty())
    }

    @Test
    fun onlySongsAndAppsOfReadySavesAreLookedUp() {
        val researching = VaultItemWithLinks(VaultItemEntity(id = "r", status = ItemStatus.RESEARCHING), listOf(link("X", "SONG")))
        val items = listOf(
            save("a", "Songs", VaultCategories.SONG, link("Kesariya – Arijit Singh", "SONG", SearchLinks.youtube("k"))),
            save("b", "Apps", VaultCategories.APP, link("VN", "ANDROID_APP", "https://play.google.com/store/apps/details?id=com.vnapp.editor"), link("Other", "ANDROID_APP", SearchLinks.playStore("Other"))),
            save("c", "Song with no links", VaultCategories.SONG),
            researching
        )
        val r = LinkArt.requests(items)
        assertEquals(
            listOf(ArtRequest.Kind.SONG to "Kesariya – Arijit Singh", ArtRequest.Kind.APP to "com.vnapp.editor", ArtRequest.Kind.SONG to "Song with no links"),
            r.map { it.kind to it.value }
        )
    }

    @Test
    fun theLibraryHasOneShelfPerKindWithTheRightButtonTarget() {
        val movies = mapOf(MovieInfo.keyOf("Irumudi") to MovieInfo("irumudi", "Irumudi", "https://p/i.jpg", "https://www.imdb.com/title/tt9/", "", 1L))
        val key = ArtKeys.song("Kesariya – Arijit Singh")
        val art = mapOf(key to ArtEntry(key, "https://c/k.jpg", "https://www.youtube.com/watch?v=bbbbbbbbbbb", "Kesariya", "Arijit Singh", 1L))
        val items = listOf(
            save("m", "Top films", VaultCategories.MOVIE, link("Irumudi", "MOVIE", "https://en.wikipedia.org/wiki/Irumudi"), pinned = true),
            save("s", "Songs", VaultCategories.SONG, link("Kesariya – Arijit Singh", "SONG", SearchLinks.youtube("Kesariya"))),
            save("g", "A repo", VaultCategories.TOOL, link("linux", "GITHUB", "https://github.com/torvalds/linux")),
            save("w", "A site", VaultCategories.TOOL, link("remove.bg", "WEBSITE", "https://www.remove.bg/"), link("Search", "WEBSITE", SearchLinks.google("x")))
        )

        val shelf = MediaShelf.build(items, movies, art)

        val film = MediaShelf.of(shelf, MediaKind.MOVIE).single()
        assertEquals("https://www.imdb.com/title/tt9/", film.openUrl) // IMDb's page, not the old link
        assertEquals("https://p/i.jpg", film.imageUrl)
        assertTrue(film.pinned)
        val song = MediaShelf.of(shelf, MediaKind.SONG).single()
        assertEquals("Kesariya", song.name)
        assertEquals("Arijit Singh", song.subtitle)
        assertEquals("https://www.youtube.com/watch?v=bbbbbbbbbbb", song.openUrl) // the direct video, though the save only had a search
        assertEquals("https://c/k.jpg", song.imageUrl)
        assertEquals("linux", MediaShelf.of(shelf, MediaKind.REPO).single().name)
        assertEquals("torvalds", MediaShelf.of(shelf, MediaKind.REPO).single().subtitle)
        assertEquals(listOf("remove.bg"), MediaShelf.of(shelf, MediaKind.SITE).map { it.name }) // a Google search is not a site
        assertTrue(MediaShelf.of(shelf, MediaKind.APP).isEmpty())
    }

    @Test
    fun artEntriesSurviveSavingAndAnEntryWithoutAVideoIsAskedAgain() {
        val k = ArtKeys.song("A")
        val half = ArtEntry(k, "https://c/a.jpg", "", "A", "", 1_000L)
        val whole = half.copy(linkUrl = "https://www.youtube.com/watch?v=bbbbbbbbbbb")
        assertEquals(mapOf(k to whole), ArtEntry.fromJson(ArtEntry.toJson(listOf(whole))))
        assertTrue(ArtEntry.fromJson("garbage").isEmpty())
        assertTrue(half.isStale(1_000L + ArtEntry.RETRY_AFTER_MS + 1))
        assertFalse(whole.isStale(Long.MAX_VALUE / 2))
        // an app icon needs no video
        val app = ArtEntry(ArtKeys.app("a.b"), "https://i/x", "", "", "", 1L)
        assertTrue(app.complete)
    }
}
