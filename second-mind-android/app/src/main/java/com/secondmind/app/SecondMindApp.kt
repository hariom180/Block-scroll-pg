package com.secondmind.app

import android.app.Application
import com.secondmind.app.data.local.AppDatabase
import com.secondmind.app.data.local.AppPreferences
import com.secondmind.app.data.remote.GeminiResearchClient
import com.secondmind.app.data.repository.VaultRepository

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val preferences: AppPreferences = AppPreferences(app)
    val geminiClient: GeminiResearchClient = GeminiResearchClient(onLog = preferences::addAiLog)
    val repository: VaultRepository = VaultRepository(app, database.vaultDao(), preferences)
}

class SecondMindApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
