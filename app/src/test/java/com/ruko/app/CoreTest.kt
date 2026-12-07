package com.ruko.app

import com.ruko.app.core.Detection
import com.ruko.app.core.Detection.Kind
import com.ruko.app.core.Language
import com.ruko.app.core.RuleSettings
import com.ruko.app.core.Rules
import com.ruko.app.core.Strings
import com.ruko.app.core.TargetApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {

    private val day = RuleSettings()

    @Test
    fun waitGrowsAndStopsAtTwoMinutes() {
        assertEquals(listOf(15, 30, 60, 120, 120), (0..4).map { Rules.waitSeconds(it, growing = true) })
        assertEquals(15, Rules.waitSeconds(3, growing = false))
    }

    @Test
    fun nightCrossesMidnight() {
        assertTrue(Rules.isNight(23))
        assertTrue(Rules.isNight(0))
        assertTrue(Rules.isNight(5))
        assertFalse(Rules.isNight(6))
        assertFalse(Rules.isNight(22))
    }

    @Test
    fun decisions() {
        assertEquals(Rules.Action.PAUSE, Rules.decide(day, 12, passUntil = 0, now = 100, swipes = 0))
        assertEquals(Rules.Action.ALLOW, Rules.decide(day, 12, passUntil = 200, now = 100, swipes = 4))
        assertEquals(Rules.Action.PAUSE, Rules.decide(day, 12, passUntil = 200, now = 100, swipes = 5))
        assertEquals(Rules.Action.ALLOW, Rules.decide(day.copy(swipeStop = false), 12, 200, 100, 50))
        assertEquals(Rules.Action.SEND_BACK, Rules.decide(day, 23, passUntil = 200, now = 100, swipes = 0))
        assertEquals(Rules.Action.SEND_BACK, Rules.decide(day.copy(strict = true), 12, 200, 100, 0))
    }

    @Test
    fun reasonNeedsThreeWords() {
        assertFalse(Rules.isReasonValid("  just   because "))
        assertTrue(Rules.isReasonValid("दोस्त का video"))
    }

    @Test
    fun findsPlayers() {
        val yt = "com.google.android.youtube:id/"
        val ig = "com.instagram.android:id/"
        assertEquals(Kind.PLAYER, Detection.classify(TargetApp.YOUTUBE, yt + "reel_recycler", ""))
        assertEquals(Kind.OTHER, Detection.classify(TargetApp.YOUTUBE, yt + "results", ""))
        assertEquals(Kind.PLAYER, Detection.classify(TargetApp.INSTAGRAM, ig + "clips_viewer_view_pager", ""))
        assertEquals(Kind.OTHER, Detection.classify(TargetApp.INSTAGRAM, ig + "clips_tab", ""))
        assertEquals(Kind.SAFE, Detection.classify(TargetApp.INSTAGRAM, ig + "direct_thread_toolbar", ""))
        assertEquals(Kind.PLAYER, Detection.classify(TargetApp.SNAPCHAT, "", "Spotlight"))
        assertEquals(Kind.OTHER, Detection.classify(TargetApp.SNAPCHAT, "", "Spotlight tab"))
    }

    @Test
    fun onlyFullScreenCounts() {
        assertTrue(Detection.fillsScreen(1080, 2200, 1080, 2400))
        assertFalse(Detection.fillsScreen(1080, 1350, 1080, 2400))
    }

    @Test
    fun everyLanguageHasText() {
        Language.entries.forEach {
            val s = Strings.of(it)
            assertTrue(s.stop.isNotBlank())
            assertTrue(s.nthTime(3).isNotBlank())
        }
        assertEquals("11th", Strings.englishOrdinal(11))
        assertEquals("22nd", Strings.englishOrdinal(22))
    }
}
