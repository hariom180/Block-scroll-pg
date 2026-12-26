package com.secondmind.app

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultDao
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.search.SearchImprover
import kotlinx.coroutines.runBlocking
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
import java.lang.reflect.Proxy

/** "Improve search": older saves get search words, a few per request, and only when asked. */
class SearchImproverTest {
    private val server = MockWebServer()
    private val written = LinkedHashMap<String, String>()
    private var settings = UserSettings(geminiApiKey = "k")
    private lateinit var improver: SearchImprover

    @Before
    fun start() {
        server.start()
        val dao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(VaultDao::class.java)) { _, method, args ->
            if (method.name == "setAliases") written[args!![0] as String] = args[1] as String
            Unit
        } as VaultDao
        val client = GeminiResearchClient(server.url("/v1beta").toString(), {})
        improver = SearchImprover(client, dao, settings = { settings })
    }

    @After
    fun stop() = server.shutdown()

    private fun save(id: String, aliases: String = "", status: String = ItemStatus.READY, summary: String = "Does a thing") =
        VaultItemWithLinks(
            VaultItemEntity(id = id, title = "Save $id", summary = summary, tagsCsv = "misc", aliases = aliases, status = status)
        )

    private fun reply(text: String): MockResponse {
        val candidate = JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        return MockResponse().setBody(JSONObject().put("candidates", JSONArray().put(candidate)).toString())
    }

    @Test
    fun onlyReadySavesWithoutSearchWordsAreListed() {
        val items = listOf(
            save("a"), save("b", aliases = "x"), save("c", status = ItemStatus.FAILED),
            save("d", status = ItemStatus.RESEARCHING),
            VaultItemWithLinks(VaultItemEntity(id = "e", status = ItemStatus.READY)) // nothing to base words on
        )
        assertEquals(listOf("a"), improver.pending(items).map { it.item.id })
    }

    @Test
    fun fifteenSavesGoInEachRequest() {
        assertEquals(0, improver.requestsNeeded(0))
        assertEquals(1, improver.requestsNeeded(15))
        assertEquals(2, improver.requestsNeeded(16))
        assertEquals(5, improver.requestsNeeded(62))
    }

    @Test
    fun searchWordsAreSavedForEachSaveAndProgressIsReported() = runBlocking {
        server.enqueue(reply("""{"items":[{"n":1,"aliases":["एडिटिंग","video editor"]},{"n":2,"aliases":["गोवा"]}]}"""))
        val progress = mutableListOf<Pair<Int, Int>>()

        val outcome = improver.run(listOf(save("a"), save("b")) ) { done, total -> progress.add(done to total) }

        assertEquals(2, outcome.updated)
        assertEquals("एडिटिंग,video editor", written["a"])
        assertEquals("गोवा", written["b"])
        assertEquals(listOf(0 to 2, 2 to 2), progress)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aBigVaultIsSplitIntoBatchesOfFifteen() = runBlocking {
        val items = (1..32).map { save("s$it") }
        repeat(3) { server.enqueue(reply("""{"items":[]}""")) }

        val outcome = improver.run(items) { _, _ -> }

        assertEquals(3, server.requestCount)
        assertEquals(0, outcome.updated)
        assertTrue(outcome.message.contains("32") || outcome.message.contains("retry"))
    }

    @Test
    fun theRequestSendsNoWebSearchAndNothingWhenThereIsNoKey() = runBlocking {
        server.enqueue(reply("""{"items":[{"n":1,"aliases":["tool"]}]}"""))
        improver.run(listOf(save("a"))) { _, _ -> }
        val body = server.takeRequest().body.readUtf8()
        assertFalse(body.contains("google_search"))
        assertTrue(body.contains("1|Save a|"))

        settings = settings.copy(geminiApiKey = "")
        val none = improver.run(listOf(save("z"))) { _, _ -> }
        assertEquals(0, none.updated)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aRefusedRequestStopsTheRunButKeepsWhatWasDone() = runBlocking {
        val items = (1..20).map { save("s$it") }
        server.enqueue(reply("""{"items":[{"n":1,"aliases":["ek"]}]}"""))
        server.enqueue(MockResponse().setResponseCode(429).setBody(JSONObject().put("error", JSONObject().put("message", "Quota")).toString()))

        val outcome = improver.run(items) { _, _ -> }

        assertEquals(1, outcome.updated)
        assertEquals("ek", written["s1"])
        assertTrue(outcome.message.startsWith("Stopped"))
    }

    @Test
    fun nothingToDoSaysSoWithoutCallingGemini() = runBlocking {
        val outcome = improver.run(listOf(save("a", aliases = "x"))) { _, _ -> }
        assertEquals(0, outcome.updated)
        assertEquals(0, server.requestCount)
    }
}
