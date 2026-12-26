package com.secondmind.app

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.search.AiSearchEngine
import com.secondmind.app.data.search.AiSearchException
import com.secondmind.app.data.search.SuggestionKind
import com.secondmind.app.data.search.VaultRetriever
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** AI mode and the search helpers: what is picked on the phone, what is sent, and when nothing is sent at all. */
class AiSearchTest {
    private val server = MockWebServer()
    private var asks = 0
    private var settings = UserSettings(geminiApiKey = "test-key", aiAskLimit = 20)
    private lateinit var engine: AiSearchEngine

    @Before
    fun start() {
        server.start()
        val client = GeminiResearchClient(server.url("/v1beta").toString(), {}, onUsage = { if (it.isAsk && it.code == 200) asks++ })
        engine = AiSearchEngine(client, settings = { settings }, asksToday = { asks })
    }

    @After
    fun stop() = server.shutdown()

    private fun save(
        id: String,
        title: String,
        summary: String = "",
        tags: String = "",
        category: String = VaultCategories.TOOL,
        updatedAt: Long = 1_000L,
        pinned: Boolean = false
    ) = VaultItemWithLinks(
        VaultItemEntity(
            id = id, title = title, summary = summary, tagsCsv = tags, category = category,
            status = ItemStatus.READY, updatedAt = updatedAt, createdAt = updatedAt, isPinned = pinned
        )
    )

    private val vault = listOf(
        save("bg", "remove.bg", "Removes image backgrounds in one click.", "ai,image,design", updatedAt = 1_000),
        save("lofi", "Lofi study beats", "Calm playlist for focus.", "music,study", VaultCategories.SONG, updatedAt = 2_000),
        save("goa", "Goa trip plan", "Beaches and cafes to visit in Goa.", "travel,goa", VaultCategories.PLACE, updatedAt = 3_000),
        save("sfx", "Whoosh transition pack", "Free sound effects for video edits.", "sfx,video", VaultCategories.SFX, updatedAt = 4_000)
    )

    private fun answer(text: String, tokens: Long = 420): MockResponse {
        val candidate = JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        val usage = JSONObject().put("promptTokenCount", tokens - 60).put("candidatesTokenCount", 60).put("totalTokenCount", tokens)
        return MockResponse().setBody(
            JSONObject().put("candidates", JSONArray().put(candidate)).put("usageMetadata", usage).toString()
        )
    }

    private fun failure(code: Int, message: String) =
        MockResponse().setResponseCode(code).setBody(JSONObject().put("error", JSONObject().put("message", message)).toString())

    // --- on-phone retrieval (no tokens) ---------------------------------------------------------

    @Test
    fun rankingPutsTheBestMatchFirstAndIgnoresFillerWords() {
        val ranked = VaultRetriever.rank(vault, "which tool did I save to remove image background")
        assertEquals("bg", ranked.first().item.id)
    }

    @Test
    fun hinglishQuestionsFindTheSameSave() {
        val ranked = VaultRetriever.rank(vault, "mera goa wala plan kaunsa tha")
        assertEquals("goa", ranked.first().item.id)
    }

    @Test
    fun neverMoreThanEightSavesAreChosen() {
        val many = (1..40).map { save("s$it", "Design tool $it", "A design helper number $it", "design", updatedAt = it.toLong()) }
        val ranked = VaultRetriever.rank(many, "design tool")
        assertEquals(VaultRetriever.MAX_CONTEXT, ranked.size)
    }

    @Test
    fun unrelatedSavesAreNeverUsedAsPadding() {
        val many = (1..20).map { save("s$it", "Item $it", "Note $it", "misc", updatedAt = it.toLong()) }
        assertTrue(VaultRetriever.rank(many, "zzzz qqqq").isEmpty())
    }

    @Test
    fun plentyOfMatchesSendsTheBestFewInFull() {
        val many = (1..40).map { save("s$it", "Design tool $it", "A design helper number $it", "design", updatedAt = it.toLong()) }
        val picked = VaultRetriever.select(many, "design tool")
        assertFalse(picked.indexMode)
        assertEquals(VaultRetriever.MAX_CONTEXT, picked.items.size)
        assertEquals(40, picked.matched)
        assertEquals(40, picked.total)
    }

