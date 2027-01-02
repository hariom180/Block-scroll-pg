package com.secondmind.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.secondmind.app.ui.components.ScrollChrome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The top and bottom bars leave while a list is scrolled down for a while and come back after a short pull up. */
class ScrollChromeTest {
    private fun ScrollChrome.scroll(dy: Float) {
        connection.onPreScroll(Offset(0f, dy), NestedScrollSource.UserInput)
    }

    @Test
    fun aLongScrollDownHidesTheBarsAndAShortPullBackShowsThem() {
        val chrome = ScrollChrome()
        assertTrue(chrome.visible)
        repeat(3) { chrome.scroll(-15f) } // 45 px: still visible
        assertTrue(chrome.visible)
        repeat(2) { chrome.scroll(-15f) } // 75 px: hidden
        assertFalse(chrome.visible)
        chrome.scroll(15f) // 15 px up: not yet
        assertFalse(chrome.visible)
        chrome.scroll(15f) // 30 px up: back
        assertTrue(chrome.visible)
    }

    @Test
    fun aChangeOfDirectionStartsANewCount() {
        val chrome = ScrollChrome()
        chrome.scroll(-50f)
        chrome.scroll(20f)
        chrome.scroll(-50f)
        assertTrue(chrome.visible) // 50 px down twice, but never 60 px in one go
    }

    @Test
    fun sidewaysScrollingAndShowDoNotConfuseIt() {
        val chrome = ScrollChrome()
        chrome.scroll(0f)
        assertTrue(chrome.visible)
        repeat(6) { chrome.scroll(-15f) }
        assertFalse(chrome.visible)
        chrome.show()
        assertTrue(chrome.visible)
    }
}
