package com.secondmind.app

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultDao
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.AskFormat
import com.secondmind.app.data.remote.BackupAiClient
import com.secondmind.app.data.remote.GeminiModels
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.search.AiSearchEngine
import com.secondmind.app.data.search.AiSearchException
import com.secondmind.app.data.search.SearchImprover
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/** Gemini first, the backup AI when Gemini cannot answer, and never a second request when one already worked. */
class BackupFallbackTest {
    private val gemini = MockWebServer()
    private val cloudflare = MockWebServer()
    private val written = LinkedHashMap<String, String>()
    private var asks = 0
    private var settings = UserSettings(
        geminiApiKey = "g-key", aiAskLimit = 20,
        backupAccountId = "abc123def456abc123def456abc123de", backupApiToken = "cf-token"
    )
    private lateinit var engine: AiSearchEngine
    private lateinit var improver: SearchImprover

    @Before
    fun start() {
        gemini.start()
        cloudflare.start()
        val client = GeminiResearchClient(gemini.url("/v1beta").toString(), {}, onUsage = { if (it.isAsk && it.code == 200) asks++ })
        val backup = BackupAiClient(
            settings = { settings },
            baseUrl = "http://${cloudflare.hostName}:${cloudflare.port}/accounts/{account}/ai/v1"
        )
        engine = AiSearchEngine(client, settings = { settings }, asksToday = { asks }, backup = backup)
        val dao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(VaultDao::class.java)) { _, method, args ->
            if (method.name == "setAliases") written[args!![0] as String] = args[1] as String
            Unit
        } as VaultDao
        improver = SearchImprover(client, dao, settings = { settings }, backup = backup)
    }

    @After
    fun stop() {
        gemini.shutdown()
        cloudflare.shutdown()
    }

    private fun save(id: String, title: String, summary: String = "", tags: String = "") = VaultItemWithLinks(
        VaultItemEntity(
            id = id, title = title, summary = summary, tagsCsv = tags, category = VaultCategories.TOOL,
            status = ItemStatus.READY, updatedAt = 1_000L, createdAt = 1_000L
        )
    )

    private val vault = listOf(
        save("bg", "remove.bg", "Removes image backgrounds in one click.", "ai,image,design"),
        save("goa", "Goa trip plan", "Beaches and cafes to visit in Goa.", "travel,goa")
    )

    private fun geminiAnswer(text: String): MockResponse {
        val candidate = JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        return MockResponse().setBody(JSONObject().put("candidates", JSONArray().put(candidate)).toString())
    }

    private fun geminiFailure(code: Int) =
        MockResponse().setResponseCode(code).setBody(JSONObject().put("error", JSONObject().put("message", "Quota exceeded")).toString())

    private fun cloudflareAnswer(text: String): MockResponse {
        val message = JSONObject().put("role", "assistant").put("content", text)
        val body = JSONObject()
            .put("choices", JSONArray().put(JSONObject().put("message", message)))
            .put("usage", JSONObject().put("total_tokens", 250))
        return MockResponse().setBody(body.toString())
    }

    // --- AI questions -------------------------------------------------------------------------

    @Test
    fun geminiAnswersFirstAndTheBackupIsNotTouched() = runBlocking {
        gemini.enqueue(geminiAnswer("""{"answer":"Use remove.bg.","items":[1]}"""))

        val a = engine.ask("remove image background", vault).getOrThrow()

        assertEquals("Gemini", a.provider)
        assertEquals(0, cloudflare.requestCount)
    }

    @Test
    fun whenGeminiIsRefusedTheBackupAnswersInstead() = runBlocking {
        gemini.enqueue(geminiFailure(429))
        cloudflare.enqueue(cloudflareAnswer("""{"answer":"It was remove.bg.","items":[1]}"""))

        val a = engine.ask("remove image background", vault).getOrThrow()

        assertEquals("Backup AI", a.provider)
        assertEquals("It was remove.bg.", a.answer)
        assertEquals(listOf("bg"), a.itemIds)
        assertEquals(250L, a.tokens)
        assertEquals(1, gemini.requestCount)
        assertEquals(1, cloudflare.requestCount)
        assertEquals(0, asks) // a backup answer never uses one of today's Gemini questions
    }

    @Test
    fun askingTheBackupFirstKeepsGeminiForOtherWork() = runBlocking {
        settings = settings.copy(backupFirst = true)
        cloudflare.enqueue(cloudflareAnswer("""{"answer":"Goa trip plan.","items":[1]}"""))

        val a = engine.ask("goa plan", vault).getOrThrow()

        assertEquals("Backup AI", a.provider)
        assertEquals(0, gemini.requestCount)
    }

    @Test
    fun backupFirstStillFallsBackToGeminiWhenTheBackupFails() = runBlocking {
        settings = settings.copy(backupFirst = true)
        cloudflare.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        gemini.enqueue(geminiAnswer("""{"answer":"Goa trip plan.","items":[1]}"""))

        val a = engine.ask("goa plan", vault).getOrThrow()

        assertEquals("Gemini", a.provider)
        assertEquals(1, cloudflare.requestCount)
    }

    @Test
    fun withoutAGeminiKeyTheBackupAloneIsEnough() = runBlocking {
        settings = settings.copy(geminiApiKey = "")
        cloudflare.enqueue(cloudflareAnswer("""{"answer":"Goa trip plan.","items":[1]}"""))

        val a = engine.ask("goa plan", vault).getOrThrow()

        assertEquals("Backup AI", a.provider)
        assertEquals(0, gemini.requestCount)
    }

    @Test
    fun whenTodaysGeminiQuestionsAreUsedTheBackupTakesOver() = runBlocking {
        settings = settings.copy(aiAskLimit = 2)
        asks = 2
        cloudflare.enqueue(cloudflareAnswer("""{"answer":"Goa trip plan.","items":[1]}"""))

        val a = engine.ask("goa plan", vault).getOrThrow()

        assertEquals("Backup AI", a.provider)
        assertEquals(0, gemini.requestCount)
    }

    @Test
    fun noKeyAtAllStillSaysSo() = runBlocking {
        settings = settings.copy(geminiApiKey = "", backupApiToken = "")

        val error = engine.ask("goa plan", vault).exceptionOrNull() as AiSearchException

        assertEquals(AiSearchException.Kind.NO_KEY, error.kind)
        assertEquals(0, gemini.requestCount + cloudflare.requestCount)
    }

    @Test
    fun whenBothFailTheFirstReasonIsShown() = runBlocking {
        gemini.enqueue(geminiFailure(429))
        cloudflare.enqueue(MockResponse().setResponseCode(500).setBody("{}"))

        val error = engine.ask("goa plan", vault).exceptionOrNull()

        assertNotNull(error)
        assertTrue(error!!.message!!.isNotBlank())
        assertEquals(1, gemini.requestCount)
        assertEquals(1, cloudflare.requestCount)
    }

    // --- Improve search -----------------------------------------------------------------------

    private fun old(id: String) = save(id, "Save $id", "Does a thing", "misc")

    @Test
    fun searchWordsComeFromTheBackupWhenGeminiRefuses() = runBlocking {
        gemini.enqueue(geminiFailure(429))
        cloudflare.enqueue(cloudflareAnswer("""{"items":[{"n":1,"aliases":["एडिटिंग","video editor"]}]}"""))

        val outcome = improver.run(listOf(old("a"))) { _, _ -> }

        assertEquals(1, outcome.updated)
        assertEquals("एडिटिंग,video editor", written["a"])
    }

    @Test
    fun searchWordsWorkWithOnlyTheBackupSet() = runBlocking {
        settings = settings.copy(geminiApiKey = "")
        cloudflare.enqueue(cloudflareAnswer("""{"items":[{"n":1,"aliases":["tool"]}]}"""))

        val outcome = improver.run(listOf(old("a"))) { _, _ -> }

        assertEquals(1, outcome.updated)
        assertEquals(0, gemini.requestCount)
    }

    @Test
    fun withNeitherSetNothingRuns() = runBlocking {
        settings = settings.copy(geminiApiKey = "", backupAccountId = "")

        val outcome = improver.run(listOf(old("a"))) { _, _ -> }

        assertEquals(0, outcome.updated)
        assertTrue(outcome.message.contains("Gemini key"))
        assertEquals(0, gemini.requestCount + cloudflare.requestCount)
    }

    // --- model names and reply reading --------------------------------------------------------

    @Test
    fun aHandTypedModelNameMustLookLikeOne() {
        assertTrue(GeminiModels.isValidName("gemini-helium"))
        assertTrue(GeminiModels.isValidName(" gemini-3.8-flash "))
        assertFalse(GeminiModels.isValidName(""))
        assertFalse(GeminiModels.isValidName("a"))
        assertFalse(GeminiModels.isValidName("Gemini Helium"))
        assertFalse(GeminiModels.isValidName("../v1/secret"))
        assertFalse(GeminiModels.isValidName("models/x?key=1"))
        assertTrue(GeminiModels.supported.contains(GeminiModels.NEWEST))
    }

    @Test
    fun askRepliesAreReadFromFencedAndPlainText() {
        val fenced = AskFormat.parseAsk("```json\n{\"answer\":\"Yes.\",\"items\":[2,2,0,5]}\n```", 10)
        assertEquals("Yes.", fenced.answer)
        assertEquals(listOf(2, 5), fenced.picked)

        val plain = AskFormat.parseAsk("I could not tell.", 7)
        assertEquals("I could not tell.", plain.answer)
        assertTrue(plain.picked.isEmpty())
        assertEquals(7L, plain.tokens)
    }
}
