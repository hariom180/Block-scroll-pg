package com.example

import kotlinx.coroutines.*
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import android.view.Gravity

import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import android.media.AudioManager
import android.media.AudioFocusRequest
import android.os.Build
import android.view.KeyEvent
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import android.os.PowerManager

class ShortsBlockerService : AccessibilityService() {
    private val NOTIFICATION_ID = 4040

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var isOverlayShowing = false
    private var sharedPreferences: SharedPreferences? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val coroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        throwable.printStackTrace()
    }
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob() + coroutineExceptionHandler)
    
    private var lastUnlockTime = 0L
    private var lastShortsActivityTime = 0L
    
    private var checkJob: Job? = null
    private val isChecking = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var currentForegroundPackage: String = ""
    
    private var lastReliefUpdateTime = 0L

    // Grace period of the most recent unlock. It shrinks with every bypass of the day (see BypassLog.graceMs).
    private var lastGraceMs = 0L

    // Detection helpers (see DetectionRules): view IDs the user added, and the optional detection report.
    @Volatile private var extraIdsLoadedAt = 0L
    @Volatile private var extraIdsYT: List<String> = emptyList()
    @Volatile private var extraIdsIG: List<String> = emptyList()
    @Volatile private var extraIdsSC: List<String> = emptyList()
    private val detectionReport = DetectionReport()
    @Volatile private var lastReportWriteTime = 0L
    @Volatile private var lastReportText = ""
    @Volatile
    private var lastOverlayPermissionToastTime = 0L
    private var unlockCountdownRunnable: Runnable? = null

    private fun baseCooldownMs(): Long {
        val minutes = sharedPreferences?.getInt("session_duration_minutes", FrictionRules.DEFAULT_SESSION_MINUTES)
            ?: FrictionRules.DEFAULT_SESSION_MINUTES
        return minutes * 60 * 1000L
    }

    private fun effectiveCooldownMs(): Long = if (lastGraceMs > 0L) lastGraceMs else baseCooldownMs()

    // Swipe limit: number of Shorts swipes since the last unlock / the start of this Shorts visit.
    private val swipeCount = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile
    private var lastSwipeCountedTime = 0L

    private fun swipeLimitHit(): Boolean {
        if (!FrictionRules.swipeLimitEnabled(sharedPreferences)) return false
        return swipeCount.get() >= FrictionRules.swipeLimit(sharedPreferences)
    }

    /** Called every time Shorts are seen on screen. A long gap means a new visit, so counting starts again. */
    private fun noteShortsSeen(now: Long) {
        if (now - lastShortsActivityTime > FrictionRules.SWIPE_SESSION_RESET_MS) {
            swipeCount.set(0)
        }
        lastShortsActivityTime = now
    }

    private fun registerSwipe(now: Long) {
        if (now - lastSwipeCountedTime < FrictionRules.SWIPE_DEBOUNCE_MS) return
        lastSwipeCountedTime = now
        swipeCount.incrementAndGet()
    }

    private fun cancelUnlockCountdown() {
        unlockCountdownRunnable?.let { mainHandler.removeCallbacks(it) }
        unlockCountdownRunnable = null
    }

    /** Re-reads the "Extra View IDs" from settings, at most every 3 seconds. */
    private fun refreshExtraIds() {
        val now = System.currentTimeMillis()
        if (now - extraIdsLoadedAt < 3_000L) return
        extraIdsLoadedAt = now
        extraIdsYT = DetectionRules.parseExtraIds(sharedPreferences?.getString(DetectionRules.KEY_EXTRA_YOUTUBE, ""))
        extraIdsIG = DetectionRules.parseExtraIds(sharedPreferences?.getString(DetectionRules.KEY_EXTRA_INSTAGRAM, ""))
        extraIdsSC = DetectionRules.parseExtraIds(sharedPreferences?.getString(DetectionRules.KEY_EXTRA_SNAPCHAT, ""))
    }

    /** Adds the big views on screen to the detection report and saves it (at most every 5 seconds). */
    private fun recordDetectionReport(root: android.view.accessibility.AccessibilityNodeInfo, packageName: String, blocked: Boolean) {
        val prefs = sharedPreferences ?: return
        // "Clear" in Developer Settings empties the stored text. Forget what is kept in memory as well.
        if (lastReportText.isNotEmpty() && prefs.getString(DetectionRules.KEY_REPORT_TEXT, "").isNullOrEmpty()) {
            detectionReport.clear()
            lastReportText = ""
        }
        val metrics = android.content.res.Resources.getSystem().displayMetrics
        walkForReport(
            root,
            appLabelFor(packageName.lowercase()),
            metrics.widthPixels.coerceAtLeast(1),
            metrics.heightPixels.coerceAtLeast(1),
            blocked,
            0,
            IntArray(1) { 0 }
        )

        val now = System.currentTimeMillis()
        if (now - lastReportWriteTime > 5_000L && detectionReport.consumeChanged()) {
            lastReportWriteTime = now
            lastReportText = detectionReport.render()
            prefs.edit().putString(DetectionRules.KEY_REPORT_TEXT, lastReportText).apply()
        }
    }

    private fun walkForReport(
        node: android.view.accessibility.AccessibilityNodeInfo?,
        app: String,
        screenWidth: Int,
        screenHeight: Int,
        blocked: Boolean,
        depth: Int,
        nodeCount: IntArray
    ) {
        if (node == null || depth > 40 || nodeCount[0] > 1000) return
        nodeCount[0]++
        try {
            if (node.isVisibleToUser) {
                val rect = android.graphics.Rect()
                node.getBoundsInScreen(rect)
                val widthPct = rect.width() * 100 / screenWidth
                val heightPct = rect.height() * 100 / screenHeight
                if (widthPct >= 60 && heightPct >= 60) {
                    detectionReport.record(
                        app,
                        node.viewIdResourceName?.lowercase() ?: "",
                        node.className?.toString() ?: "",
                        widthPct,
                        heightPct,
                        blocked
                    )
                }
            }
            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (e: Exception) { null }
                if (child != null) {
                    walkForReport(child, app, screenWidth, screenHeight, blocked, depth + 1, nodeCount)
                    try { child.recycle() } catch (e: Exception) {}
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun formatGrace(ms: Long): String =
        if (ms >= 60_000L && ms % 60_000L == 0L) "${ms / 60_000L} min" else "${ms / 1000L}s"

    private fun appLabelFor(pkg: String): String = when {
        pkg.contains("youtube") -> "YouTube"
        pkg.contains("instagram") -> "Instagram"
        pkg.contains("snapchat") -> "Snapchat"
        else -> "Unknown"
    }

    private fun isTargetSocialApp(pkg: String): Boolean {
        return pkg.contains("youtube") || pkg.contains("instagram") || pkg.contains("snapchat")
    }

    private fun handleReliefTime(currentTime: Long, packageName: String): Boolean {
        val dailyReliefMinutes = (sharedPreferences?.getInt("daily_relief_minutes", FrictionRules.DEFAULT_RELIEF_MINUTES)
            ?: FrictionRules.DEFAULT_RELIEF_MINUTES).coerceIn(0, FrictionRules.MAX_RELIEF_MINUTES)
        if (dailyReliefMinutes <= 0) return false
        
        val allowYt = sharedPreferences?.getBoolean("allowance_youtube", true) ?: true
        val allowIg = sharedPreferences?.getBoolean("allowance_instagram", true) ?: true
        val allowSnap = sharedPreferences?.getBoolean("allowance_snapchat", true) ?: true
        
        val isAppAllowedForRelief = when {
            packageName.contains("youtube") -> allowYt
            packageName.contains("instagram") -> allowIg
            packageName.contains("snapchat") -> allowSnap
            else -> false
        }
        
        if (!isAppAllowedForRelief) {
            lastReliefUpdateTime = 0L
            return false
        }
        
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        val today = sdf.format(java.util.Date(currentTime))
        
        var lastDate = sharedPreferences?.getString("last_relief_date", "") ?: ""
        var usedReliefMs = sharedPreferences?.getLong("used_relief_ms", 0L) ?: 0L
        
        if (today != lastDate) {
            usedReliefMs = 0L
            lastDate = today
        }
        
        val delta = if (lastReliefUpdateTime > 0 && currentTime - lastReliefUpdateTime < 5000L) {
            currentTime - lastReliefUpdateTime
        } else {
            0L
        }
        lastReliefUpdateTime = currentTime
        
        if (delta > 0) {
            usedReliefMs += delta
            sharedPreferences?.edit()?.apply {
                putString("last_relief_date", lastDate)
                putLong("used_relief_ms", usedReliefMs)
                apply()
            }
        } else if (lastDate != sharedPreferences?.getString("last_relief_date", "")) {
            sharedPreferences?.edit()?.putString("last_relief_date", lastDate)?.putLong("used_relief_ms", 0L)?.apply()
        }
        
        val totalReliefMs = dailyReliefMinutes * 60 * 1000L
        return usedReliefMs < totalReliefMs
    }

    private fun startPeriodicCheck() {
        checkJob?.cancel()
        checkJob = serviceScope.launch {
            delay(1500L) // Allow AccessibilityService binder connection to finish settling
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            while(isActive) {
                try {
                    if (!powerManager.isInteractive) {
                        removeProgressOverlay()
                        delay(5000L) // Sleep longer if screen is off
                        continue
                    }
                    if (!isOverlayShowing) {
                        val fgPkg = currentForegroundPackage
                        if (fgPkg.isNotEmpty() && !isTargetSocialApp(fgPkg)) {
                            removeProgressOverlay()
                            delay(2000L)
                            continue
                        }
                        val currentTime = System.currentTimeMillis()
                        val sessionCooldownMs = effectiveCooldownMs()
                        
                        // Use atomic compareAndSet to avoid stalling the loop if onAccessibilityEvent is checking
                        if (isChecking.compareAndSet(false, true)) {
                            var isWatchingShorts = false
                            try {
                                val rootNode = try { rootInActiveWindow } catch (e: Exception) { null }
                                if (rootNode != null) {
                                    val packageName = rootNode.packageName?.toString() ?: ""
                                    if (isTargetSocialApp(packageName)) {
                                        val blockYT = sharedPreferences?.getBoolean("block_youtube", true) ?: true
                                        val blockIG = sharedPreferences?.getBoolean("block_instagram", true) ?: true
                                        val blockSC = sharedPreferences?.getBoolean("block_snapchat", true) ?: true
                                        isWatchingShorts = checkNodeForShortsOrReels(rootNode, blockYT, blockIG, blockSC, 0, IntArray(1) { 0 })
                                        if (isWatchingShorts) {
                                            val isReliefActive = handleReliefTime(currentTime, packageName)
                                            noteShortsSeen(currentTime)
                                            val nightStrictNow = FrictionRules.isNightStrict(sharedPreferences)
                                            if (nightStrictNow || swipeLimitHit() || (!isReliefActive && currentTime >= lastUnlockTime + sessionCooldownMs)) {
                                                val strictModeYT = sharedPreferences?.getBoolean("strict_mode_youtube", false) ?: false
                                                val strictModeIG = sharedPreferences?.getBoolean("strict_mode_instagram", false) ?: false
                                                val strictModeSC = sharedPreferences?.getBoolean("strict_mode_snapchat", false) ?: false
                                                
                                                val isStrictMode = nightStrictNow || when {
                                                    packageName.contains("youtube") -> strictModeYT
                                                    packageName.contains("instagram") -> strictModeIG
                                                    packageName.contains("snapchat") -> strictModeSC
                                                    else -> false
                                                }
                                                
                                                lastBlockedPackage = packageName
                                                
                                                if (isStrictMode) {
                                                    lastBackNavigationTime = System.currentTimeMillis()
                                                    mainHandler.post { redirectToSafeFeed() }
                                                } else {
                                                    showFrictionOverlay()
                                                }
                                            }
                                        }
                                    }
                                    try {
                                        rootNode.recycle()
                                    } catch (e: Exception) {}
                                }
                            } finally {
                                isChecking.set(false)
                            }
                            
                            // Treat as watching if detected within last 3 seconds
                            val effectivelyWatching = isWatchingShorts || (currentTime - lastShortsActivityTime < 3000L)
                            
                            val enableFloatingTimer = sharedPreferences?.getBoolean("enable_floating_timer", false) ?: false
                            
                            if (enableFloatingTimer && effectivelyWatching && currentTime < lastUnlockTime + sessionCooldownMs) {
                                showOrUpdateProgressOverlay(lastUnlockTime + sessionCooldownMs - currentTime)
                            } else {
                                removeProgressOverlay()
                            }
                        }
                    } else {
                        removeProgressOverlay()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                
                // Increase polling interval to save battery, as onAccessibilityEvent covers state changes
                delay(2000L) 
            }
        }
    }
    
    private var progressOverlayView: View? = null
    private var isProgressOverlayShowing = false

    private fun showOrUpdateProgressOverlay(timeLeftMs: Long) {
        if (!Settings.canDrawOverlays(this)) return

        val sessionCooldownMs = effectiveCooldownMs()

        mainHandler.post {
            if (progressOverlayView == null) {
                val context = android.view.ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
                val container = android.widget.LinearLayout(context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setBackgroundColor(android.graphics.Color.parseColor("#99000000")) // Semi-transparent black
                    setPadding(24, 16, 24, 16)
                    
                    val shape = android.graphics.drawable.GradientDrawable()
                    shape.cornerRadius = 20f
                    shape.setColor(android.graphics.Color.parseColor("#99000000"))
                    background = shape
                }
                
                val text = TextView(context).apply {
                    tag = "progress_text"
                    setTextColor(android.graphics.Color.WHITE)
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(0, 0, 0, 8)
                }
                
                val progressBar = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    tag = "progress_bar"
                    isIndeterminate = false
                    max = sessionCooldownMs.toInt()
                    progress = timeLeftMs.toInt()
                    layoutParams = android.widget.LinearLayout.LayoutParams(200, 10)
                    
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        progressTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#4CAF50"))
                    }
                }
                
                container.addView(text)
                container.addView(progressBar)
                progressOverlayView = container
                
                val layoutParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 32
                    y = 120 // Adjust to not overlap with status bar
                }
                
                try {
                    windowManager.addView(progressOverlayView, layoutParams)
                    isProgressOverlayShowing = true
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            // Update existing view
            progressOverlayView?.let { container ->
                val text = container.findViewWithTag<TextView>("progress_text")
                val bar = container.findViewWithTag<android.widget.ProgressBar>("progress_bar")
                
                val secondsLeft = timeLeftMs / 1000
                val min = secondsLeft / 60
                val sec = secondsLeft % 60
                text?.text = String.format("Block in %02d:%02d", min, sec)
                
                bar?.max = sessionCooldownMs.toInt()
                bar?.progress = timeLeftMs.toInt()
                
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    if (timeLeftMs < 10000) {
                        bar?.progressTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#F44336")) // Red if < 10s
                    } else {
                        bar?.progressTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#4CAF50")) // Green
                    }
                }
            }
        }
    }

    private fun removeProgressOverlay() {
        mainHandler.post {
            if (isProgressOverlayShowing && progressOverlayView != null) {
                try {
                    windowManager.removeView(progressOverlayView)
                } catch (e: Exception) {}
                progressOverlayView = null
                isProgressOverlayShowing = false
            }
        }
    }

    private var lastBackNavigationTime = 0L
    private val BACK_NAVIGATION_COOLDOWN_MS = 2500L // Small cooldown to prevent loop after pressing Go Back
    
    private var lastBlockedPackage = ""
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    // What the phone was doing before the overlay paused it, so we only undo what we changed.
    private var musicWasActive = false
    private var musicWasMuted = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            sharedPreferences = getSharedPreferences("shorts_blocker_prefs", Context.MODE_PRIVATE)
            audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        } catch (t: Throwable) {
            t.printStackTrace()
        }

        try {
            ReminderReceiver.cancelReminder(this)
            val notificationManagerCompat = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManagerCompat.cancel(4041)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "shorts_blocker_channel",
                    "Service Status",
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "Keeps the blocker service alive."
                }
                notificationManagerCompat.createNotificationChannel(channel)
            }

            val notification = NotificationCompat.Builder(this, "shorts_blocker_channel")
                .setContentTitle("Shorts Blocker")
                .setContentText("Running in background to block shorts")
                .setSmallIcon(R.drawable.ic_block)
                .setColor(android.graphics.Color.parseColor("#FF007F"))
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .build()

            notificationManagerCompat.notify(NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            t.printStackTrace()
        }

        try {
            startPeriodicCheck()
        } catch (t: Throwable) {
            t.printStackTrace()
        }
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        checkJob?.cancel()
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {}
        ReminderReceiver.scheduleNextReminder(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        checkJob?.cancel()
        serviceScope.cancel()
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {}
        removeFrictionOverlay()
        removeProgressOverlay()
    }

    private fun requestAudioFocusToPauseMedia() {
        try {
            musicWasActive = audioManager?.isMusicActive == true
            musicWasMuted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                audioManager?.isStreamMute(AudioManager.STREAM_MUSIC) == true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (audioFocusRequest == null) {
                    audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setOnAudioFocusChangeListener { }
                        .setAudioAttributes(
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        .build()
                }
                audioManager?.requestAudioFocus(audioFocusRequest!!)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    { },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            
            // Dispatch Pause
            val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)
            audioManager?.dispatchMediaKeyEvent(downEvent)
            val upEvent = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE)
            audioManager?.dispatchMediaKeyEvent(upEvent)
            
            // Dispatch Stop as a fallback
            val downStop = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP)
            audioManager?.dispatchMediaKeyEvent(downStop)
            val upStop = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP)
            audioManager?.dispatchMediaKeyEvent(upStop)

            // Temporarily mute to assure the user feels it's stopped
            audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun abandonAudioFocusToResumeMedia() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let {
                    audioManager?.abandonAudioFocusRequest(it)
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus { }
            }
            
            // Dispatch Play, but only if something was actually playing before we paused it.
            // Otherwise the Play key would start the last-used media app out of nowhere.
            if (musicWasActive) {
                val downEvent = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)
                audioManager?.dispatchMediaKeyEvent(downEvent)
                val upEvent = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY)
                audioManager?.dispatchMediaKeyEvent(upEvent)
            }

            // Unmute
            // Unmute only if the user had not muted media themselves before the overlay appeared.
            if (!musicWasMuted) {
                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private var lastProcessTime = 0L
    private val THROTTLE_MS = 600L

    @Volatile private var imePackages: Set<String> = emptySet()
    @Volatile private var imePackagesLoadedAt = 0L

    /**
     * True for the on-screen keyboard. Tapping the password field opens the keyboard, and its window events
     * must not be mistaken for "the user left the app", or the overlay is removed and shown again (countdown restarts).
     * Uses the list of installed keyboards, plus name hints as a fallback.
     */
    private fun isInputMethodPackage(pkg: String): Boolean {
        if (pkg.isEmpty()) return false
        val now = System.currentTimeMillis()
        if (now - imePackagesLoadedAt > 30_000L) {
            imePackagesLoadedAt = now
            imePackages = try {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.inputMethodList.map { it.packageName }.toSet()
            } catch (e: Exception) {
                imePackages
            }
        }
        if (pkg in imePackages) return true
        val p = pkg.lowercase()
        return p.contains("inputmethod") || p.contains("keyboard") || p.contains("gboard") ||
            p.contains("honeyboard") || p.contains("swiftkey") || p.endsWith(".ime")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        try {
            val packageName = event.packageName?.toString() ?: ""
            val eventType = event.eventType

            val isSystemApp = packageName == "com.android.systemui" || packageName == "android"
            val isKeyboard = isInputMethodPackage(packageName)

            if (isSystemApp || isKeyboard) {
                return
            }

            if (packageName.isNotEmpty() && packageName != this.packageName) {
                currentForegroundPackage = packageName
            }

            val isTargetEvent = packageName.isNotEmpty() && isTargetSocialApp(packageName)
            if (!isTargetEvent) {
                val isOurAppActive = packageName == this.packageName
                if (!isOurAppActive && eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    if (isOverlayShowing) {
                        mainHandler.post { removeFrictionOverlay() }
                    }
                    removeProgressOverlay()
                }
                return
            }

            // Quick throttling before doing heavy IPC like rootInActiveWindow
            val currentTime = System.currentTimeMillis()
            val isUrgentEvent = (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || eventType == AccessibilityEvent.TYPE_VIEW_CLICKED)
            val isThrottled = (currentTime - lastProcessTime < 400L)

            if (!isUrgentEvent && isThrottled) {
                return
            }
            lastProcessTime = currentTime

            // Trigger on state change, scroll, or click.
            if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED || 
                eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || 
                eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                
                val blockYT = sharedPreferences?.getBoolean("block_youtube", true) ?: true
                val blockIG = sharedPreferences?.getBoolean("block_instagram", true) ?: true
                val blockSC = sharedPreferences?.getBoolean("block_snapchat", true) ?: true

                // Handle layout traversal on a background thread to prevent ANRs.
                if (!isChecking.compareAndSet(false, true)) {
                    return
                }
                serviceScope.launch {
                    try {
                        var isAddictiveMedia = false
                        val activeRoot = try { rootInActiveWindow } catch (e: Exception) { null }
                        if (activeRoot != null) {
                            val activePackage = activeRoot.packageName?.toString() ?: ""
                            if (activePackage.isNotEmpty() && !isTargetSocialApp(activePackage)) {
                                if (isOverlayShowing && activePackage != this@ShortsBlockerService.packageName && !isInputMethodPackage(activePackage)) {
                                    mainHandler.post { removeFrictionOverlay() }
                                }
                                try { activeRoot.recycle() } catch (e: Exception) {}
                                return@launch
                            }
                            isAddictiveMedia = checkNodeForShortsOrReels(activeRoot, blockYT, blockIG, blockSC, 0, IntArray(1) { 0 })
                            if (sharedPreferences?.getBoolean(DetectionRules.KEY_REPORT_ENABLED, false) == true) {
                                recordDetectionReport(activeRoot, activePackage.ifEmpty { packageName }, isAddictiveMedia)
                            }
                            try {
                                activeRoot.recycle()
                            } catch (e: Exception) { /* ignore */ }
                        }

                        if (isAddictiveMedia) {
                            val currentTimeMs = System.currentTimeMillis()
                            val isReliefActive = handleReliefTime(currentTimeMs, packageName)
                            noteShortsSeen(currentTimeMs)
                            if (eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) registerSwipe(currentTimeMs)
                            val nightStrictNow = FrictionRules.isNightStrict(sharedPreferences)
                            val strictModeYT = sharedPreferences?.getBoolean("strict_mode_youtube", false) ?: false
                            val strictModeIG = sharedPreferences?.getBoolean("strict_mode_instagram", false) ?: false
                            val strictModeSC = sharedPreferences?.getBoolean("strict_mode_snapchat", false) ?: false
                            
                            val isStrictMode = nightStrictNow || when {
                                packageName.contains("youtube") -> strictModeYT
                                packageName.contains("instagram") -> strictModeIG
                                packageName.contains("snapchat") -> strictModeSC
                                else -> false
                            }
                            
                            lastBlockedPackage = packageName
                            
                            val sessionCooldownMs = effectiveCooldownMs()
                            
                            if (nightStrictNow || swipeLimitHit() || (!isReliefActive && currentTimeMs >= lastUnlockTime + sessionCooldownMs)) {
                                if (currentTimeMs < lastBackNavigationTime + BACK_NAVIGATION_COOLDOWN_MS) {
                                    return@launch
                                }
                                
                                if (isStrictMode) {
                                    lastBackNavigationTime = currentTimeMs
                                    mainHandler.post { redirectToSafeFeed() }
                                } else {
                                    showFrictionOverlay()
                                }
                            }
                        } else if (isOverlayShowing && eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                            // Only remove if it's a WINDOW_STATE_CHANGED (e.g. going back to the home feed)
                            // We don't do this on CONTENT_CHANGED to prevent flickering while shorts is still loading.
                            removeFrictionOverlay()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    } finally {
                        isChecking.set(false)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun isSafeScreen(node: android.view.accessibility.AccessibilityNodeInfo?, packageName: String, depth: Int = 0, nodeCount: IntArray = IntArray(1) { 0 }): Boolean {
        if (node == null) return false
        if (depth > 40 || nodeCount[0] > 1000) return false
        nodeCount[0]++

        try {
            val text = node.text?.toString()?.lowercase() ?: ""
            val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
            val viewId = node.viewIdResourceName?.lowercase() ?: ""

            if (packageName.contains("instagram")) {
                // Check for Camera/Story Creation markers
                if (viewId.contains("camera_switch") || viewId.contains("camera_shutter") || 
                    viewId.contains("story_compose") || contentDesc.contains("switch camera") || 
                    contentDesc.contains("take picture") || contentDesc.contains("record video") ||
                    viewId.contains("creation_") || viewId.contains("capture_button")) {
                    return true
                }

                // Check for direct messages
                if (viewId.contains("direct_thread_layout") || viewId.contains("message_list") || 
                    viewId.contains("chat_input") || viewId.contains("direct_edit_text") ||
                    viewId.contains("thread_list")) {
                    return true
                }
            }

            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (e: Exception) { null }
                if (child != null) {
                    val result = isSafeScreen(child, packageName, depth + 1, nodeCount)
                    try { child.recycle() } catch (e: Exception) {}
                    if (result) return true
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun checkNodeForShortsOrReels(node: android.view.accessibility.AccessibilityNodeInfo?, blockYT: Boolean, blockIG: Boolean, blockSC: Boolean, depth: Int, nodeCount: IntArray): Boolean {
        if (node == null || !node.isVisibleToUser) return false
        if (depth == 0) refreshExtraIds()
        if (depth > 40 || nodeCount[0] > 1000) return false // Max 40 depth, 1000 nodes
        nodeCount[0]++

        try {
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""

            if (viewId.isNotEmpty()) {
                // Ignore Memories and Camera screens so they are never blocked
                if (viewId.contains("memories") || viewId.contains("gallery") || viewId.contains("camera")) {
                    return false
                }
            }

            // Ignore bottom navigation bar elements so we don't block normal feeds accidentally
            val nodePkg = node.packageName?.toString()?.lowercase() ?: ""
            // View IDs the user added in Developer Settings always count, even if they contain a "nav-like" word.
            val extraYT = blockYT && nodePkg.contains("youtube") && DetectionRules.matchesExtra(viewId, extraIdsYT)
            val extraIG = blockIG && nodePkg.contains("instagram") && DetectionRules.matchesExtra(viewId, extraIdsIG)
            val extraSC = blockSC && nodePkg.contains("snapchat") && DetectionRules.matchesExtra(viewId, extraIdsSC)
            val isNavElement = !(extraYT || extraIG || extraSC) && DetectionRules.isNavElement(viewId)

            if (!isNavElement && viewId.isNotEmpty()) {
                // Filter YouTube Shorts player elements precisely
                if (blockYT && (extraYT || DetectionRules.isYouTubeShortsId(viewId))) {
                    if (isInsideYouTubeCreator(node)) return false
                    if (isNodeFullScreen(node)) return true
                }

                // Filter Instagram Reels elements precisely
                if (blockIG && (extraIG || DetectionRules.isInstagramReelsId(viewId))) {
                    if (isSafeInstagramContext(node)) return false
                    if (isNodeFullScreen(node)) return true
                }

                // Filter Snapchat Spotlight elements precisely
                if (blockSC && (extraSC || DetectionRules.isSnapchatSpotlightId(viewId))) {
                    if (isNodeFullScreen(node)) return true
                }
            }
            
            // Fallback contentDescription checks for obfuscated UI
            if (contentDesc.isNotEmpty() && !isNavElement) {
                val packageName = node.packageName?.toString()?.lowercase() ?: ""
                if (blockIG && packageName.contains("instagram") && (contentDesc.contains("reels") || contentDesc.contains("clips")) && !contentDesc.contains("tab") && !contentDesc.contains("button") && !contentDesc.contains("tray")) {
                    if (isSafeInstagramContext(node)) return false
                    if (isNodeFullScreen(node)) return true
                }
                if (blockSC && packageName.contains("snapchat") && contentDesc.contains("spotlight") && !contentDesc.contains("tab") && !contentDesc.contains("button")) {
                    if (isNodeFullScreen(node)) return true
                }
            }

            // Traverse hierarchy safely
            val childCount = node.childCount
            var foundShorts = false
            for (i in 0 until childCount) {
                val child = try {
                    node.getChild(i)
                } catch (e: Exception) {
                    null
                }
                if (child != null) {
                    val result = checkNodeForShortsOrReels(child, blockYT, blockIG, blockSC, depth + 1, nodeCount)
                    try {
                        child.recycle()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    if (result) {
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun isNodeFullScreen(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        
        try {
            val rect = android.graphics.Rect()
            node.getBoundsInScreen(rect)
            
            var containerHeight = android.content.res.Resources.getSystem().displayMetrics.heightPixels
            var containerWidth = android.content.res.Resources.getSystem().displayMetrics.widthPixels
            
            val window = node.window
            if (window != null) {
                val windowRect = android.graphics.Rect()
                window.getBoundsInScreen(windowRect)
                if (windowRect.height() > 0) {
                    containerHeight = windowRect.height()
                    containerWidth = windowRect.width()
                }
            }
            
            // A full-screen shorts/reels player will take up the vast majority of the screen/window.
            // We use 75% height and 75% width to safely distinguish from feed posts and carousels.
            // Feed carousels and 4:5 feed videos are typically < 70% height.
            // Full screen reels are typically > 90% height.
            return rect.height() > (containerHeight * 0.75) && rect.width() > (containerWidth * 0.75)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun isInsideYouTubeCreator(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        
        try {
            // Get the root node of the current window
            var root = node
            var depth = 0
            while (root?.parent != null && depth < 20) {
                val next = root.parent
                if (root != node) {
                    root.recycle()
                }
                root = next
                depth++
            }
            
            // Search the entire window for creation markers
            val isCreator = hasYouTubeCreatorMarkers(root, 0, IntArray(1) { 0 })
            if (root != node) root?.recycle()
            
            return isCreator
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun hasYouTubeCreatorMarkers(node: android.view.accessibility.AccessibilityNodeInfo?, depth: Int, nodeCount: IntArray): Boolean {
        if (node == null) return false
        if (depth > 40 || nodeCount[0] > 1000) return false
        nodeCount[0]++
        
        val text = node.text?.toString()?.lowercase() ?: ""
        val contentDesc = node.contentDescription?.toString()?.lowercase() ?: ""
        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        
        // Exact texts or unique identifiers for creation tools
        if (text == "add sound" || text == "next" || text == "text" || 
            text == "music" || text == "stickers" || text == "voiceover" || 
            text == "swipe up to edit" ||
            contentDesc == "add sound" || contentDesc == "voiceover" || contentDesc == "stickers" ||
            viewId.contains("gallery") || viewId.contains("camera") || 
            viewId.contains("editor") || viewId.contains("creation")) {
            return true
        }
        
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null }
            if (child != null) {
                val result = hasYouTubeCreatorMarkers(child, depth + 1, nodeCount)
                try { child.recycle() } catch (e: Exception) {}
                if (result) return true
            }
        }
        return false
    }

    private fun isSafeInstagramContext(node: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        
        try {
            var current = node
            var depth = 0
            
            while (current != null && depth < 20) {
                val className = current.className?.toString()?.lowercase() ?: ""
                val viewId = current.viewIdResourceName?.lowercase() ?: ""
                
                // 1. Direct Message Chat check (safe)
                if (viewId.contains("direct_thread") || viewId.contains("direct_edit_text") || 
                    viewId.contains("message_list") || className.contains("directthread") ||
                    viewId.contains("direct_reel_share")) {
                    if (current != node) current.recycle()
                    return true
                }
                
                // 2. Camera/Creation check (safe)
                if (className.contains("cameracaptureactivity") || 
                    className.contains("creationactivity") ||
                    viewId.contains("camera_shutter") || 
                    viewId.contains("capture_button") ||
                    viewId.contains("story_compose")) {
                    if (current != node) current.recycle()
                    return true
                }
                
                // 3. Search immediate children of ancestors for specific markers
                val parent = current.parent
                if (parent != null) {
                    for (i in 0 until parent.childCount) {
                        val sibling = try { parent.getChild(i) } catch (e: Exception) { null }
                        if (sibling != null) {
                            val text = sibling.text?.toString()?.lowercase() ?: ""
                            val contentDesc = sibling.contentDescription?.toString()?.lowercase() ?: ""
                            val sViewId = sibling.viewIdResourceName?.lowercase() ?: ""
                            
                            // Suggested Reels check
                            if (text.contains("suggested reels") || text.contains("suggested for you") ||
                                contentDesc.contains("suggested reels") || contentDesc.contains("suggested for you")) {
                                sibling.recycle()
                                parent.recycle()
                                if (current != node) current.recycle()
                                return true
                            }
                            
                            // Explicit Camera Shutter/Creation elements
                            if (sViewId.contains("camera_shutter") || sViewId.contains("capture_button") ||
                                sViewId.contains("story_compose") || 
                                (contentDesc == "take picture" && sViewId.contains("camera")) || 
                                (contentDesc == "record video" && sViewId.contains("camera"))) {
                                sibling.recycle()
                                parent.recycle()
                                if (current != node) current.recycle()
                                return true
                            }

                            // Explicit DM input
                            if (sViewId.contains("direct_edit_text") || sViewId.contains("chat_input") ||
                                sViewId.contains("message_input")) {
                                sibling.recycle()
                                parent.recycle()
                                if (current != node) current.recycle()
                                return true
                            }

                            sibling.recycle()
                        }
                    }
                }
                
                val next = parent
                if (current != node) {
                    current.recycle()
                }
                current = next
                depth++
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    private fun showFrictionOverlay() {
        if (isOverlayShowing) return
        
        if (!Settings.canDrawOverlays(this)) {
            // This runs on every blocked scroll event; show the hint at most once every 30 seconds.
            val now = System.currentTimeMillis()
            if (now - lastOverlayPermissionToastTime > 30_000L) {
                lastOverlayPermissionToastTime = now
                mainHandler.post {
                    Toast.makeText(this, "Shorts Blocker: Overlay Permission is required!", Toast.LENGTH_LONG).show()
                }
            }
            return
        }

        // Execute firmly on the UI Thread
        mainHandler.post {
            if (isOverlayShowing) return@post
            
            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_DIM_BEHIND,
                PixelFormat.TRANSLUCENT
            )
            layoutParams.dimAmount = 0.65f
            // Two text fields now: let the card shrink above the keyboard instead of hiding behind it.
            layoutParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE

            // Add Apple-style native blur support on Android 12 (API 31) and above
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                layoutParams.flags = layoutParams.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                layoutParams.blurBehindRadius = 60
            }

            try {
                val inflater = LayoutInflater.from(this)
                val innerView = inflater.inflate(R.layout.overlay_password, null)
                
                // Wrap in a custom container to reliably intercept the physical back button
                val container = object : android.widget.FrameLayout(this) {
                    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
                        if (event?.keyCode == KeyEvent.KEYCODE_BACK) {
                            if (event.action == KeyEvent.ACTION_UP) {
                                executeExitAndGoBack()
                            }
                            return true // Consume down and up events
                        }
                        return super.dispatchKeyEvent(event)
                    }
                }
                container.addView(innerView)
                overlayView = container

                val passwordInput = innerView.findViewById<EditText>(R.id.password_input)
                val reasonInput = innerView.findViewById<EditText>(R.id.reason_input)
                val bypassInfo = innerView.findViewById<TextView>(R.id.overlay_bypass_info)
                val unlockButton = innerView.findViewById<Button>(R.id.unlock_button)
                val exitButton = innerView.findViewById<Button>(R.id.exit_button)

                // --- Extra friction -------------------------------------------------------
                val bypassesToday = BypassLog.bypassesToday(sharedPreferences)
                val dailyLimit = BypassLog.dailyLimit(sharedPreferences)
                val limitReached = bypassesToday >= dailyLimit
                val nextGraceMs = BypassLog.graceMs(baseCooldownMs(), bypassesToday)
                val waitSeconds = BypassLog.unlockWaitSeconds(bypassesToday)
                val appLabel = appLabelFor(lastBlockedPackage)
                var unlockReady = false

                // 1. No pasting: the password must be typed by hand every time.
                //    Blocks the long-press menu, and any multi-character insert (paste, keyboard clipboard chip).
                passwordInput?.apply {
                    isLongClickable = false
                    val noActionMode = object : android.view.ActionMode.Callback {
                        override fun onCreateActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                        override fun onPrepareActionMode(mode: android.view.ActionMode?, menu: android.view.Menu?) = false
                        override fun onActionItemClicked(mode: android.view.ActionMode?, item: android.view.MenuItem?) = false
                        override fun onDestroyActionMode(mode: android.view.ActionMode?) {}
                    }
                    customSelectionActionModeCallback = noActionMode
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        customInsertionActionModeCallback = noActionMode
                    }
                    filters = arrayOf<android.text.InputFilter>(
                        android.text.InputFilter { source, _, _, _, _, _ ->
                            if (source.length > 1) {
                                Toast.makeText(this@ShortsBlockerService, "Pasting is disabled. Type it yourself.", Toast.LENGTH_SHORT).show()
                                ""
                            } else {
                                null
                            }
                        }
                    )
                }

                if (limitReached) {
                    // 4. Daily limit reached: no password, no reason, no unlock. Only Go Back is left.
                    reasonInput?.visibility = View.GONE
                    passwordInput?.visibility = View.GONE
                    unlockButton?.visibility = View.GONE
                    innerView.findViewById<TextView>(R.id.overlay_subtitle)?.text =
                        "You have used all $dailyLimit bypasses for today. The only way forward is back."
                    bypassInfo?.text = "Bypass limit reached: $bypassesToday/$dailyLimit today"
                } else {
                    bypassInfo?.text = "Bypass ${bypassesToday + 1} of $dailyLimit today" +
                        " • wait ${waitSeconds}s" +
                        " • then ${formatGrace(nextGraceMs)} of access"

                    // 2 + 3. The unlock button stays disabled while a countdown runs. The countdown grows
                    //        with every bypass of the day (15s, 30s, 60s, 120s).
                    var remaining = waitSeconds
                    unlockButton?.isEnabled = false
                    unlockButton?.alpha = 0.5f
                    unlockButton?.text = "WAIT ${remaining}s"
                    val tick = object : Runnable {
                        override fun run() {
                            remaining--
                            if (remaining <= 0) {
                                unlockReady = true
                                unlockButton?.isEnabled = true
                                unlockButton?.alpha = 1f
                                unlockButton?.text = "AUTHORIZE"
                                unlockCountdownRunnable = null
                            } else {
                                unlockButton?.text = "WAIT ${remaining}s"
                                mainHandler.postDelayed(this, 1000L)
                            }
                        }
                    }
                    cancelUnlockCountdown()
                    unlockCountdownRunnable = tick
                    mainHandler.postDelayed(tick, 1000L)
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                    (sharedPreferences?.getBoolean("material_you_dynamic", true) ?: true)
                ) {
                    try {
                        val cardContainer = innerView.findViewById<android.view.View>(R.id.overlay_card_container)
                        val titleView = innerView.findViewById<android.widget.TextView>(R.id.overlay_title)
                        val subtitleView = innerView.findViewById<android.widget.TextView>(R.id.overlay_subtitle)
                        val surfaceColor = getColor(android.R.color.system_neutral1_900)
                        val accentPrimary = getColor(android.R.color.system_accent1_200)
                        val onAccentPrimary = getColor(android.R.color.system_accent1_900)
                        val subtitleColor = getColor(android.R.color.system_neutral2_200)

                        cardContainer?.background?.mutate()?.setTint(surfaceColor)
                        titleView?.setTextColor(accentPrimary)
                        subtitleView?.setTextColor(subtitleColor)
                        unlockButton?.backgroundTintList = android.content.res.ColorStateList.valueOf(accentPrimary)
                        unlockButton?.setTextColor(onAccentPrimary)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                unlockButton?.setOnClickListener {
                    if (limitReached || !unlockReady) return@setOnClickListener

                    // 5. A short reason is required before the password is even checked.
                    val reasonText = reasonInput?.text?.toString() ?: ""
                    if (!BypassLog.isReasonValid(reasonText)) {
                        reasonInput?.error = "Write at least ${BypassLog.MIN_REASON_WORDS} words: why do you need this?"
                        return@setOnClickListener
                    }

                    val correctPassword = try {
                        sharedPreferences?.getString("master_password", "I will not waste my time") ?: "I will not waste my time"
                    } catch (e: Exception) {
                        "I will not waste my time" // Hard fallback
                    }
                    
                    val enteredPassword = passwordInput?.text.toString()

                    if (enteredPassword == correctPassword) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            unlockButton?.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                        } else {
                            unlockButton?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        }

                        lastGraceMs = nextGraceMs
                        swipeCount.set(0) // a fresh unlock gives a fresh swipe allowance
                        lastUnlockTime = System.currentTimeMillis()
                        sharedPreferences?.let { BypassLog.recordBypass(it, appLabel, reasonText) }
                        removeFrictionOverlay()
                    } else {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            unlockButton?.performHapticFeedback(android.view.HapticFeedbackConstants.REJECT)
                        }
                        passwordInput?.error = "Incorrect Password"
                    }
                }

                exitButton?.setOnClickListener {
                    executeExitAndGoBack()
                }

                overlayView?.alpha = 0f
                windowManager.addView(overlayView, layoutParams)
                overlayView?.animate()?.alpha(1f)?.setDuration(250)?.start()
                isOverlayShowing = true
                requestAudioFocusToPauseMedia()
                
                try {
                    val intent = Intent(this, PauseBackgroundActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    overlayView?.performHapticFeedback(android.view.HapticFeedbackConstants.REJECT)
                } else {
                    overlayView?.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                }
                
            } catch (e: Exception) {
                e.printStackTrace()
                isOverlayShowing = false
            }
        }
    }

    private fun getTargetAppRootNode(): AccessibilityNodeInfo? {
        try {
            val windowsList = windows
            for (window in windowsList) {
                if (window.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    val root = try { window.root } catch (e: Exception) { null }
                    if (root != null) {
                        val pkgName = root.packageName?.toString() ?: ""
                        if (pkgName.contains("youtube") || pkgName.contains("instagram") || pkgName.contains("snapchat")) {
                            return root
                        }
                        root.recycle()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return try { rootInActiveWindow } catch (e: Exception) { null }
    }

    private fun clickNodeByContentDescription(node: AccessibilityNodeInfo, keywords: List<String>): Boolean {
        val desc = node.contentDescription?.toString()
        val text = node.text?.toString()
        
        for (keyword in keywords) {
            val matchDesc = desc != null && (desc.equals(keyword, ignoreCase = true) || 
                desc.startsWith("$keyword,", ignoreCase = true) || 
                desc.contains(keyword, ignoreCase = true))
                
            val matchText = text != null && (text.equals(keyword, ignoreCase = true) || 
                text.contains(keyword, ignoreCase = true))

            if (matchDesc || matchText) {
                var clickableNode: AccessibilityNodeInfo? = node
                var depth = 0
                while (clickableNode != null && depth < 5) {
                    if (clickableNode.isClickable) {
                        val success = clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        if (success) return true
                    }
                    clickableNode = clickableNode.parent
                    depth++
                }
            }
        }
        
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            val clicked = clickNodeByContentDescription(child, keywords)
            try { child.recycle() } catch (e: Exception) {}
            if (clicked) return true
        }
        return false
    }

    private fun redirectToSafeFeed() {
        var isInsta = false
        var isSnapchat = false
        var targetPackage = "com.google.android.youtube"
        
        try {
            if (lastBlockedPackage.contains("instagram")) {
                isInsta = true
                targetPackage = lastBlockedPackage
            } else if (lastBlockedPackage.contains("snapchat")) {
                isSnapchat = true
                targetPackage = lastBlockedPackage
            } else if (lastBlockedPackage.contains("youtube")) {
                targetPackage = lastBlockedPackage
            } else {
                val root = getTargetAppRootNode()
                if (root != null) {
                    val pkgName = root.packageName?.toString() ?: ""
                    if (pkgName.contains("instagram")) {
                        isInsta = true
                        targetPackage = pkgName
                    } else if (pkgName.contains("snapchat")) {
                        isSnapchat = true
                        targetPackage = pkgName
                    } else if (pkgName.contains("youtube")) {
                        targetPackage = pkgName
                    }
                    root.recycle()
                }
            }
        } catch (e: Exception) {}

        try {
            if (isSnapchat) {
                // For Snapchat, the most reliable way to exit Spotlight is to just trigger the back button.
                // Spotlight is usually opened as a layer over the Camera or from Discover.
                val backSuccess = performGlobalAction(GLOBAL_ACTION_BACK)
                if (!backSuccess) {
                    var clickedChat = false
                    try {
                        val root = getTargetAppRootNode()
                        if (root != null) {
                            clickedChat = clickNodeByContentDescription(root, listOf("Chat", "Chats", "चैट", "Camera", "SnapMap"))
                            try { root.recycle() } catch (e: Exception) {}
                        }
                    } catch (e: Exception) {}
    
                    if (!clickedChat) {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    }
                }
                return
            }

            // For YouTube and Instagram: Pressing the Back button naturally closes the Shorts/Reels overlay 
            // and returns to the previous screen the user was on.
            val backSuccess = performGlobalAction(GLOBAL_ACTION_BACK)
            if (!backSuccess) {
                // If it fails, fallback
                val url = if (isInsta) "https://www.instagram.com/" else "https://www.youtube.com/"
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
                    setPackage(targetPackage)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
            }
        } catch (e: Exception) {
            // Hard fallback if everything fails
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    private fun stopPauseActivity() {
        try {
            sendBroadcast(Intent("com.example.FINISH_PAUSE_ACTIVITY").apply {
                setPackage(packageName)
            })
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun executeExitAndGoBack() {
        lastBackNavigationTime = System.currentTimeMillis()
        
        mainHandler.post {
            cancelUnlockCountdown()
            if (!isOverlayShowing || overlayView == null) {
                redirectToSafeFeed()
                return@post
            }
            try {
                windowManager.removeView(overlayView)
                abandonAudioFocusToResumeMedia()
                stopPauseActivity()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                overlayView = null
                isOverlayShowing = false
                
                // Now that the overlay is definitely removed from the WindowManager, 
                // the injected back action will reliably reach the underlying app instead of getting trapped by our overlay.
                mainHandler.postDelayed({
                    redirectToSafeFeed()
                }, 200)
            }
        }
    }

    private fun removeFrictionOverlay() {
        mainHandler.post {
            cancelUnlockCountdown()
            if (!isOverlayShowing || overlayView == null) return@post
            try {
                windowManager.removeView(overlayView)
                abandonAudioFocusToResumeMedia()
                stopPauseActivity()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                isOverlayShowing = false
                overlayView = null
            }
        }
    }

    override fun onInterrupt() {
        removeFrictionOverlay()
    }
}

