package com.secondmind.app

import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.media.AudioClip
import com.secondmind.app.data.media.AudioFetchErrors
import com.secondmind.app.data.media.AudioStage
import com.secondmind.app.data.media.ReelProgressText
import com.secondmind.app.data.media.ReelSites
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
import java.io.File

/** Which links are listened to, how errors read, and how the sound reaches Gemini (and what happens if Gemini refuses it). */
class ReelAudioTest {
    private val server = MockWebServer()
    private lateinit var client: GeminiResearchClient
    private val sound = File.createTempFile("snag-test", ".aac").apply {
        writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10))
        deleteOnExit()
    }

    @Before
    fun start() {
        server.start()
        client = GeminiResearchClient(server.url("/v1beta").toString(), {}, searchBlocked = { true }, youtubeMetaUrl = "")
    }

    @After
    fun stop() = server.shutdown()

    private val reel = VaultItemEntity(
        id = "1", sourcePlatform = "INSTAGRAM", sourceUrl = "https://www.instagram.com/reel/Cabc123/"
    )

    private val card = """{"title":"VN Video Editor","summary":"Free video editor.","category":"Android App",
        "primary_url":"https://play.google.com/store/search?q=VN","is_primary_verified":false,"tags":["video"],
        "resolved_links":[{"label":"VN Video Editor","url":"https://play.google.com/store/search?q=VN","is_verified":false}]}"""

    private fun reply(text: String): MockResponse {
        val candidate = JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
        return MockResponse().setBody(JSONObject().put("candidates", JSONArray().put(candidate)).toString())
    }

    private fun refused(code: Int, message: String) =
        MockResponse().setResponseCode(code).setBody(JSONObject().put("error", JSONObject().put("message", message)).toString())

    // --- which links -------------------------------------------------------------------------

    @Test
    fun reelsAndShortVideosAreListenedToButYouTubeIsNot() {
        assertTrue(ReelSites.wantsAudio("INSTAGRAM", "https://www.instagram.com/reel/abc/"))
        assertTrue(ReelSites.wantsAudio("WEB", "https://www.facebook.com/reel/123"))
        assertTrue(ReelSites.wantsAudio("WEB", "https://fb.watch/abc/"))
        assertTrue(ReelSites.wantsAudio("WEB", "https://x.com/someone/status/1"))
        assertTrue(ReelSites.wantsAudio("WEB", "https://mobile.twitter.com/someone/status/1"))

        assertFalse(ReelSites.wantsAudio("WEB", "https://vm.tiktok.com/ZMabc/")) // banned in India, never listened to
        assertFalse(ReelSites.wantsAudio("YOUTUBE", "https://youtu.be/abc"))
        assertFalse(ReelSites.wantsAudio("WEB", "https://www.remove.bg/"))
        assertFalse(ReelSites.wantsAudio("WEB", "https://notinstagram.com/reel/abc"))
        assertFalse(ReelSites.wantsAudio("TEXT", ""))
        assertFalse(ReelSites.wantsAudio("WEB", "instagram.com/reel/abc"))
    }

    // --- plain-language errors ---------------------------------------------------------------

    @Test
    fun technicalErrorsBecomeOnePlainSentence() {
        assertTrue(AudioFetchErrors.explain("ERROR: [Instagram] abc: Instagram sent an empty media response. Check if this post is accessible in your browser without being logged-in").contains("login"))
        assertTrue(AudioFetchErrors.explain("ERROR: This video is private").contains("private"))
        assertTrue(AudioFetchErrors.explain("ERROR: Unsupported URL: https://x.com/a").contains("no video"))
        assertTrue(AudioFetchErrors.explain("<urlopen error timed out>").contains("internet"))
        assertEquals("Could not get the sound of this video.", AudioFetchErrors.explain(null))
        assertTrue(AudioFetchErrors.explain("something odd\nsecond line").endsWith("something odd"))
    }

    // --- progress notification text ----------------------------------------------------------

    @Test
    fun theProgressNotificationSaysWhatIsHappening() {
        assertEquals("Getting ready…", ReelProgressText.of(AudioStage.STARTING, 0))
        assertEquals("Getting the sound… 42%", ReelProgressText.of(AudioStage.DOWNLOADING, 42))
        assertEquals("Getting the sound… 100%", ReelProgressText.of(AudioStage.DOWNLOADING, 180))
        assertEquals("Getting the sound… 0%", ReelProgressText.of(AudioStage.DOWNLOADING, -5))
        assertEquals("Making the sound file…", ReelProgressText.of(AudioStage.CONVERTING, 100))
        assertEquals("Gemini is listening…", ReelProgressText.of(AudioStage.LISTENING, 0))
        assertTrue(ReelProgressText.isMeasurable(AudioStage.DOWNLOADING))
        assertFalse(ReelProgressText.isMeasurable(AudioStage.CONVERTING))
    }

    // --- the clip ----------------------------------------------------------------------------

    @Test
    fun theClipKnowsItsTypeAndEncodesItsBytes() {
        val clip = AudioClip(sound, AudioClip.mimeFor("AAC"))
        assertEquals("audio/aac", clip.mimeType)
        assertEquals("AQIDBAUGBwgJCg==", clip.base64())
        assertEquals(10L, clip.sizeBytes)
        assertEquals("audio/mp3", AudioClip.mimeFor("mp3"))
        assertEquals("audio/m4a", AudioClip.mimeFor("m4a"))
        assertEquals("video/mp4", AudioClip.mimeFor("MP4"))
        assertEquals("audio/aac", AudioClip.mimeFor("weird"))
    }

    @Test
    fun deletingTheClipRemovesTheFile() {
        val temp = File.createTempFile("snag-clip", ".aac").apply { writeBytes(byteArrayOf(1)) }
        AudioClip(temp, "audio/aac").delete()
        assertFalse(temp.exists())
    }

    // --- Gemini ------------------------------------------------------------------------------

    @Test
    fun theSoundIsSentAsAudioWithAPromptThatSaysSo() {
        server.enqueue(reply(card))

        val result = client.enrichItem(reel, "k", "gemini-3.5-flash-lite", AudioClip(sound, "audio/aac"))

        assertEquals("VN Video Editor", result.title)
        val body = JSONObject(server.takeRequest().body.readUtf8())
        val parts = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val inline = (0 until parts.length()).map { parts.getJSONObject(it) }.first { it.has("inline_data") }.getJSONObject("inline_data")
        assertEquals("audio/aac", inline.getString("mime_type"))
        assertEquals("AQIDBAUGBwgJCg==", inline.getString("data"))
        val text = (0 until parts.length()).map { parts.getJSONObject(it) }.first { it.has("text") }.getString("text")
        assertTrue(text.contains("sound of the video is attached"))
    }

    @Test
    fun noSoundMeansNoAudioPartAndNoMentionOfIt() {
        server.enqueue(reply(card))

        client.enrichItem(reel, "k", "gemini-3.5-flash-lite")

        val raw = server.takeRequest().body.readUtf8()
        assertFalse(raw.contains("inline_data"))
        assertFalse(raw.contains("sound of the video"))
    }

    @Test
    fun ifGeminiRefusesTheSoundTheSameResearchRunsWithoutIt() {
        server.enqueue(refused(400, "Unsupported audio format"))
        server.enqueue(reply(card))

        val result = client.enrichItem(reel, "k", "gemini-3.5-flash-lite", AudioClip(sound, "audio/aac"))

        assertEquals("VN Video Editor", result.title)
        assertEquals(2, server.requestCount)
        assertTrue(server.takeRequest().body.readUtf8().contains("inline_data"))
        assertFalse(server.takeRequest().body.readUtf8().contains("inline_data"))
    }

    @Test
    fun aRealFailureIsNotHiddenByTheAudioFallback() {
        server.enqueue(refused(500, "Backend error"))

        val failed = runCatching { client.enrichItem(reel, "k", "gemini-3.5-flash-lite", AudioClip(sound, "audio/aac")) }

        assertTrue(failed.isFailure)
        assertEquals(1, server.requestCount)
    }
}
