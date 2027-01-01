package com.secondmind.app

import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.remote.EnrichedResult
import com.secondmind.app.data.remote.SearchLinks
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.WebHit
import com.secondmind.app.data.search.LinkFinder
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

/** Real links come only from a web search that matched the name; everything else stays an honest, unverified search link. */
class LinkFinderTest {
    private val server = MockWebServer()
    private var settings = UserSettings(tavilyApiKey = "tvly-key")
    private lateinit var finder: LinkFinder

    @Before
    fun start() {
        server.start()
        val tavily = TavilyClient(baseUrl = "http://${server.hostName}:${server.port}")
        finder = LinkFinder(tavily) { settings }
    }

    @After
    fun stop() = server.shutdown()

    private fun hits(vararg rows: Pair<String, String>): MockResponse {
        val arr = JSONArray()
        rows.forEach { (title, url) -> arr.put(JSONObject().put("title", title).put("url", url).put("content", "").put("score", 0.9)) }
        return MockResponse().setBody(JSONObject().put("results", arr).toString())
    }

    private fun link(label: String, type: String, url: String = SearchLinks.google(label), verified: Boolean = false) =
        ResolvedLinkEntity(itemId = "1", label = label, entityType = type, url = url, isVerified = verified)

    private fun card(vararg links: ResolvedLinkEntity, primary: String = links.first().url) = EnrichedResult(
        title = "Card", summary = "s", category = "Tool / Website", primaryCtaLabel = "Open",
        primaryUrl = primary, isPrimaryVerified = false, tags = emptyList(), links = links.toList()
    )

    @Test
    fun anAppLinkBecomesTheRealPlayStorePageAndIsVerified() {
        server.enqueue(hits("VN Video Editor - Apps on Google Play" to "https://play.google.com/store/apps/details?id=com.frontrow.vlog"))

        val out = finder.improve(card(link("VN Video Editor", "ANDROID_APP")))

        val l = out.links.single()
        assertEquals("https://play.google.com/store/apps/details?id=com.frontrow.vlog", l.url)
        assertTrue(l.isVerified)
        // The main button followed the link it used to point at.
        assertEquals(l.url, out.primaryUrl)
        assertTrue(out.isPrimaryVerified)
        val body = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("play.google.com", body.getJSONArray("include_domains").getString(0))
        assertTrue(body.getString("query").contains("VN Video Editor"))
    }

    @Test
    fun aResultThatDoesNotCarryTheNameIsNotTrusted() {
        server.enqueue(hits("CapCut - Video Editor" to "https://play.google.com/store/apps/details?id=com.lemon.lvoverseas"))

        val out = finder.improve(card(link("VN Video Editor", "ANDROID_APP")))

        val l = out.links.single()
        assertFalse(l.isVerified)
        assertEquals(SearchLinks.playStore("VN Video Editor"), l.url)
        assertFalse(out.isPrimaryVerified)
    }

    @Test
    fun aWebsiteSkipsSocialPagesAndTakesTheOwnSite() {
        server.enqueue(
            hits(
                "remove.bg (@remove.bg) on Instagram" to "https://www.instagram.com/remove.bg/",
                "remove.bg – Remove Image Background" to "https://www.remove.bg/"
            )
        )

        val l = finder.improve(card(link("remove.bg", "WEBSITE"))).links.single()

        assertEquals("https://www.remove.bg/", l.url)
        assertTrue(l.isVerified)
    }

    @Test
    fun aPlaceBecomesAMapsSearchWithoutAnyRequest() {
        val l = finder.improve(card(link("Cafe Mondegar", "PLACE"))).links.single()

        assertEquals(SearchLinks.maps("Cafe Mondegar"), l.url)
        assertFalse(l.isVerified)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun withoutAKeyNothingIsSentAndGoogleFallbacksBecomeUsefulSearches() {
        settings = settings.copy(tavilyApiKey = "")
        val real = "https://www.example.com/tool"

        val out = finder.improve(card(link("VN Video Editor", "ANDROID_APP"), link("Lofi Beat", "SONG"), link("Example", "WEBSITE", real)))

        assertEquals(SearchLinks.playStore("VN Video Editor"), out.links[0].url)
        assertEquals(SearchLinks.youtube("Lofi Beat"), out.links[1].url)
        assertEquals(real, out.links[2].url) // a real address from the AI is left as it was
        assertTrue(out.links.none { it.isVerified })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun alreadyVerifiedLinksAndSourceLinksAreLeftAlone() {
        val v = link("remove.bg", "WEBSITE", "https://www.remove.bg/", verified = true)
        val s = link("Original post", "SOURCE", "https://instagram.com/p/abc")

        val out = finder.improve(card(v, s))

        assertEquals(listOf(v, s), out.links)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun atMostFourSearchesPerCard() {
        repeat(4) { server.enqueue(hits()) }
        val six = (1..6).map { link("Tool number $it", "WEBSITE") }.toTypedArray()

        val out = finder.improve(card(*six))

        assertEquals(4, server.requestCount)
        assertEquals(6, out.links.size)
        assertTrue(out.links.none { it.isVerified })
    }

    @Test
    fun aTavilyFailureNeverBreaksTheCardAndStopsFurtherSearches() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))

        val out = finder.improve(card(link("One tool", "WEBSITE"), link("Two tool", "WEBSITE"), link("Three app", "ANDROID_APP")))

        assertEquals(1, server.requestCount)
        assertEquals(3, out.links.size)
        assertEquals(SearchLinks.playStore("Three app"), out.links[2].url)
    }

    @Test
    fun nameMatchingNeedsTheWholeNameButIgnoresFillerWords() {
        fun hit(title: String, url: String = "https://x.com/") = WebHit(title, url, "", 0.5)
        assertTrue(LinkFinder.nameMatches("VN Video Editor", hit("VN Video Editor & Maker - Apps on Google Play")))
        assertTrue(LinkFinder.nameMatches("Notion app", hit("Notion: Notes, Tasks, AI")))
        assertFalse(LinkFinder.nameMatches("VN Video Editor", hit("CapCut - Video Editor")))
        assertFalse(LinkFinder.nameMatches("", hit("Anything")))
    }
}
