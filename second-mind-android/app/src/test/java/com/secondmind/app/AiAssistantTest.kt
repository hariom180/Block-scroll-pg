package com.secondmind.app

import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.AskFormat
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.search.AiSearchEngine
import com.secondmind.app.data.search.LibraryCatalog
import com.secondmind.app.data.search.VaultRetriever
import com.secondmind.app.ui.components.SpeechText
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

/** AI mode as a personal assistant: a film inside a list is found, lists of a kind are counted, answers can be read aloud. */
class AiAssistantTest {
    private val server = MockWebServer()
    private lateinit var engine: AiSearchEngine

    @Before
    fun start() {
        server.start()
        val client = GeminiResearchClient(server.url("/v1beta").toString(), {}, onUsage = {})
        engine = AiSearchEngine(client, settings = { UserSettings(geminiApiKey = "test-key", aiAskLimit = 20) }, asksToday = { 0 })
    }

    @After
    fun stop() = server.shutdown()

    private fun film(name: String, id: String) = ResolvedLinkEntity(
        itemId = id, label = name, description = "Crime drama", entityType = "MOVIE",
        url = "https://www.imdb.com/title/tt${id.hashCode().toString().filter { it.isDigit() }.padStart(7, '0')}/"
    )

    private fun movieSave(index: Int) = VaultItemWithLinks(
        VaultItemEntity(
            id = "m$index", title = "Movie night pick $index", summary = "A movie to watch, number $index.",
            tagsCsv = "movie,watch", category = VaultCategories.MOVIE, status = ItemStatus.READY,
            updatedAt = 1_000L + index, createdAt = 1_000L + index
        )
    )

    /** One save that is a list: the film is only a link inside it, never in its title, tags or summary. */
    private val list = VaultItemWithLinks(
        VaultItemEntity(
            id = "best", title = "Greatest films of all time", summary = "A list worth working through.",
            tagsCsv = "list,classics", category = VaultCategories.MOVIE, status = ItemStatus.READY,
            updatedAt = 500L, createdAt = 500L
        ),
        (1..8).map { film("Classic number $it", "best").copy(id = "c$it", sortOrder = it) } +
            film("The Godfather (1972)", "best").copy(id = "g", sortOrder = 9) +
            film("Fight Club (1999)", "best").copy(id = "f", sortOrder = 10)
    )

    private val vault: List<VaultItemWithLinks> = (1..30).map { movieSave(it) } + list

    private fun reply(text: String): MockResponse {
        val candidate = JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        val usage = JSONObject().put("promptTokenCount", 300).put("candidatesTokenCount", 40).put("totalTokenCount", 340)
        return MockResponse().setBody(JSONObject().put("candidates", JSONArray().put(candidate)).put("usageMetadata", usage).toString())
    }

    @Test
    fun aFilmInsideAListBeatsThirtySavesThatOnlySayMovie() {
        val ranked = VaultRetriever.rank(vault, "the Godfather movie")
        assertEquals("best", ranked.first().item.id)
        assertEquals("best", VaultRetriever.select(vault, "the Godfather movie").items.first().item.id)
    }

    @Test
    fun theNamesInsideASaveAreShownToTheAiWithTheMatchingOnesFirst() {
        val words = VaultRetriever.tokens("the Godfather movie")
        val line = VaultRetriever.record(1, list, words)
        assertTrue(line, line.contains("|links: The Godfather (1972)"))
        assertFalse(line.contains('\n'))
        assertTrue("line was ${line.length} chars", line.length < 520)
        // Nothing inside, nothing added.
        assertFalse(VaultRetriever.record(2, movieSave(1), words).contains("links:"))
    }

    @Test
    fun theIndexOnlyNamesInsideItemsThatMatch() {
        val words = VaultRetriever.tokens("the Godfather movie")
        assertTrue(VaultRetriever.indexRecord(1, list, words).contains("|has: The Godfather (1972)"))
        assertFalse(VaultRetriever.indexRecord(1, list).contains("has:"))
        assertFalse(VaultRetriever.indexRecord(1, list, VaultRetriever.tokens("zzzz qqqq")).contains("has:"))
    }

    @Test
    fun aQuestionThatNamesAKindGetsTheLibraryList() {
        assertEquals(listOf(MediaKind.MOVIE), LibraryCatalog.kindsIn("which movies did I save"))
        assertEquals(listOf(MediaKind.MOVIE), LibraryCatalog.kindsIn("मेरी कौनसी मूवीज़ हैं"))
        assertEquals(listOf(MediaKind.SONG, MediaKind.APP).toSet(), LibraryCatalog.kindsIn("कौन से ऐप और गाने सेव हैं").toSet())
        assertTrue(LibraryCatalog.kindsIn("remove image background").isEmpty())

        val lines = LibraryCatalog.lines(listOf(list), "how many movies do I have")
        assertEquals(1, lines.size)
        assertTrue(lines[0], lines[0].startsWith("Library movies ("))
        assertTrue(lines[0].contains("Godfather"))
        assertTrue(LibraryCatalog.lines(listOf(list), "remove image background").isEmpty())
    }

    @Test
    fun theAskTextCarriesTheLibraryLines() {
        val text = AskFormat.askUserText(listOf("1|a"), "how many movies", 5, false, listOf("Library movies (1): X"))
        assertTrue(text.startsWith("The 1 closest of 5 saves"))
        assertTrue(text.contains("Library movies (1): X"))
        assertTrue(text.trimEnd().endsWith("Question: how many movies"))
        assertFalse(AskFormat.askUserText(listOf("1|a"), "q", 1, false).contains("Library"))
    }

    @Test
    fun theGodfatherQuestionSendsTheFilmNameAndTheMovieListToGemini() {
        server.enqueue(reply("""{"answer":"Yes, The Godfather is in your list Greatest films of all time.","items":[1]}"""))

        val answer = runBlocking { engine.ask("the Godfather movie", vault) }.getOrThrow()

        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("links: The Godfather (1972)"))
        assertTrue(body.contains("Library movies ("))
        assertEquals(listOf("best"), answer.itemIds)
    }

    // --- reading an answer aloud ---

    @Test
    fun speechTextDropsLinksAndMarks() {
        assertEquals("Open it at now", SpeechText.clean("**Open** it at https://example.com/a?b=1 now"))
        assertEquals("Yes. It is there", SpeechText.clean("# Yes.\n> It is   there"))
        assertEquals("", SpeechText.clean("  \n "))
    }

    @Test
    fun hindiNeedsAHindiVoice() {
        assertTrue(SpeechText.isHindi("आपके सेव्स में द गॉडफादर मूवी नहीं मिली।"))
        assertFalse(SpeechText.isHindi("The Godfather is in your list."))
        assertFalse(SpeechText.isHindi("aapke saves mein movie hai"))
        assertFalse(SpeechText.isHindi(""))
    }
}
