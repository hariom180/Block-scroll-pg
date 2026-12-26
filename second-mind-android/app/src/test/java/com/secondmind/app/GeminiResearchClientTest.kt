package com.secondmind.app

import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.local.LimitKind
import com.secondmind.app.data.local.UsageEvent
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
        client = GeminiResearchClient(server.url("/v1beta").toString(), log::add, youtubeMetaUrl = "")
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

    @Test
    fun movieCategoryAndMisheardVoiceAreExplainedToGemini() {
        server.enqueue(reply(card, searched = false))

        client.enrichItem(
            VaultItemEntity(id = "3", sourcePlatform = "TEXT", userGuidance = "ye movie hai naam save kar lo"),
            "k",
            GeminiModels.FAST
        )

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val system = body.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(system.contains("Movie / Show"))
        assertTrue(system.contains("speech-to-text"))
        val user = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").toString()
        assertTrue(user.contains("names may be misspelt"))
    }

    @Test
    fun youtubeTitleIsAddedSoNamesCanBeSpeltRight() {
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse =
                if (request.path.orEmpty().startsWith("/oembed")) {
                    MockResponse().setBody("""{"title":"Interstellar Official Trailer","author_name":"Paramount"}""")
                } else {
                    reply(card, searched = false)
                }
        }
        val withTitle = GeminiResearchClient(server.url("/v1beta").toString(), log::add, youtubeMetaUrl = server.url("/oembed").toString())

        withTitle.enrichItem(
            VaultItemEntity(id = "4", sourcePlatform = "YOUTUBE", sourceUrl = "https://youtu.be/abc123XYZ"),
            "k",
            GeminiModels.FAST
        )

        var sawTitle = false
        repeat(server.requestCount) {
            val r = server.takeRequest()
            if (r.path.orEmpty().contains("generateContent") && r.body.readUtf8().contains("Interstellar Official Trailer")) sawTitle = true
        }
        assertTrue(sawTitle)
    }

    private fun quotaFailure(quotaId: String, limit: String, retry: String) = MockResponse().setResponseCode(429).setBody(
        JSONObject().put(
            "error",
            JSONObject()
                .put("code", 429)
                .put("message", "You exceeded your current quota, please check your plan and billing details.")
                .put("status", "RESOURCE_EXHAUSTED")
                .put(
                    "details",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("@type", "type.googleapis.com/google.rpc.QuotaFailure")
                                .put(
                                    "violations",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("quotaMetric", "generativelanguage.googleapis.com/generate_content_free_tier_requests")
                                            .put("quotaId", quotaId)
                                            .put("quotaValue", limit)
                                            .put("quotaDimensions", JSONObject().put("model", "gemini-3.5-flash-lite"))
                                    )
                                )
                        )
                        .put(JSONObject().put("@type", "type.googleapis.com/google.rpc.RetryInfo").put("retryDelay", retry))
                )
        ).toString()
    )

    @Test
    fun dailyLimitErrorStatesTheLimitAndResetTime() {
        server.enqueue(quotaFailure("GenerateRequestsPerDayPerProjectPerModel-FreeTier", "20", "41s"))
        server.enqueue(quotaFailure("GenerateRequestsPerDayPerProjectPerModel-FreeTier", "20", "41s"))

        val error = runCatching { client.enrichItem(item, "k", GeminiModels.FAST) }.exceptionOrNull() as GeminiException

        assertEquals(429, error.code)
        assertEquals(LimitKind.PER_DAY, error.quota?.kind)
        assertEquals(20L, error.quota?.limit)
        assertEquals(41, error.quota?.retryAfterSec)
        assertTrue(error.message!!.contains("Daily free limit reached"))
        assertTrue(error.message!!.contains("(20 a day)"))
    }

    @Test
    fun searchRefusedWithLimitZeroIsReportedAsSearchNotIncluded() {
        server.enqueue(quotaFailure("GenerateRequestsPerDayPerProjectPerModel-FreeTier", "0", "10s"))
        server.enqueue(reply(card, searched = false))
        val usage = mutableListOf<UsageEvent>()
        val tracked = GeminiResearchClient(server.url("/v1beta").toString(), log::add, usage::add)

        tracked.enrichItem(item, "k", GeminiModels.FAST)

        assertEquals(LimitKind.SEARCH, usage.first().quota?.kind)
        assertTrue(usage.first().usedSearchTool)
        assertEquals(listOf(429, 200), usage.map { it.code })
    }

    @Test
    fun tokensAreCountedFromUsageMetadata() {
        val parts = JSONArray().put(JSONObject().put("text", card))
        val candidate = JSONObject().put("content", JSONObject().put("parts", parts))
        val body = JSONObject()
            .put("candidates", JSONArray().put(candidate))
            .put("usageMetadata", JSONObject().put("promptTokenCount", 120).put("totalTokenCount", 200))
        server.enqueue(MockResponse().setBody(body.toString()))
        val usage = mutableListOf<UsageEvent>()
        val tracked = GeminiResearchClient(server.url("/v1beta").toString(), log::add, usage::add)

        tracked.enrichItem(item, "k", GeminiModels.FAST)

        assertEquals(120L, usage.single().promptTokens)
        assertEquals(80L, usage.single().outputTokens)
    }

    @Test
    fun searchIsSkippedWhileKnownToBeRefused() {
        server.enqueue(reply(card, searched = false))
        val tracked = GeminiResearchClient(server.url("/v1beta").toString(), log::add, searchBlocked = { true })

        tracked.enrichItem(item, "k", GeminiModels.FAST)

        assertEquals(1, server.requestCount)
        assertFalse(server.takeRequest().body.readUtf8().contains("google_search"))
    }

    @Test
    fun researchAsksForSearchWordsAndReadsThemCleaned() {
        server.enqueue(
            reply(
                """{"title":"VN","summary":"Editor.","category":"Tool / Website","tags":["video","editing"],
                "aliases":["एडिटिंग","Editing","वीडियो एडिटर","video editor","एडिटिंग","#reels, banana"],"resolved_links":[]}""",
                searched = false
            )
        )

        val result = client.enrichItem(item, "k", GeminiModels.FAST)

        // Repeats and words that are already tags are dropped; commas and hashes are cleaned.
        assertEquals(listOf("एडिटिंग", "वीडियो एडिटर", "video editor", "reels banana"), result.aliases)
        assertTrue(server.takeRequest().body.readUtf8().contains("ALIASES"))
    }

    @Test
    fun aReplyWithoutSearchWordsStillWorks() {
        server.enqueue(reply(card, searched = false))
        assertTrue(client.enrichItem(item, "k", GeminiModels.FAST).aliases.isEmpty())
    }

    @Test
    fun searchWordsForOlderSavesCostOneCheapRequest() {
        server.enqueue(reply("""{"items":[{"n":1,"aliases":["एडिटिंग","video editor"]},{"n":2,"aliases":[]},{"n":0,"aliases":["bad"]}]}""", searched = false))

        val out = client.suggestAliases("k", GeminiModels.FAST, listOf("1|VN|Tools|video|Editor", "2|Goa|Places|goa|Trip"))

        assertEquals(mapOf(1 to listOf("एडिटिंग", "video editor")), out)
        val body = JSONObject(server.takeRequest().body.readUtf8())
        assertFalse(body.toString().contains("google_search"))
        assertTrue(body.toString().contains("1|VN|Tools"))
        assertEquals("minimal", body.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel"))
    }

    @Test
    fun unreadableSearchWordRepliesGiveNothingInsteadOfCrashing() {
        server.enqueue(reply("sorry, no", searched = false))
        assertTrue(client.suggestAliases("k", GeminiModels.FAST, listOf("1|VN|Tools|video|Editor")).isEmpty())
    }
}