    @Test
    fun fewMatchesSendsAnIndexOfTheWholeVaultWithMatchesFirst() {
        val many = (1..30).map { save("s$it", "Item $it", "Note $it", "misc", updatedAt = it.toLong()) } +
            save("vn", "VN Video Editor", "Free video editor.", "video,editing,reels", updatedAt = 5)
        val picked = VaultRetriever.select(many, "editing")
        assertTrue(picked.indexMode)
        assertEquals(31, picked.items.size)
        assertEquals("vn", picked.items.first().item.id)
        assertEquals(1, picked.matched)
        assertEquals(31, picked.total)
    }

    @Test
    fun theIndexNeverListsMoreThanTheCap() {
        val many = (1..(VaultRetriever.MAX_INDEX + 50)).map { save("s$it", "Item $it", "Note $it", "misc", updatedAt = it.toLong()) }
        val picked = VaultRetriever.select(many, "zzzz")
        assertTrue(picked.indexMode)
        assertEquals(VaultRetriever.MAX_INDEX, picked.items.size)
        assertEquals(VaultRetriever.MAX_INDEX + 50, picked.total)
        // Newest first once nothing matches.
        assertEquals("s${VaultRetriever.MAX_INDEX + 50}", picked.items.first().item.id)
    }

    @Test
    fun indexLinesAreTiny() {
        val line = VaultRetriever.indexRecord(
            7, save("x", "T".repeat(200), "S".repeat(500), "a|b,c,d,e,f,g,h", VaultCategories.APP)
        )
        assertTrue(line.startsWith("7|"))
        assertFalse(line.contains('\n'))
        assertTrue("line was ${line.length} chars", line.length < 110)
        // Without tags a short piece of the summary stands in, so the line still says something.
        assertTrue(VaultRetriever.indexRecord(1, save("y", "Mystery", "Does a very useful thing")).endsWith("Does a very useful thing"))
    }

    @Test
    fun hindiQuestionFindsASaveThroughItsSearchWords() {
        val vn = save("vn", "VN Video Editor", "Free video editor.", "video,editing,reels").let {
            it.copy(item = it.item.copy(aliases = "एडिटिंग,वीडियो एडिटर,video editor"))
        }
        val others = (1..10).map { save("s$it", "Other $it", "Note $it", "misc") }
        val ranked = VaultRetriever.rank(others + vn, "एडिटिंग के लिए कौन से टूल्स अवेलेबल है")
        assertEquals("vn", ranked.firstOrNull()?.item?.id)
    }

    @Test
    fun savesStillResearchingAreSkipped() {
        val busy = VaultItemWithLinks(VaultItemEntity(id = "x", status = ItemStatus.RESEARCHING))
        assertTrue(VaultRetriever.rank(listOf(busy), "anything").isEmpty())
    }

    @Test
    fun recordsAreShortAndKeepOneLine() {
        val long = save("l", "T".repeat(200), "S".repeat(500) + "\nsecond line", "a|b,c")
        val line = VaultRetriever.record(3, long)
        assertTrue(line.startsWith("3|"))
        assertFalse(line.contains('\n'))
        assertTrue(line.length < 320)
    }

    @Test
    fun suggestionsListRecentsFirstThenTagsThenTitles() {
        val out = VaultRetriever.suggestions("go", listOf("gopro tips", "ai tools"), vault)
        assertEquals("gopro tips", out.first().text)
        assertEquals(SuggestionKind.RECENT, out.first().kind)
        assertTrue(out.any { it.kind == SuggestionKind.TAG && it.text == "goa" })
        assertTrue(out.any { it.kind == SuggestionKind.TITLE && it.text == "Goa trip plan" })
        assertTrue(VaultRetriever.suggestions("   ", emptyList(), vault).isEmpty())
    }

    // --- what is sent to Gemini ---------------------------------------------------------------

    @Test
    fun askSendsOnlyAFewSavesWithNoWebSearchAndAShortReplyCap() = runBlocking {
        server.enqueue(answer("""{"answer":"Use remove.bg.","items":[1]}"""))
        val many = (1..40).map { save("s$it", "Design tool $it", "A design helper number $it", "design", updatedAt = it.toLong()) }

        val result = engine.ask("which design tool did I save", many)

        assertTrue(result.isSuccess)
        val sent = server.takeRequest()
        assertEquals("test-key", sent.getHeader("x-goog-api-key"))
        val body = JSONObject(sent.body.readUtf8())
        assertFalse(body.toString().contains("google_search"))
        val prompt = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        val numbered = prompt.lines().count { it.matches(Regex("""^\d+\|.*""")) }
        assertTrue("sent $numbered saves", numbered in 1..VaultRetriever.MAX_CONTEXT)
        val generation = body.getJSONObject("generationConfig")
        assertTrue(generation.getInt("maxOutputTokens") <= 700)
        assertEquals("minimal", generation.getJSONObject("thinkingConfig").getString("thinkingLevel"))
    }

