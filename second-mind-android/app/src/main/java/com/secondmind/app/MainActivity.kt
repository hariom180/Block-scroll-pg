package com.secondmind.app

import android.Manifest
import com.secondmind.app.data.media.YtDlpAudioFetcher
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.secondmind.app.ui.theme.LocalVaultColors
import com.secondmind.app.ui.components.Motion
import com.secondmind.app.data.local.VaultItemWithLinks
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.secondmind.app.data.local.LayoutPreference
import com.secondmind.app.data.local.ThemePreference
import com.secondmind.app.data.screenshot.ScreenshotWatcher
import com.secondmind.app.share.CompoundCaptureSheet
import com.secondmind.app.ui.components.BottomNavBar
import com.secondmind.app.ui.detail.CardDetailScreen
import com.secondmind.app.ui.search.SearchScreen
import com.secondmind.app.ui.settings.PlaylistScreen
import com.secondmind.app.ui.settings.SettingsScreen
import com.secondmind.app.data.media.PlaylistJobState
import com.secondmind.app.data.media.PlaylistPhase
import com.secondmind.app.data.worker.PlaylistDownloadWorker
import com.secondmind.app.ui.theme.SecondMindTheme
import com.secondmind.app.ui.search.SearchRequest
import android.content.Intent
import com.secondmind.app.ui.vault.VaultScreen
import com.secondmind.app.ui.library.LibraryScreen
import com.secondmind.app.ui.library.MediaSheetHost
import com.secondmind.app.data.art.LinkArt
import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.art.MediaShelf
import com.secondmind.app.data.movies.MovieShelf
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.search.LinkTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** A command from outside the app (launcher shortcut, assistant, another app) waiting to be shown. */
    private val pendingLink = mutableStateOf<DeepLink?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readDeepLink(intent)
    }

    /** snag://ask?q=…  snag://search?q=…  snag://save */
    private fun readDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || uri.scheme != "snag") return
        val action = uri.host.orEmpty()
        if (action != "ask" && action != "search" && action != "save") return
        val text = (uri.getQueryParameter("q") ?: uri.getQueryParameter("text")).orEmpty()
        pendingLink.value = DeepLink(System.nanoTime(), action, text.take(500))
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** The reel progress notification only shows if this is allowed (Android 13+). Asked once, never nagged. */
    private fun askForNotificationsOnce(listening: Boolean) {
        if (!listening || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val once = getSharedPreferences("snag_once", MODE_PRIVATE)
        if (once.getBoolean("asked_notifications", false)) return
        once.edit().putBoolean("asked_notifications", true).apply()
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readDeepLink(intent)

        val app = application as SecondMindApp
        val repo = app.container.repository
        val prefs = app.container.preferences
        val gemini = app.container.geminiClient
        askForNotificationsOnce(YtDlpAudioFetcher.AVAILABLE && prefs.settings.value.reelAudio)

        setContent {
            val settings by prefs.settings.collectAsState()
            val items by repo.observeAllItems().collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var selectedTab by remember { mutableIntStateOf(0) }
            var openedCardId by remember { mutableStateOf<String?>(null) }
            var showQuickAddSheet by remember { mutableStateOf(false) }
            var searchRequest by remember { mutableStateOf<SearchRequest?>(null) }
            var settingsOpen by remember { mutableStateOf(false) }
            // The playlist page opens from Settings and sits in Settings' place.
            var playlistOpen by remember { mutableStateOf(false) }
            // Home and Library hide the bottom bar while the list is being scrolled down.
            var dockScrolledAway by remember { mutableStateOf(false) }
            var libraryKind by remember { mutableStateOf(MediaKind.MOVIE) }
            var selectedMediaId by remember { mutableStateOf<String?>(null) }
            var fetchingPictures by remember { mutableStateOf(false) }
            var pictureRetry by remember { mutableIntStateOf(0) }
            val movieInfo by prefs.movieInfo.collectAsState()
            val artCache by prefs.artCache.collectAsState()
            val movies = remember(items, movieInfo) { MovieShelf.build(items, movieInfo) }
            val media = remember(items, movieInfo, artCache) { MediaShelf.build(items, movieInfo, artCache) }
            val selectedMedia = media.firstOrNull { it.id == selectedMediaId }

            // Pictures: each film (IMDb, Wikipedia, Apple), song (Apple cover + YouTube video) and app (Play Store icon)
            // is looked up once and remembered on the phone.
            val movieKeys = movies.map { it.key }
            val artRequests = remember(items) { LinkArt.requests(items) }
            LaunchedEffect(movieKeys, artRequests.map { it.key }, pictureRetry) {
                val now = System.currentTimeMillis()
                val filmsTodo = movies.filter { m -> prefs.movieInfo.value[m.key]?.isStale(now) != false }
                val artTodo = artRequests.filter { r -> prefs.artCache.value[r.key]?.isStale(now) != false }
                if (filmsTodo.isEmpty() && artTodo.isEmpty()) return@LaunchedEffect
                fetchingPictures = true
                withContext(Dispatchers.IO) {
                    runCatching { app.container.posters.ensure(MovieShelf.requests(filmsTodo)) }
                    runCatching { app.container.art.ensure(artTodo) }
                }
                fetchingPictures = false
            }

            // Saves made before films had their own pages: send their film links to the film's page, once.
            val needFixing = items.filter { w ->
                w.item.status == ItemStatus.READY &&
                    w.links.any { LinkTypes.of(it, w.item.category) == "MOVIE" && !LinkTypes.isTrustedMoviePage(it.url) }
            }
            LaunchedEffect(needFixing.map { it.item.id }) {
                if (needFixing.isEmpty()) return@LaunchedEffect
                withContext(Dispatchers.IO) {
                    for (w in needFixing) {
                        runCatching {
                            val fixed = app.container.linkFinder.repairMovieLinks(w.links, w.item.category)
                            if (fixed != w.links) repo.replaceItemAndLinks(w.item, fixed)
                        }
                    }
                }
            }

            // Saves made before songs had a YouTube video: send their song links to the video, once.
            val songsToFix = items.filter { w ->
                w.item.status == ItemStatus.READY &&
                    w.links.any { LinkTypes.of(it, w.item.category) == "SONG" && !LinkTypes.isYoutubeVideo(it.url) }
            }
            LaunchedEffect(songsToFix.map { it.item.id }) {
                if (songsToFix.isEmpty()) return@LaunchedEffect
                withContext(Dispatchers.IO) {
                    for (w in songsToFix) {
                        runCatching {
                            val fixed = app.container.linkFinder.repairSongLinks(w.links, w.item.category)
                            if (fixed != w.links) repo.replaceItemAndLinks(w.item, fixed)
                        }
                    }
                }
            }

            val link by pendingLink
            LaunchedEffect(link) {
                val l = link ?: return@LaunchedEffect
                openedCardId = null
                settingsOpen = false
                selectedMediaId = null
                if (l.action == "save") {
                    showQuickAddSheet = true
                } else {
                    selectedTab = 1
                    searchRequest = SearchRequest(l.id, l.text, l.action == "ask")
                }
                pendingLink.value = null
            }

            val aiLog by prefs.aiLog.collectAsState()
            val usage by prefs.usage.collectAsState()

            // Status and navigation bar colours follow the app's theme, not just the phone's.
            val useDark = when (settings.theme) {
                ThemePreference.OLED_DARK -> true
                ThemePreference.CHALK_LIGHT -> false
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(useDark) {
                val clear = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear),
                    navigationBarStyle = if (useDark) SystemBarStyle.dark(0xF209090D.toInt())
                    else SystemBarStyle.light(0xF2F6F5F0.toInt(), 0xF2F6F5F0.toInt())
                )
            }

            LaunchedEffect(settingsOpen) { if (!settingsOpen) playlistOpen = false }

            BackHandler(enabled = showQuickAddSheet || selectedMediaId != null || openedCardId != null || settingsOpen) {
                if (showQuickAddSheet) showQuickAddSheet = false
                else if (selectedMediaId != null) selectedMediaId = null
                else if (openedCardId != null) openedCardId = null
                else if (playlistOpen) playlistOpen = false
                else if (settingsOpen) settingsOpen = false
            }

            SecondMindTheme(themePreference = settings.theme) {
                val saveableStateHolder = rememberSaveableStateHolder()
                // Keeps the opened card's data around while its screen animates away (e.g. right after delete).
                val lastDetail = remember { arrayOfNulls<VaultItemWithLinks>(1) }
                openedCardId?.let { id ->
                    items.firstOrNull { it.item.id == id }?.let { lastDetail[0] = it }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LocalVaultColors.current.canvas)
                ) {
                    // Every screen change (tab to tab, opening / closing a card) is animated.
                    AnimatedContent(
                        targetState = Dest(selectedTab, openedCardId, settingsOpen),
                        modifier = Modifier.fillMaxSize(),
                        contentKey = { it.key },
                        transitionSpec = {
                            // Screens stack: a tab, then Settings, then an opened card.
                            val opening = targetState.depth > initialState.depth
                            val closing = targetState.depth < initialState.depth
                            when {
                                // Card opens: rises up over the list while the list steps back.
                                opening -> ContentTransform(
                                    targetContentEnter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it / 10 } +
                                        fadeIn(tween(Motion.Medium, easing = Motion.Emphasized)) +
                                        scaleIn(tween(Motion.Long, easing = Motion.Emphasized), initialScale = 0.94f),
                                    initialContentExit = fadeOut(tween(Motion.Medium)) +
                                        scaleOut(tween(Motion.Long, easing = Motion.Emphasized), targetScale = 0.96f),
                                    targetContentZIndex = 1f,
                                    sizeTransform = null
                                )
                                // Card closes: sinks away while the list comes forward again.
                                closing -> ContentTransform(
                                    targetContentEnter = fadeIn(tween(Motion.Long, delayMillis = 40)) +
                                        scaleIn(tween(Motion.Long, easing = Motion.Emphasized), initialScale = 0.96f),
                                    initialContentExit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it / 10 } +
                                        fadeOut(tween(Motion.Medium)) +
                                        scaleOut(tween(Motion.Medium), targetScale = 0.94f),
                                    targetContentZIndex = 0f,
                                    sizeTransform = null
                                )
                                // Tab to tab: slides sideways in the direction of the tab you tapped.
                                else -> {
                                    val dir = if (targetState.tab >= initialState.tab) 1 else -1
                                    ContentTransform(
                                        targetContentEnter = slideInHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { dir * it / 6 } +
                                            fadeIn(tween(Motion.Medium, delayMillis = 40, easing = Motion.Standard)),
                                        initialContentExit = slideOutHorizontally(tween(Motion.Medium, easing = Motion.Emphasized)) { -dir * it / 6 } +
                                            fadeOut(tween(Motion.Quick, easing = Motion.Standard)),
                                        sizeTransform = null
                                    )
                                }
                            }
                        },
                        label = "screens"
                    ) { dest ->
                        // Scroll positions etc. survive while a screen is off-stage.
                        saveableStateHolder.SaveableStateProvider(dest.key) {
                            if (dest.detailId != null) {
                                val wrapper = items.firstOrNull { it.item.id == dest.detailId }
                                    ?: lastDetail[0]?.takeIf { it.item.id == dest.detailId }
                                if (wrapper != null) {
                                    CardDetailScreen(
                                        wrapper = wrapper,
                                        movieInfo = movieInfo,
                                        artCache = artCache,
                                        onBack = { openedCardId = null },
                                        onTogglePin = {
                                            scope.launch { repo.togglePin(wrapper.item.id, wrapper.item.isPinned) }
                                        },
                                        onDelete = {
                                            val delId = wrapper.item.id
                                            openedCardId = null
                                            scope.launch { repo.deleteItem(delId) }
                                        },
                                        onReResearch = { newGuidance, newSummary, newScreenshot ->
                                            scope.launch {
                                                repo.updateContextAndReResearch(wrapper.item.id, newGuidance, newSummary, newScreenshot)
                                                Toast.makeText(this@MainActivity, "Re-researching with Gemini...", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onRetry = { scope.launch { repo.retry(wrapper.item.id) } }
                                    )
                                }
                            } else if (dest.settings && playlistOpen) {
                                PlaylistScreen(
                                    available = YtDlpAudioFetcher.AVAILABLE,
                                    jobs = app.container.playlistJobs.state,
                                    onCheck = { listId -> withContext(Dispatchers.IO) { app.container.playlists.loadInfo(listId) } },
                                    onStart = { found, format ->
                                        app.container.playlistJobs.keepPreview(found)
                                        app.container.playlistJobs.set(PlaylistJobState(phase = PlaylistPhase.LOADING, format = format))
                                        PlaylistDownloadWorker.enqueue(applicationContext, found.id, format)
                                    },
                                    onStop = { PlaylistDownloadWorker.cancel(applicationContext) },
                                    onBack = { playlistOpen = false }
                                )
                            } else if (dest.settings) {
                                SettingsScreen(
                                    settings = settings,
                                    onSaveApiKey = {
                                        prefs.setGeminiApiKey(it)
                                        scope.launch { repo.retryWaiting() }
                                    },
                                    onTestApiKey = { key, model -> gemini.testApiKey(key, model) },
                                    onSelectModel = { prefs.setGeminiModel(it) },
                                    onSetCustomModel = { prefs.setCustomModel(it) },
                                    onToggleReelAudio = { prefs.setReelAudio(it) },
                                    onUpdateYtDlp = { app.container.audioFetcher.update() },
                                    onSaveTavily = { prefs.setTavilyApiKey(it) },
                                    onTestTavily = { key -> app.container.tavily.test(key) },
                                    onSaveBackup = { id, token -> prefs.setBackupAi(id, token) },
                                    onTestBackup = { id, token -> app.container.backupAi.test(id, token) },
                                    onToggleBackupFirst = { prefs.setBackupFirst(it) },
                                    onSelectTheme = { prefs.setTheme(it) },
                                    onSelectLayout = { prefs.setDefaultLayout(it) },
                                    onSelectAskLimit = { prefs.setAiAskLimit(it) },
                                    onToggleAutoSave = { prefs.setAutoSaveCountdown(it) },
                                    onToggleScreenshotPrompt = { on ->
                                        prefs.setScreenshotPrompt(on)
                                        if (on) ScreenshotWatcher.schedule(applicationContext) else ScreenshotWatcher.cancel(applicationContext)
                                    },
                                    onExportJson = { repo.exportVaultJson(items) },
                                    onImportJson = { raw -> repo.importVaultJson(raw) },
                                    onExportKeys = {
                                        val keys = com.secondmind.app.data.local.KeysBackup.fromSettings(prefs.settings.value)
                                        if (keys.isEmpty) null else com.secondmind.app.data.local.KeysBackup.toJson(keys)
                                    },
                                    onImportKeys = { raw ->
                                        com.secondmind.app.data.local.KeysBackup.parse(raw).map { keys ->
                                            val count = prefs.restoreKeys(keys)
                                            if (keys.gemini.isNotBlank()) scope.launch { repo.retryWaiting() }
                                            count
                                        }
                                    },
                                    onOpenPlaylist = { playlistOpen = true },
                                    onClearAll = { scope.launch { repo.clearAll(); prefs.clearMovieInfo(); prefs.clearArt() } },
                                    savesWithoutSearchWords = app.container.searchImprover.pending(items).size,
                                    onImproveSearch = { progress -> app.container.searchImprover.run(items, progress) },
                                    aiLog = aiLog,
                                    usage = usage,
                                    onBack = { settingsOpen = false }
                                )
                            } else {
                                when (dest.tab) {
                                    0 -> VaultScreen(
                                        items = items,
                                        layout = settings.defaultLayout,
                                        onToggleLayout = {
                                            val next = if (settings.defaultLayout == LayoutPreference.RICH_LIST) {
                                                LayoutPreference.GRID_2COL
                                            } else LayoutPreference.RICH_LIST
                                            prefs.setDefaultLayout(next)
                                        },
                                        onToggleTheme = {
                                            val next = if (settings.theme == ThemePreference.CHALK_LIGHT) {
                                                ThemePreference.OLED_DARK
                                            } else ThemePreference.CHALK_LIGHT
                                            prefs.setTheme(next)
                                        },
                                        onOpenDetail = { openedCardId = it },
                                        onTogglePin = { id, pinned -> scope.launch { repo.togglePin(id, pinned) } },
                                        onOpenSettings = { settingsOpen = true },
                                        onQuickAdd = { showQuickAddSheet = true },
                                        media = media,
                                        movieInfo = movieInfo,
                                        artCache = artCache,
                                        onOpenSearch = { selectedTab = 1 },
                                        onOpenMedia = { selectedMediaId = it },
                                        onOpenLibrary = { kind -> libraryKind = kind; selectedTab = 2 },
                                        onChromeVisible = { dockScrolledAway = !it }
                                    )
                                    1 -> SearchScreen(
                                        allItems = items,
                                        recentSearches = settings.recentSearches,
                                        onRecordSearch = { prefs.addRecentSearch(it) },
                                        onRemoveRecent = { prefs.removeRecentSearch(it) },
                                        onOpenDetail = { openedCardId = it },
                                        onTogglePin = { id, pinned -> scope.launch { repo.togglePin(id, pinned) } },
                                        onOpenSettings = { settingsOpen = true },
                                        hasApiKey = settings.geminiApiKey.isNotBlank() || (settings.backupAccountId.isNotBlank() && settings.backupApiToken.isNotBlank()),
                                        askLimit = settings.aiAskLimit,
                                        asksToday = usage.asksToday(),
                                        onAskAi = { question, fresh -> app.container.aiSearch.ask(question, items, fresh) },
                                        hasTavilyKey = settings.tavilyApiKey.isNotBlank(),
                                        onWebSearch = { q ->
                                            runCatching {
                                                app.container.tavily.search(prefs.settings.value.tavilyApiKey, q, maxResults = 5)
                                            }
                                        },
                                        request = searchRequest,
                                        onRequestConsumed = { searchRequest = null }
                                    )
                                    else -> LibraryScreen(
                                        media = media,
                                        kind = libraryKind,
                                        onKind = { libraryKind = it },
                                        fetching = fetchingPictures,
                                        onRefresh = {
                                            // Forget the "nothing found" answers (found pictures stay) and look again.
                                            prefs.clearMovieInfoWithoutPoster()
                                            prefs.clearArtWithoutPicture()
                                            pictureRetry++
                                        },
                                        onSelect = { selectedMediaId = it },
                                        onChromeVisible = { dockScrolledAway = !it }
                                    )
                                }
                            }
                        }
                    }

                    // The dock slides away when a card is open and back when you return.
                    AnimatedVisibility(
                        visible = openedCardId == null && !settingsOpen && !dockScrolledAway,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it } +
                            fadeIn(tween(Motion.Medium)),
                        exit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it } +
                            fadeOut(tween(Motion.Quick))
                    ) {
                        BottomNavBar(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            showFab = selectedTab == 0,
                            onFabClick = { showQuickAddSheet = true }
                        )
                    }

                    // The sheet for a film, song, app or project tapped on Home or in the Library.
                    MediaSheetHost(
                        entry = selectedMedia,
                        onDismiss = { selectedMediaId = null },
                        onOpenSave = { id -> selectedMediaId = null; openedCardId = id },
                        onTogglePin = { id, pinned -> scope.launch { repo.togglePin(id, pinned) } }
                    )

                    // In-App Quick Add Compound Sheet: dimmed backdrop fades, sheet slides up.
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        AnimatedVisibility(
                            visible = showQuickAddSheet,
                            enter = fadeIn(tween(Motion.Medium)),
                            exit = fadeOut(tween(Motion.Short))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { showQuickAddSheet = false }
                            )
                        }
                        AnimatedVisibility(
                            visible = showQuickAddSheet,
                            enter = slideInVertically(tween(Motion.Long, easing = Motion.Emphasized)) { it },
                            exit = slideOutVertically(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) { it }
                        ) {
                            Box(
                                modifier = Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { /* consume inside sheet */ }
                            ) {
                                CompoundCaptureSheet(
                                    isShareOverlay = false,
                                    enableYoutubeAutoCountdown = false,
                                    onDismiss = { showQuickAddSheet = false },
                                    onSave = { url, summary, guidance, imgUri ->
                                        showQuickAddSheet = false
                                        scope.launch {
                                            repo.saveCompoundCapture(url, summary, guidance, imgUri)
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Saved — AI researching direct link...",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** An outside command: [action] is ask, search or save. */
private data class DeepLink(val id: Long, val action: String, val text: String)

/** Where the user is: a tab, Settings opened over a tab, or a card opened on top. */
private data class Dest(val tab: Int, val detailId: String?, val settings: Boolean = false) {
    val key: String get() = detailId?.let { "detail:$it" } ?: if (settings) "settings" else "tab:$tab"

    /** How far in the screen is: 0 a tab, 1 Settings, 2 an opened card. */
    val depth: Int get() = if (detailId != null) 2 else if (settings) 1 else 0
}
