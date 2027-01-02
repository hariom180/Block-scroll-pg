package com.secondmind.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Tells a screen whether its top and bottom bars should show, from how the list under it is being scrolled:
 * scrolling down through the list for a while hides them, scrolling back up a little brings them back.
 * Put [connection] on a parent of the list with Modifier.nestedScroll.
 */
@Stable
class ScrollChrome {
    var visible by mutableStateOf(true)
        private set

    private var travelled = 0f

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val dy = available.y
            if (dy == 0f) return Offset.Zero
            // A change of direction starts a new count, so a long scroll followed by a small pull back still reacts.
            if ((dy < 0f && travelled > 0f) || (dy > 0f && travelled < 0f)) travelled = 0f
            travelled += dy
            if (travelled < -HIDE_AFTER_PX) {
                visible = false
                travelled = 0f
            } else if (travelled > SHOW_AFTER_PX) {
                visible = true
                travelled = 0f
            }
            return Offset.Zero
        }
    }

    fun show() {
        visible = true
        travelled = 0f
    }

    private companion object {
        const val HIDE_AFTER_PX = 60f
        const val SHOW_AFTER_PX = 28f
    }
}

@Composable
fun rememberScrollChrome(): ScrollChrome = remember { ScrollChrome() }
