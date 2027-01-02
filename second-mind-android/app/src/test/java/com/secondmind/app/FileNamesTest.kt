package com.secondmind.app

import com.secondmind.app.data.media.FileNames
import com.secondmind.app.data.local.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The saved sound of a reel gets a safe file name; keeping it is off until the person asks. */
class FileNamesTest {
    @Test
    fun file_names_are_made_safe() {
        assertEquals("AC DC Back In Black", FileNames.safe("AC/DC: Back In Black"))
        assertEquals("What", FileNames.safe("  What?*\"<>|  "))
        assertEquals("Sound", FileNames.safe("///"))
        assertEquals("Reel sound", FileNames.safe("", "Reel sound"))
        assertEquals("Hello", FileNames.safe("...Hello..."))
        assertEquals("a b", FileNames.safe("a\n\tb"))
        assertEquals(90, FileNames.safe("x".repeat(300)).length)
        assertEquals("Hindi गाना", FileNames.safe("Hindi गाना"))
    }

    @Test
    fun keeping_the_sound_is_off_by_default() {
        assertFalse(UserSettings().keepReelSound)
    }
}
