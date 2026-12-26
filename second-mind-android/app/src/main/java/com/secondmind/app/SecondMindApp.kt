package com.secondmind.app

import android.app.Application
import com.secondmind.app.data.local.AppDatabase
import com.secondmind.app.data.local.AppPreferences
import com.secondmind.app.data.media.AudioFetcher
import com.secondmind.app.data.media.YtDlpAudioFetcher
import com.secondmind.app.data.remote.BackupAiClient
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.remote.TavilyClient
import com.secondmind.app.data.search.LinkFinder
import com.secondmind.app.data.search.AiSearchEngine
import com.secondmind.app.data.search.SearchImprover
import com.secondmind.app.data.repository.VaultRepository
import com.secondmind.app.data.screenshot.ScreenshotWatcher

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val preferences: AppPreferences = AppPreferences(app)
    val geminiClient: GeminiResearchClient = GeminiResearchClient(
        onLog = preferences::addAiLog,
        onUsage = preferences::recordUsage,
        searchBlocked = preferences::isSearchBlocked
    )
    val audioFetcher: AudioFetcher = YtDlpAudioFetcher(app, onLog = preferences::addAiLog)
    val tavily: TavilyClient = TavilyClient(onLog = preferences::addAiLog)
    val backupAi: BackupAiClient = BackupAiClient(
        settings = { preferences.settings.value },
        onLog = preferences::addAiLog
    )
    val linkFinder: LinkFinder = LinkFinder(tavily) { preferences.settings.value }
    val aiSearch: AiSearchEngine = AiSearchEngine(
        client = geminiClient,
        settings = { preferences.settings.value },
        asksToday = { preferences.usage.value.asksToday() },
        backup = backupAi
    )
    val searchImprover: SearchImprover = SearchImprover(
        client = geminiClient,
        dao = database.vaultDao(),
        settings = { preferences.settings.value },
        backup = backupAi
    )
    val repository: VaultRepository = VaultRepository(app, database.vaultDao(), preferences)
}

class SecondMindApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Wait for the next screenshot again after a restart or an update.
        if (container.preferences.settings.value.screenshotPrompt && ScreenshotWatcher.hasAccess(this)) {
            ScreenshotWatcher.schedule(this)
        }
    }
}
