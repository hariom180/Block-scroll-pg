package com.secondmind.app

import android.os.Bundle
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
import com.secondmind.app.share.CompoundCaptureSheet
import com.secondmind.app.ui.components.FloatingGlassDock
import com.secondmind.app.ui.detail.CardDetailScreen
import com.secondmind.app.ui.search.SearchScreen
import com.secondmind.app.ui.settings.SettingsScreen
import com.secondmind.app.ui.theme.SecondMindTheme
import com.secondmind.app.ui.vault.VaultScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as SecondMindApp
        val repo = app.container.repository
        val prefs = app.container.preferences
        val gemini = app.container.geminiClient

        setContent {
            val settings by prefs.settings.collectAsState()
            val items by repo.observeAllItems().collectAsState(initial = emptyList())
            val scope = rememberCoroutineScope()

            var selectedTab by remember { mutableIntStateOf(0) }
            var openedCardId by remember { mutableStateOf<String?>(null) }
            var showQuickAddSheet by remember { mutableStateOf(false) }

            val aiLog by prefs.aiLog.collectAsState()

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

            BackHandler(enabled = showQuickAddSheet || openedCardId != null) {
                if (showQuickAddSheet) showQuickAddSheet = false
                else if (openedCardId != null) openedCardId = null
            }

            SecondMindTheme(themePreference = settings.theme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val activeDetail = openedCardId?.let { id -> items.firstOrNull { it.item.id == id } }

                    if (activeDetail != null) {
                        CardDetailScreen(
                            wrapper = activeDetail,
                            onBack = { openedCardId = null },
                            onTogglePin = {
                                scope.launch { repo.togglePin(activeDetail.item.id, activeDetail.item.isPinned) }
                            },
                            onDelete = {
                                val delId = activeDetail.item.id
                                openedCardId = null
                                scope.launch { repo.deleteItem(delId) }
                            },
                            onReResearch = { newGuidance, newSummary, newScreenshot ->
                                scope.launch {
                                    repo.updateContextAndReResearch(activeDetail.item.id, newGuidance, newSummary, newScreenshot)
                                    Toast.makeText(this@MainActivity, "Re-researching with Gemini...", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onRetry = { scope.launch { repo.retry(activeDetail.item.id) } }
                        )
                    } else {
                        when (selectedTab) {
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
                                onOpenSettings = { selectedTab = 2 },
                                onQuickAdd = { showQuickAddSheet = true }
                            )
                            1 -> SearchScreen(
                                allItems = items,
                                recentSearches = settings.recentSearches,
                                onRecordSearch = { prefs.addRecentSearch(it) },
                                onOpenDetail = { openedCardId = it },
                                onTogglePin = { id, pinned -> scope.launch { repo.togglePin(id, pinned) } },
                                onOpenSettings = { selectedTab = 2 }
                            )
                            2 -> SettingsScreen(
                                settings = settings,
                                onSaveApiKey = {
                                    prefs.setGeminiApiKey(it)
                                    scope.launch { repo.retryWaiting() }
                                },
                                onTestApiKey = { key, model -> gemini.testApiKey(key, model) },
                                onSelectModel = { prefs.setGeminiModel(it) },
                                onSelectTheme = { prefs.setTheme(it) },
                                onSelectLayout = { prefs.setDefaultLayout(it) },
                                onToggleAutoSave = { prefs.setAutoSaveCountdown(it) },
                                onExportJson = { repo.exportVaultJson(items) },
                                onClearAll = { scope.launch { repo.clearAll() } },
                                aiLog = aiLog
                            )
                        }

                        FloatingGlassDock(
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            showFab = selectedTab == 0,
                            onFabClick = { showQuickAddSheet = true },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    // In-App Quick Add Compound Sheet
                    if (showQuickAddSheet) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { showQuickAddSheet = false },
                            contentAlignment = Alignment.BottomCenter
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
