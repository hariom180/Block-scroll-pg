package com.secondmind.app

import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.remote.TavilyException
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

/** What the app sends to Tavily and how it reads the answer, against a local fake server. */
class TavilyClientTest {
    private val server = MockWebServer()
    private val log = mutableListOf<AiLogEntry>()
    private lateinit var client: TavilyClient

    @Before
    fun start() {
        server.start()
        client = TavilyClient(baseUrl = "http://${server.hostName}:${server.port}", onLog = log::add)
    }

    @After
    fun stop() = server.shutdown()

    private fun hits(vararg rows: Triple<String, String, String>): MockResponse {
        val arr = JSONArray()
        rows.forEach { (title, url, content) ->
            arr.put(JSONObject().put("title", title).put("url", url).put("content", content).put("score", 0.9))
        }
        return MockResponse().setBody(JSONObject().put("results", arr).toString())
    }

    @Test
    fun sendsTheKeyAsBearerAndAsksForABasicSearch() {
        server.enqueue(hits(Triple("VN", "https://play.google.com/store/apps/details?id=a.b", "Editor")))

        client.search("tvly-secret", "VN Video Editor Android app", listOf("play.google.com"), 3)

        val sent = server.takeRequest()
        assertEquals("/search", sent.path)
        assertEquals("Bearer tvly-secret", sent.getHeader("Authorization"))
        val body = JSONObject(sent.body.readUtf8())
        assertEquals("VN Video Editor Android app", body.getString("query"))
        assertEquals("basic", body.getString("search_depth"))
        assertEquals(3, body.getInt("max_results"))
        assertEquals("play.google.com", body.getJSONArray("include_domains").getString(0))
        assertFalse(body.toString().contains("tvly-secret"))
    }

    @Test
    fun readsTitlesAddressesAndSnippets() {
        server.enqueue(
            hits(
                Triple("remove.bg", "https://www.remove.bg/", "Remove   image\nbackgrounds."),
                Triple("Broken", "javascript:alert(1)", "x"),
                Triple("Other", "https://example.com/a", "y")
            )
        )

        val found = client.search("k", "remove.bg")

        assertEquals(2, found.size)
        assertEquals("remove.bg", found[0].title)
        assertEquals("https://www.remove.bg/", found[0].url)
        assertEquals("remove.bg", found[0].host)
        assertEquals("Remove image backgrounds.", found[0].snippet)
    }

    @Test
    fun anEmptyOrOddAnswerGivesNoHitsInsteadOfACrash() {
        server.enqueue(MockResponse().setBody("""{"results":[]}"""))
        server.enqueue(MockResponse().setBody("not json"))

        assertTrue(client.search("k", "a").isEmpty())
        assertTrue(client.search("k", "b").isEmpty())
    }

    @Test
    fun eachKindOfRefusalHasItsOwnPlainMessage() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(432).setBody("{}"))

        val bad = runCatching { client.search("k", "q") }.exceptionOrNull() as TavilyException
        val busy = runCatching { client.search("k", "q") }.exceptionOrNull() as TavilyException
        val used = runCatching { client.search("k", "q") }.exceptionOrNull() as TavilyException

        assertEquals(401, bad.code)
        assertTrue(bad.message!!.contains("did not accept"))
        assertEquals(429, busy.code)
        assertTrue(busy.message!!.contains("busy"))
        assertEquals(432, used.code)
        assertTrue(used.message!!.contains("used up"))
    }

    @Test
    fun theLogNeverContainsTheKey() {
        server.enqueue(hits(Triple("a", "https://a.com", "b")))
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))

        client.search("tvly-secret", "one")
        runCatching { client.search("tvly-secret", "two") }

        assertEquals(2, log.size)
        assertTrue(log.none { it.toString().contains("tvly-secret") })
        assertEquals(200, log[0].code)
        assertEquals(401, log[1].code)
    }

    @Test
    fun theKeyTestReportsSuccessAndFailure() {
        server.enqueue(hits(Triple("Tavily", "https://tavily.com", "Search API")))
        assertTrue(client.test("good").getOrThrow().startsWith("Connected"))

        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        assertTrue(client.test("bad").isFailure)
    }
}
