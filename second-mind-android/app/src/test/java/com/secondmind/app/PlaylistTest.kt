package com.secondmind.app

import com.secondmind.app.data.media.PlaylistErrors
import com.secondmind.app.data.media.PlaylistJobState
import com.secondmind.app.data.media.PlaylistJobs
import com.secondmind.app.data.media.PlaylistJson
import com.secondmind.app.data.media.PlaylistLinks
import com.secondmind.app.data.media.PlaylistPhase
import com.secondmind.app.data.media.PlaylistText
import com.secondmind.app.data.media.SongFormat
import com.secondmind.app.data.media.SongNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTest {
    private val listId = "PLabcdefghijklmnopqrstuvwxyz012345"

    @Test
    fun playlist_id_is_found_in_the_usual_links() {
        assertEquals(listId, PlaylistLinks.listId("https://www.youtube.com/playlist?list=$listId").getOrThrow())
        assertEquals(listId, PlaylistLinks.listId("https://youtu.be/dQw4w9WgXcQ?list=$listId&si=xyz").getOrThrow())
        assertEquals(listId, PlaylistLinks.listId("  https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=$listId ").getOrThrow())
    }

    @Test
    fun links_that_are_not_playlists_are_refused_in_plain_words() {
        assertTrue(PlaylistLinks.listId("https://example.com/playlist?list=$listId").isFailure)
        val noList = PlaylistLinks.listId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(noList.isFailure)
        assertTrue(noList.exceptionOrNull()?.message.orEmpty().contains("no playlist"))
        assertTrue(PlaylistLinks.listId("").isFailure)
    }

    @Test
    fun endless_mixes_are_refused_but_youtube_music_playlists_are_not() {
        val mix = PlaylistLinks.listId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ")
        assertTrue(mix.isFailure)
        assertTrue(mix.exceptionOrNull()?.message.orEmpty().contains("Mix"))
        assertTrue(PlaylistLinks.listId("https://music.youtube.com/playlist?list=RDCLAK5uy_abcdefghij").isSuccess)
    }

    @Test
    fun addresses_are_built_from_ids() {
        assertEquals("https://www.youtube.com/playlist?list=$listId", PlaylistLinks.address(listId))
        assertEquals("https://www.youtube.com/watch?v=abc123", PlaylistLinks.songAddress("abc123"))
    }

    @Test
    fun yt_dlp_playlist_json_becomes_a_song_list() {
        val raw = """
            [info] something printed first
            {"id":"$listId","title":"Road trip 2026","entries":[
              {"id":"aaaaaaaaaaa","title":"First song"},
              {"id":"bbbbbbbbbbb","title":"[Private video]"},
              {"id":"ccccccccccc","title":"Third song","availability":null},
              {"id":"aaaaaaaaaaa","title":"First song again"},
              {"id":"ddddddddddd","title":"Members only","availability":"subscriber_only"},
              null,
              {"id":"eeeeeeeeeee","title":""}
            ]}
        """.trimIndent()
        val info = PlaylistJson.parse(raw, listId).getOrThrow()
        assertEquals("Road trip 2026", info.title)
        assertEquals(listOf("aaaaaaaaaaa", "ccccccccccc", "eeeeeeeeeee"), info.songs.map { it.id })
        assertEquals("First song", info.songs[0].title)
        assertEquals("Song 3", info.songs[2].title)
        assertEquals(4, info.skipped)
        assertEquals(listId, info.id)
    }

    @Test
    fun unreadable_or_empty_playlists_are_failures() {
        assertTrue(PlaylistJson.parse("", listId).isFailure)
        assertTrue(PlaylistJson.parse("{not json", listId).isFailure)
        assertTrue(PlaylistJson.parse("""{"title":"x"}""", listId).isFailure)
        val empty = PlaylistJson.parse("""{"title":"x","entries":[{"id":"a","title":"[Deleted video]"}]}""", listId)
        assertTrue(empty.isFailure)
        assertTrue(empty.exceptionOrNull()?.message.orEmpty().contains("No songs"))
    }

    @Test
    fun file_names_are_made_safe() {
        assertEquals("AC DC Back In Black", SongNames.safe("AC/DC: Back In Black"))
        assertEquals("What", SongNames.safe("  What?*\"<>|  "))
        assertEquals("Song", SongNames.safe("///"))
        assertEquals("Hello", SongNames.safe("...Hello..."))
        assertEquals("a b", SongNames.safe("a\n\tb"))
        assertEquals(90, SongNames.safe("x".repeat(300)).length)
        assertEquals("Hindi गाना", SongNames.safe("Hindi गाना"))
    }

    @Test
    fun formats_know_their_extension() {
        assertTrue(SongFormat.MP3_192.isMp3)
        assertTrue(SongFormat.MP3_128.isMp3)
        assertFalse(SongFormat.M4A.isMp3)
        assertEquals("mp3", SongFormat.MP3_128.extension)
        assertEquals(128, SongFormat.MP3_128.kbps)
        assertEquals("m4a", SongFormat.M4A.extension)
    }

    @Test
    fun errors_are_explained_plainly() {
        assertEquals("This song is private.", PlaylistErrors.explain("ERROR: [youtube] abc: Private video. Sign in"))
        assertTrue(PlaylistErrors.explain("Sign in to confirm you're not a bot").contains("robot"))
        assertTrue(PlaylistErrors.explain("HTTP Error 429: Too Many Requests").contains("slowing you down"))
        assertTrue(PlaylistErrors.explain("Video unavailable").contains("removed"))
        assertEquals("YouTube would not give this song.", PlaylistErrors.explain(""))
        assertTrue(PlaylistErrors.explain("something odd happened").startsWith("Could not get it: something odd"))
    }

    @Test
    fun progress_is_counted_over_the_whole_playlist() {
        val state = PlaylistJobState(phase = PlaylistPhase.RUNNING, total = 4, position = 3, percent = 50)
        assertEquals(0.625f, state.overall, 0.0001f)
        assertTrue(state.active)
        assertEquals(1f, state.copy(phase = PlaylistPhase.DONE).overall, 0f)
        assertEquals(0f, PlaylistJobState(phase = PlaylistPhase.LOADING).overall, 0f)
        assertEquals(
            "5 saved · 2 already there · 1 failed",
            PlaylistText.summary(PlaylistJobState(saved = 5, already = 2, failed = 1))
        )
        assertEquals("3 saved", PlaylistText.summary(PlaylistJobState(saved = 3)))
    }

    @Test
    fun a_read_playlist_is_kept_only_for_the_next_start() {
        val jobs = PlaylistJobs()
        val info = PlaylistJson.parse("""{"title":"x","entries":[{"id":"aaaaaaaaaaa","title":"t"}]}""", listId).getOrThrow()
        jobs.keepPreview(info)
        assertNull(jobs.takePreview("someOtherListId"))
        // Taking it once empties it, even when the id did not match.
        assertNull(jobs.takePreview(listId))
        jobs.keepPreview(info)
        assertEquals(info, jobs.takePreview(listId))
        assertNull(jobs.takePreview(listId))
        jobs.update { it.copy(saved = 2) }
        assertEquals(2, jobs.state.value.saved)
    }
}
