package com.secondmind.app

import com.secondmind.app.data.media.ReelSoundNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The words of the "reel sound not available" notification. */
class ReelSoundNoticeTest {
    @Test
    fun theReasonComesFirstThenWhatGeminiUsed() {
        assertEquals(
            "Could not download the video. Gemini used only the link and what you added.",
            ReelSoundNotice.text("Could not download the video.")
        )
        assertEquals(
            "No sound was saved. Gemini used only the link and what you added.",
            ReelSoundNotice.text("  No sound was saved  ")
        )
    }

    @Test
    fun aMissingReasonStillSaysSomething() {
        assertEquals(
            "The sound could not be fetched. Gemini used only the link and what you added.",
            ReelSoundNotice.text("   ")
        )
    }

    @Test
    fun whenSoundIsNotTriedThePersonIsToldWhy() {
        assertTrue(ReelSoundNotice.whyNotTried(fullEdition = true).contains("switched off"))
        assertTrue(ReelSoundNotice.whyNotTried(fullEdition = false).contains("small edition"))
    }
}
