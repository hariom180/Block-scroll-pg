package com.secondmind.app

import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.remote.BackupAiClient
import com.secondmind.app.data.remote.BackupAiException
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

/** The backup AI (Gemma 4 on Cloudflare): what is sent, both reply shapes, and each kind of refusal. */
class BackupAiClientTest {
    private val server = MockWebServer()
    private val log = mutableListOf<AiLogEntry>()
    private val account = "abc123def456abc123def456abc123de"
    private var settings = UserSettings(backupAccountId = "abc123def456abc123def456abc123de", backupApiToken = "cf-secret")
    private lateinit var client: BackupAiClient

    @Before
    fun start() {
        server.start()
        client = BackupAiClient(
            settings = { settings },
            baseUrl = "http://${server.hostName}:${server.port}/client/v4/accounts/{account}/ai/v1",
            onLog = log::add
        )
    }

    @After
    fun stop() = server.shutdown()

    private fun chat(text: String, tokens: Int = 321, wrapped: Boolean = false): MockResponse {
        val message = JSONObject().put("role", "assistant").put("content", text)
        val body = JSONObject()
            .put("choices", JSONArray().put(JSONObject().put("message", message)))
            .put("usage", JSONObject().put("total_tokens", tokens))
        val out = if (wrapped) JSONObject().put("result", body).put("success", true) else body
        return MockResponse().setBody(out.toString())
    }

    @Test
    fun sendsTheTokenModelAndMessagesToTheAccountsAddress() {
        server.enqueue(chat("""{"answer":"Use remove.bg.","items":[1]}"""))

        val reply = client.ask(listOf("1|remove.bg|Tool|ai,image|Removes backgrounds"), "which tool removes backgrounds", total = 1, indexMode = false)

        val sent = server.takeRequest()
        assertEquals("/client/v4/accounts/$account/ai/v1/chat/completions", sent.path)
        assertEquals("Bearer cf-secret", sent.getHeader("Authorization"))
        val body = JSONObject(sent.body.readUtf8())
        assertEquals(BackupAiClient.MODEL, body.getString("model"))
        assertEquals("system", body.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertTrue(body.getJSONArray("messages").getJSONObject(1).getString("content").contains("which tool removes backgrounds"))
        assertTrue(body.getInt("max_tokens") <= 700)
        assertFalse(body.toString().contains("cf-secret"))
        assertEquals("Use remove.bg.", reply.answer)
        assertEquals(listOf(1), reply.picked)
        assertEquals(321L, reply.tokens)
    }

    @Test
    fun readsTheReplyWhetherOrNotItIsWrappedInResult() {
        server.enqueue(chat("""{"answer":"plain","items":[]}"""))
        server.enqueue(chat("""{"answer":"wrapped","items":[2]}""", wrapped = true))

        assertEquals("plain", client.ask(listOf("1|a"), "question here", 1, false).answer)
        val wrapped = client.ask(listOf("1|a", "2|b"), "question here", 2, false)
        assertEquals("wrapped", wrapped.answer)
        assertEquals(listOf(2), wrapped.picked)
    }

    @Test
    fun searchWordsAreReadFromTheReply() {
        server.enqueue(chat("""{"items":[{"n":1,"aliases":["एडिटिंग","video editor"]}]}"""))

        val words = client.suggestAliases(listOf("1|VN|Tool|video|Editor"))

        assertEquals(listOf("एडिटिंग", "video editor"), words[1])
    }

    @Test
    fun refusalsGetPlainMessagesAndTheLogHoldsNoToken() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errors":[{"message":"bad"}]}"""))
        server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"errors":[{"message":"Model is loading"}]}"""))

        val denied = runCatching { client.ask(listOf("1|a"), "question here", 1, false) }.exceptionOrNull() as BackupAiException
        val used = runCatching { client.ask(listOf("1|a"), "question here", 1, false) }.exceptionOrNull() as BackupAiException
        val broken = runCatching { client.ask(listOf("1|a"), "question here", 1, false) }.exceptionOrNull() as BackupAiException

        assertEquals(401, denied.code)
        assertTrue(denied.message!!.contains("did not accept"))
        assertEquals(429, used.code)
        assertTrue(used.message!!.contains("used up"))
        assertEquals("Model is loading", broken.message)
        assertEquals(3, log.size)
        assertTrue(log.none { it.toString().contains("cf-secret") })
    }

    @Test
    fun aMissingOrOddAccountIdOrTokenNeverReachesTheNetwork() {
        settings = settings.copy(backupAccountId = "not an id!")
        assertTrue(runCatching { client.ask(listOf("1|a"), "question here", 1, false) }.exceptionOrNull() is BackupAiException)

        settings = settings.copy(backupAccountId = account, backupApiToken = "")
        assertTrue(runCatching { client.ask(listOf("1|a"), "question here", 1, false) }.exceptionOrNull() is BackupAiException)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun configuredNeedsBothParts() {
        assertTrue(client.isConfigured())
        settings = settings.copy(backupApiToken = "")
        assertFalse(client.isConfigured())
        settings = settings.copy(backupApiToken = "t", backupAccountId = "")
        assertFalse(client.isConfigured())
    }

    @Test
    fun theKeyTestUsesTheTypedValuesAndReportsTheResult() {
        server.enqueue(chat("OK", tokens = 20))
        val ok = client.test(" $account ", " typed-token ")
        assertTrue(ok.getOrThrow().startsWith("Connected"))
        assertEquals("Bearer typed-token", server.takeRequest().getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
        assertTrue(client.test(account, "wrong").isFailure)
    }
}