    @Test
    fun answerIsReadAndPickedNumbersBecomeSaveIds() = runBlocking {
        server.enqueue(answer("""{"answer":"You saved remove.bg for this.","items":[1, 1, 99]}""", tokens = 500))

        val result = engine.ask("remove background from a photo", vault)

        val a = result.getOrThrow()
        assertEquals("You saved remove.bg for this.", a.answer)
        assertEquals(listOf("bg"), a.itemIds)
        assertEquals(500L, a.tokens)
        assertFalse(a.fromCache)
    }

    @Test
    fun repeatingAQuestionIsAnsweredFromMemoryWithoutAnotherRequest() = runBlocking {
        server.enqueue(answer("""{"answer":"Goa trip plan.","items":[1]}"""))

        engine.ask("Goa plan kya tha", vault).getOrThrow()
        val again = engine.ask("  goa   PLAN kya tha ", vault).getOrThrow()

        assertTrue(again.fromCache)
        assertEquals(0L, again.tokens)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun anewSaveInvalidatesTheRememberedAnswer() = runBlocking {
        server.enqueue(answer("""{"answer":"first","items":[1]}"""))
        server.enqueue(answer("""{"answer":"second","items":[1]}"""))

        engine.ask("goa plan", vault).getOrThrow()
        val fresh = engine.ask("goa plan", vault + save("new", "Goa hotels", "Stay near Baga", "goa", updatedAt = 9_000)).getOrThrow()

        assertEquals("second", fresh.answer)
        assertEquals(2, server.requestCount)
    }

    // --- when nothing may be sent ---------------------------------------------------------------

    @Test
    fun dailyCapStopsBeforeAnyRequest() = runBlocking {
        settings = settings.copy(aiAskLimit = 2)
        asks = 2

        val error = engine.ask("goa plan", vault).exceptionOrNull() as AiSearchException

        assertEquals(AiSearchException.Kind.DAILY_CAP, error.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingKeyShortQuestionAndEmptyVaultNeverCallGemini() = runBlocking {
        settings = settings.copy(geminiApiKey = "")
        assertEquals(AiSearchException.Kind.NO_KEY, (engine.ask("goa plan", vault).exceptionOrNull() as AiSearchException).kind)

        settings = settings.copy(geminiApiKey = "k")
        assertEquals(AiSearchException.Kind.TOO_SHORT, (engine.ask("a", vault).exceptionOrNull() as AiSearchException).kind)
        assertEquals(AiSearchException.Kind.NO_SAVES, (engine.ask("goa plan", emptyList()).exceptionOrNull() as AiSearchException).kind)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun aRefusedRequestIsNotRetriedAndNotCounted() = runBlocking {
        server.enqueue(failure(429, "Quota exceeded"))

        val result = engine.ask("goa plan", vault)

        assertTrue(result.isFailure)
        assertEquals(1, server.requestCount)
        assertEquals(0, asks)
    }

    @Test
    fun ifTheModelRefusesTheThinkingSettingItIsRetriedOnceWithoutItAndRemembered() = runBlocking {
        server.enqueue(failure(400, "Unknown name thinkingLevel"))
        server.enqueue(answer("""{"answer":"ok","items":[]}"""))
        server.enqueue(answer("""{"answer":"ok again","items":[]}"""))

        engine.ask("goa plan", vault).getOrThrow()
        val first = JSONObject(server.takeRequest().body.readUtf8())
        val second = JSONObject(server.takeRequest().body.readUtf8())
        assertNotNull(first.getJSONObject("generationConfig").optJSONObject("thinkingConfig"))
        assertNull(second.getJSONObject("generationConfig").optJSONObject("thinkingConfig"))

        // The next question skips the thinking setting from the start, so no request is wasted.
        engine.ask("music for study", vault).getOrThrow()
        val third = JSONObject(server.takeRequest().body.readUtf8())
        assertNull(third.getJSONObject("generationConfig").optJSONObject("thinkingConfig"))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun plainTextRepliesAreStillShown() = runBlocking {
        server.enqueue(answer("You saved remove.bg for this."))

        val a = engine.ask("remove background", vault).getOrThrow()

        assertEquals("You saved remove.bg for this.", a.answer)
        assertTrue(a.itemIds.isEmpty())
    }

    @Test
    fun aNothingFoundAnswerIsNotRememberedSoAskingAgainReallyAsksAgain() = runBlocking {
        server.enqueue(answer("""{"answer":"Not among the saves I was shown.","items":[]}"""))
        server.enqueue(answer("""{"answer":"You saved the Goa plan.","items":[1]}"""))

        val first = engine.ask("goa plan", vault).getOrThrow()
        val second = engine.ask("goa plan", vault).getOrThrow()

        assertTrue(first.itemIds.isEmpty())
        assertFalse(second.fromCache)
        assertEquals(listOf("goa"), second.itemIds)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun askAgainSkipsTheRememberedAnswerButIsCounted() = runBlocking {
        server.enqueue(answer("""{"answer":"Goa plan.","items":[1]}"""))
        server.enqueue(answer("""{"answer":"Goa plan, fresh.","items":[1]}"""))

        engine.ask("goa plan", vault).getOrThrow()
        val fresh = engine.ask("goa plan", vault, fresh = true).getOrThrow()

        assertFalse(fresh.fromCache)
        assertEquals("Goa plan, fresh.", fresh.answer)
        assertEquals(2, server.requestCount)
        assertEquals(2, asks)
    }

    @Test
    fun askAgainStillStopsAtTheDailyCap() = runBlocking {
        server.enqueue(answer("""{"answer":"Goa plan.","items":[1]}"""))
        engine.ask("goa plan", vault).getOrThrow()
        settings = settings.copy(aiAskLimit = 1)

        val error = engine.ask("goa plan", vault, fresh = true).exceptionOrNull() as AiSearchException

        assertEquals(AiSearchException.Kind.DAILY_CAP, error.kind)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun indexModeSendsEveryTitleInOneRequestAndSaysSo() = runBlocking {
        // Only one save matches, so the whole vault goes along as a short index.
        server.enqueue(answer("""{"answer":"Whoosh transition pack.","items":[1]}""", tokens = 300))

        val a = engine.ask("एडिटिंग के लिए sfx", vault).getOrThrow()

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val prompt = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        val system = body.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(prompt.startsWith("Index of 4 saves"))
        listOf("remove.bg", "Lofi study beats", "Goa trip plan", "Whoosh transition pack").forEach { assertTrue(it, prompt.contains(it)) }
        assertTrue(system.contains("COMPLETE index"))
        assertTrue(a.indexMode)
        assertEquals(4, a.considered)
        assertEquals(4, a.total)
        assertEquals(listOf("sfx"), a.itemIds)
        assertFalse(body.toString().contains("google_search"))
    }

    @Test
    fun theClosestFewPromptAdmitsItDoesNotSeeEverything() = runBlocking {
        server.enqueue(answer("""{"answer":"ok","items":[]}"""))
        val many = (1..40).map { save("s$it", "Design tool $it", "A design helper number $it", "design", updatedAt = it.toLong()) }

        val a = engine.ask("design tool", many).getOrThrow()

        val body = JSONObject(server.takeRequest().body.readUtf8())
        val prompt = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        val system = body.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(prompt.startsWith("The 8 closest of 40 saves"))
        assertTrue(system.contains("Never say the person has no such save"))
        assertFalse(a.indexMode)
        assertEquals(8, a.considered)
        assertEquals(40, a.total)
    }

    @Test
    fun theSameQuestionInADifferentModeOrVaultIsNotServedFromMemory() = runBlocking {
        server.enqueue(answer("""{"answer":"one","items":[1]}"""))
        server.enqueue(answer("""{"answer":"two","items":[1]}"""))

        engine.ask("goa plan", vault).getOrThrow()
        // The same words, but the aliases of a save changed what Gemini would be shown.
        val withWords = vault.map { w ->
            if (w.item.id == "goa") w.copy(item = w.item.copy(aliases = "गोवा,beach")) else w
        }
        val second = engine.ask("goa plan", withWords).getOrThrow()

        assertFalse(second.fromCache)
        assertEquals(2, server.requestCount)
    }
}
