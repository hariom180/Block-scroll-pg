package com.secondmind.app

import android.app.Application
import com.secondmind.app.data.local.AppDatabase
import com.secondmind.app.data.local.AppPreferences
import com.secondmind.app.data.remote.GeminiResearchClient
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
    val aiSearch: AiSearchEngine = AiSearchEngine(
        client = geminiClient,
        settings = { preferences.settings.value },
        asksToday = { preferences.usage.value.asksToday() }
    )
    val searchImprover: SearchImprover = SearchImprover(
        client = geminiClient,
        dao = database.vaultDao(),
        settings = { preferences.settings.value }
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
