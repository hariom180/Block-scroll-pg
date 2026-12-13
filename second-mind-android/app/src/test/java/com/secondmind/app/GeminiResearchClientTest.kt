package com.secondmind.app

import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.remote.GeminiException
import com.secondmind.app.data.remote.GeminiModels
import com.secondmind.app.data.remote.GeminiResearchClient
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

/** Checks what the app sends to Gemini and how it treats each kind of answer, against a local fake server. */
class GeminiResearchClientTest {
    private val server = MockWebServer()
    private val log = mutableListOf<AiLogEntry>()
    private lateinit var client: GeminiResearchClient

    @Before
    fun start() {
        server.start()
        client = GeminiResearchClient(server.url("/v1beta").toString(), log::add)
    }

    @After
    fun stop() = server.shutdown()

    private val item = VaultItemEntity(id = "1", sourcePlatform = "TEXT", userGuidance = "find the official site")

    private val card = """{"title":"remove.bg","summary":"Removes image backgrounds.","category":"Tool / Website",
        "primary_url":"https://www.remove.bg","is_primary_verified":true,"tags":["ai"],
        "resolved_links":[{"label":"remove.bg","url":"https://www.remove.bg","is_verified":true}]}"""

    private fun reply(text: String, searched: Boolean): MockResponse {
        val parts = JSONArray()
            .put(JSONObject().put("text", "private reasoning").put("thought", true))
            .put(JSONObject().put("text", text))
        val candidate = JSONObject().put("content", JSONObject().put("parts", parts))
        if (searched) {
            candidate.put("groundingMetadata", JSONObject().put("webSearchQueries", JSONArray().put("remove.bg")))
        }
        return MockResponse().setBody(JSONObject().put("candidates", JSONArray().put(candidate)).toString())
    }

    private fun failure(code: Int, message: String) =
        MockResponse().setResponseCode(code).setBody(JSONObject().put("error", JSONObject().put("message", message)).toString())

    @Test
    fun sendsKeyInHeaderAndReadsTheSummary() {
        server.enqueue(reply("```json\n$card\n```", searched = true))

        val result = client.enrichItem(item, "test-key", GeminiModels.FAST)

        assertEquals("Removes image backgrounds.", result.summary)
        assertTrue(result.isPrimaryVerified)
        val sent = server.takeRequest()
        assertEquals("/v1beta/models/gemini-3.5-flash-lite:generateContent", sent.path)
        assertEquals("test-key", sent.getHeader("x-goog-api-key"))
        val body = sent.body.readUtf8()
        assertTrue(body.contains("find the official site"))
        assertTrue(body.contains("google_search"))
        assertFalse(body.contains("test-key"))
        assertEquals(200, log.single().code)
    }

    @Test
    fun linksStayUnverifiedWhenNoSearchRan() {
        server.enqueue(reply(card, searched = false))

        val result = client.enrichItem(item, "k", GeminiModels.FAST)

        assertFalse(result.isPrimaryVerified)
        assertFalse(result.links.single().isVerified)
    }

    @Test
    fun retriesWithoutSearchWhenSearchIsRefused() {
        server.enqueue(failure(429, "Search quota exceeded"))
        server.enqueue(reply(card, searched = false))

        assertEquals("remove.bg", client.enrichItem(item, "k", GeminiModels.FAST).title)

        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("google_search"))
        assertEquals(listOf(429, 200), log.map { it.code })
    }

    @Test
    fun missingModelFailsAtOnceWithAReadableReason() {
        server.enqueue(failure(404, "model not found"))

        val error = runCatching { client.enrichItem(item, "k", "gemini-old") }.exceptionOrNull() as GeminiException

        assertTrue(error.message!!.contains("gemini-old is not available"))
        assertFalse(error.retryable)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun badKeyIsNotRetried() {
        server.enqueue(failure(400, "API key not valid. Please pass a valid API key."))

        val error = runCatching { client.enrichItem(item, "k", GeminiModels.FAST) }.exceptionOrNull() as GeminiException

        assertTrue(error.badKey)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun youtubeShortIsSentAsAWatchableVideo() {
        server.enqueue(reply(card, searched = true))

        client.enrichItem(
            VaultItemEntity(id = "2", sourcePlatform = "YOUTUBE", sourceUrl = "https://youtube.com/shorts/abc123XYZ"),
            "k",
            GeminiModels.FAST
        )

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val first = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0)
        assertEquals("https://www.youtube.com/watch?v=abc123XYZ", first.getJSONObject("file_data").getString("file_uri"))
    }
}
