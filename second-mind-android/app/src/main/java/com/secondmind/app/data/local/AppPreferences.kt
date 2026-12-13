package com.secondmind.app.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemePreference { OLED_DARK, CHALK_LIGHT, SYSTEM }
enum class LayoutPreference { RICH_LIST, GRID_2COL }

data class UserSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val theme: ThemePreference = ThemePreference.OLED_DARK,
    val defaultLayout: LayoutPreference = LayoutPreference.RICH_LIST,
    val autoSaveCountdown: Boolean = true,
    val recentSearches: List<String> = listOf("whoosh sfx", "jaipur cafe", "lens formula", "kling")
)

class AppPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("second_mind_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun load(): UserSettings {
        val themeName = prefs.getString("theme", ThemePreference.OLED_DARK.name) ?: ThemePreference.OLED_DARK.name
        val layoutName = prefs.getString("layout", LayoutPreference.RICH_LIST.name) ?: LayoutPreference.RICH_LIST.name
        val searchesRaw = prefs.getString("recent_searches", null)
        val searches = if (searchesRaw.isNullOrBlank()) {
            listOf("whoosh sfx", "jaipur cafe", "lens formula", "kling")
        } else {
            searchesRaw.split("||").filter { it.isNotBlank() }
        }
        return UserSettings(
            geminiApiKey = prefs.getString("gemini_api_key", "") ?: "",
            geminiModel = prefs.getString("gemini_model", "gemini-2.5-flash") ?: "gemini-2.5-flash",
            theme = runCatching { ThemePreference.valueOf(themeName) }.getOrDefault(ThemePreference.OLED_DARK),
            defaultLayout = runCatching { LayoutPreference.valueOf(layoutName) }.getOrDefault(LayoutPreference.RICH_LIST),
            autoSaveCountdown = prefs.getBoolean("auto_save_countdown", true),
            recentSearches = searches
        )
    }

    fun setGeminiApiKey(key: String) {
        val cleaned = key.trim()
        prefs.edit().putString("gemini_api_key", cleaned).apply()
        _settings.value = _settings.value.copy(geminiApiKey = cleaned)
    }

    fun setGeminiModel(model: String) {
        prefs.edit().putString("gemini_model", model).apply()
        _settings.value = _settings.value.copy(geminiModel = model)
    }

    fun setTheme(theme: ThemePreference) {
        prefs.edit().putString("theme", theme.name).apply()
        _settings.value = _settings.value.copy(theme = theme)
    }

    fun setDefaultLayout(layout: LayoutPreference) {
        prefs.edit().putString("layout", layout.name).apply()
        _settings.value = _settings.value.copy(defaultLayout = layout)
    }

    fun setAutoSaveCountdown(enabled: Boolean) {
        prefs.edit().putBoolean("auto_save_countdown", enabled).apply()
        _settings.value = _settings.value.copy(autoSaveCountdown = enabled)
    }

    fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val updated = (listOf(q) + _settings.value.recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(6)
        prefs.edit().putString("recent_searches", updated.joinToString("||")).apply()
        _settings.value = _settings.value.copy(recentSearches = updated)
    }

    fun isSeeded(): Boolean = prefs.getBoolean("demo_seeded_v1", false)
    fun markSeeded() = prefs.edit().putBoolean("demo_seeded_v1", true).apply()
}
