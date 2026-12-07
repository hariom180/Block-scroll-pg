package com.ruko.app.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.ruko.app.R

/** A full-screen Compose window drawn over the other app. Use from the main thread only. */
class PauseOverlay(private val context: Context) {

    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: FrameLayout? = null
    private var owner: OverlayOwner? = null

    val isShowing: Boolean
        get() = view != null

    fun show(onBackKey: () -> Unit, content: @Composable () -> Unit): Boolean {
        if (isShowing) return true
        val themed = ContextThemeWrapper(context, R.style.Theme_Ruko)
        val newOwner = OverlayOwner()
        val frame = BackKeyFrame(themed, onBackKey)
        // Compose looks for these owners on the root view of the window.
        frame.setViewTreeLifecycleOwner(newOwner)
        frame.setViewTreeSavedStateRegistryOwner(newOwner)
        frame.addView(ComposeView(themed).apply { setContent(content) })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            0,
            PixelFormat.TRANSLUCENT
        )
        @Suppress("DEPRECATION")
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Shrink above the keyboard so the buttons stay reachable.
            params.fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.ime()
        }

        return try {
            windows.addView(frame, params)
            view = frame
            owner = newOwner
            true
        } catch (e: RuntimeException) {
            newOwner.destroy()
            false
        }
    }

    fun dismiss() {
        val current = view ?: return
        view = null
        runCatching { windows.removeView(current) }
        owner?.destroy()
        owner = null
    }

    private class BackKeyFrame(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    private class OverlayOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle
            get() = registry
        override val savedStateRegistry: SavedStateRegistry
            get() = savedState.savedStateRegistry

        init {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
