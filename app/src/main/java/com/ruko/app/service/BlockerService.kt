package com.ruko.app.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.ruko.app.core.Rules
import com.ruko.app.core.Strings
import com.ruko.app.core.TargetApp
import com.ruko.app.data.Store
import com.ruko.app.ui.PauseFlow
import com.ruko.app.ui.RukoTheme
import java.time.LocalTime

/**
 * Watches the three target apps and puts the pause screen over their short-video feeds.
 *
 * All state is read and changed on the main thread. Only the screen scan runs on [scanThread].
 */
class BlockerService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var scanThread: HandlerThread
    private lateinit var scanner: Handler
    private lateinit var store: Store
    private lateinit var overlay: PauseOverlay
    private lateinit var silencer: MediaSilencer

    private var alive = false
    private var scanPending = false
    private var lastScanAt = 0L

    /** The target app currently in front, or null. */
    private var foreground: TargetApp? = null

    /** The target app whose short videos were on screen at the last scan, or null. */
    private var watching: TargetApp? = null

    private val passUntil = mutableMapOf<TargetApp, Long>()
    private val swipes = mutableMapOf<TargetApp, Int>()
    private var lastSwipeAt = 0L
    private var ignoreUntil = 0L

    /** A pass can run out while the user is not touching the screen, so also look on a timer. */
    private val ticker = object : Runnable {
        override fun run() {
            if (foreground != null && getSystemService(PowerManager::class.java).isInteractive) requestScan()
            main.postDelayed(this, TICK_MS)
        }
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = closePause()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (alive) return
        store = Store(this)
        overlay = PauseOverlay(this)
        silencer = MediaSilencer(this, store)
        silencer.restore()
        scanThread = HandlerThread("ruko-scan").apply { start() }
        scanner = Handler(scanThread.looper)
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        alive = true
        main.postDelayed(ticker, TICK_MS)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!alive || event == null) return
        val source = event.packageName?.toString() ?: return
        // Our own pause screen, the notification shade and the keyboard do not mean the user left.
        if (source == packageName || source == "com.android.systemui" || source == "android" || isKeyboard(source)) return

        val app = TargetApp.fromPackage(source)
        if (app == null) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                foreground = null
                watching = null
                closePause()
            }
            return
        }
        foreground = app
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) countSwipe(app)
        requestScan()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (alive) {
            alive = false
            main.removeCallbacksAndMessages(null)
            scanThread.quitSafely()
            unregisterReceiver(screenOff)
            closePause()
        }
        super.onDestroy()
    }

    private fun isKeyboard(source: String): Boolean =
        getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == source }

    private fun requestScan() {
        if (scanPending || overlay.isShowing) return
        scanPending = true
        val wait = (lastScanAt + MIN_SCAN_GAP_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        scanner.postDelayed({
            val player = runCatching { rootInActiveWindow?.let { ScreenScanner.playerOnScreen(it) } }.getOrNull()
            main.post {
                scanPending = false
                lastScanAt = SystemClock.elapsedRealtime()
                if (alive) onScanned(player)
            }
        }, wait)
    }

    private fun onScanned(app: TargetApp?) {
        // The user may have left while the scan was running.
        if (overlay.isShowing || foreground == null) return
        watching = app
        val now = SystemClock.elapsedRealtime()
        if (app == null || now < ignoreUntil || !store.isBlocked(app)) return

        val action = Rules.decide(
            settings = store.settings(),
            hour = LocalTime.now().hour,
            passUntil = passUntil[app] ?: 0L,
            now = now,
            swipes = swipes[app] ?: 0
        )
        when (action) {
            Rules.Action.ALLOW -> Unit
            Rules.Action.PAUSE -> showPause(app)
            Rules.Action.SEND_BACK -> sendBack()
        }
    }

    private fun countSwipe(app: TargetApp) {
        val now = SystemClock.elapsedRealtime()
        if (watching != app || now >= (passUntil[app] ?: 0L)) return
        // One swipe fires several scroll events.
        if (now - lastSwipeAt < SWIPE_DEBOUNCE_MS) return
        lastSwipeAt = now
        swipes[app] = (swipes[app] ?: 0) + 1
    }

    private fun showPause(app: TargetApp) {
        val strings = Strings.of(store.language)
        if (!Settings.canDrawOverlays(this)) {
            toast(strings.overlayMissing)
            sendBack()
            return
        }
        // The pass is over (time or swipes).
        passUntil.remove(app)

        val settings = store.settings()
        val day = store.today()
        val timesToday = day.shown + 1
        val passesLeft = (settings.dailyPasses - day.passesUsed).coerceAtLeast(0)
        val waitSeconds = Rules.waitSeconds(day.passesUsed, settings.growingWait)

        silencer.silence()
        val shown = overlay.show(onBackKey = ::goBack) {
            RukoTheme {
                PauseFlow(
                    strings = strings,
                    app = app,
                    timesToday = timesToday,
                    waitSeconds = waitSeconds,
                    passesLeft = passesLeft,
                    onGoBack = ::goBack,
                    onWatch = { minutes, reason -> grantPass(app, minutes, reason) }
                )
            }
        }
        if (shown) store.recordShown() else silencer.restore()
    }

    private fun grantPass(app: TargetApp, minutes: Int, reason: String) {
        if (!overlay.isShowing) return
        store.recordPass(reason)
        passUntil[app] = SystemClock.elapsedRealtime() + minutes * 60_000L
        swipes[app] = 0
        closePause()
    }

    private fun goBack() {
        if (!overlay.isShowing) return
        store.recordWentBack()
        ignoreUntil = SystemClock.elapsedRealtime() + AFTER_BACK_MS
        closePause()
        // Give the window a moment to go away, so Back reaches the app below.
        main.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 250)
    }

    /** Strict mode and night: no questions. */
    private fun sendBack() {
        store.recordShown()
        store.recordWentBack()
        ignoreUntil = SystemClock.elapsedRealtime() + AFTER_BACK_MS
        toast(Strings.of(store.language).sentBack)
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private fun closePause() {
        if (!overlay.isShowing) return
        overlay.dismiss()
        silencer.restore()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val TICK_MS = 1500L
        const val MIN_SCAN_GAP_MS = 400L
        const val SWIPE_DEBOUNCE_MS = 700L
        const val AFTER_BACK_MS = 2500L
    }
}
