package com.secondmind.app.data.local

import android.content.Context
import com.secondmind.app.data.art.ArtEntry
import com.secondmind.app.data.art.ArtStore
import com.secondmind.app.data.movies.MovieInfo
import com.secondmind.app.data.movies.MovieInfoStore
import com.secondmind.app.data.remote.GeminiModels
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemePreference { OLED_DARK, CHALK_LIGHT, SYSTEM }
enum class LayoutPreference { RICH_LIST, GRID_2COL }

data class UserSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-3.5-flash-lite",
    val theme: ThemePreference = ThemePreference.OLED_DARK,
    val defaultLayout: LayoutPreference = LayoutPreference.RICH_LIST,
    val autoSaveCountdown: Boolean = true,
    /** Show a "Save to Snag" notification right after a screenshot is taken. Off until the person asks for it. */
    val screenshotPrompt: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    /** Most AI-mode questions Snag will send to Gemini per day (a guard for the free quota). */
    val aiAskLimit: Int = 20,
    /** Tavily web search key. Blank = no web search, links stay plain search links. */
    val tavilyApiKey: String = "",
    /** Cloudflare Workers AI account and token for the backup AI. */
    val backupAccountId: String = "",
    val backupApiToken: String = "",
    /** Ask the backup AI before Gemini (keeps Gemini's free limit for videos and pictures). */
    val backupFirst: Boolean = false,
    /** A model name typed by hand. Blank = use the one picked in the list. [geminiModel] already holds the effective name. */
    val customModel: String = "",
    /** Download the sound of Instagram, Facebook and X videos (with yt-dlp) so Gemini can listen to it. */
    val reelAudio: Boolean = true,
    /** Keep the sound of a reel in the Music folder after Gemini has listened to it (it is deleted otherwise). */
    val keepReelSound: Boolean = false
)

class AppPreferences(context: Context) : MovieInfoStore, ArtStore {
    private val prefs = context.applicationContext.getSharedPreferences("second_mind_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<UserSettings> = _settings.asStateFlow()

    private fun load(): UserSettings {
        val themeName = prefs.getString("theme", ThemePreference.OLED_DARK.name) ?: ThemePreference.OLED_DARK.name
        val layoutName = prefs.getString("layout", LayoutPreference.RICH_LIST.name) ?: LayoutPreference.RICH_LIST.name
        val searchesRaw = prefs.getString("recent_searches", null)
        val searches = searchesRaw.orEmpty().split("||").filter { it.isNotBlank() }
        return UserSettings(
            geminiApiKey = prefs.getString("gemini_api_key", "") ?: "",
            // Older builds saved 2.5 model names, which new keys can no longer use.
            geminiModel = prefs.getString("custom_model", "").orEmpty().takeIf { GeminiModels.isValidName(it) }
                ?: prefs.getString("gemini_model", null)?.takeIf { it in GeminiModels.supported } ?: GeminiModels.FAST,
            customModel = prefs.getString("custom_model", "").orEmpty().takeIf { GeminiModels.isValidName(it) }.orEmpty(),
            tavilyApiKey = prefs.getString("tavily_api_key", "") ?: "",
            backupAccountId = prefs.getString("backup_account_id", "") ?: "",
            backupApiToken = prefs.getString("backup_api_token", "") ?: "",
            backupFirst = prefs.getBoolean("backup_first", false),
            reelAudio = prefs.getBoolean("reel_audio", true),
            keepReelSound = prefs.getBoolean("keep_reel_sound", false),
            theme = runCatching { ThemePreference.valueOf(themeName) }.getOrDefault(ThemePreference.OLED_DARK),
            defaultLayout = runCatching { LayoutPreference.valueOf(layoutName) }.getOrDefault(LayoutPreference.RICH_LIST),
            autoSaveCountdown = prefs.getBoolean("auto_save_countdown", true),
            screenshotPrompt = prefs.getBoolean("screenshot_prompt", false),
            recentSearches = searches,
            aiAskLimit = prefs.getInt("ai_ask_limit", 20).coerceIn(1, 200)
        )
    }

    fun setGeminiApiKey(key: String) {
        val cleaned = key.trim()
        val changed = cleaned != _settings.value.geminiApiKey
        prefs.edit().putString("gemini_api_key", cleaned).apply()
        _settings.value = _settings.value.copy(geminiApiKey = cleaned)
        if (changed) clearSearchBlock()
    }

    /** Picking from the list also drops a hand-typed name. */
    fun setGeminiModel(model: String) {
        val changed = model != _settings.value.geminiModel
        prefs.edit().putString("gemini_model", model).putString("custom_model", "").apply()
        _settings.value = _settings.value.copy(geminiModel = model, customModel = "")
        if (changed) clearSearchBlock()
    }

    /** A model name typed by hand (Google adds models often). Blank goes back to the list's choice. */
    fun setCustomModel(name: String) {
        val cleaned = name.trim()
        if (cleaned.isNotEmpty() && !GeminiModels.isValidName(cleaned)) return
        val chosen = prefs.getString("gemini_model", null)?.takeIf { it in GeminiModels.supported } ?: GeminiModels.FAST
        val effective = cleaned.ifEmpty { chosen }
        val changed = effective != _settings.value.geminiModel
        prefs.edit().putString("custom_model", cleaned).apply()
        _settings.value = _settings.value.copy(geminiModel = effective, customModel = cleaned)
        if (changed) clearSearchBlock()
    }

    fun setTavilyApiKey(key: String) {
        val cleaned = key.trim()
        prefs.edit().putString("tavily_api_key", cleaned).apply()
        _settings.value = _settings.value.copy(tavilyApiKey = cleaned)
    }

    fun setBackupAi(accountId: String, token: String) {
        val id = accountId.trim()
        val t = token.trim()
        prefs.edit().putString("backup_account_id", id).putString("backup_api_token", t).apply()
        _settings.value = _settings.value.copy(backupAccountId = id, backupApiToken = t)
    }

    /**
     * Puts keys from a keys file back. It only fills what the file has: an empty entry never wipes a key that is already here.
     * Returns how many keys the file held.
     */
    fun restoreKeys(keys: SavedKeys): Int {
        if (keys.gemini.isNotBlank()) setGeminiApiKey(keys.gemini)
        if (keys.tavily.isNotBlank()) setTavilyApiKey(keys.tavily)
        if (keys.backupAccountId.isNotBlank() || keys.backupApiToken.isNotBlank()) {
            val now = _settings.value
            setBackupAi(
                keys.backupAccountId.ifBlank { now.backupAccountId },
                keys.backupApiToken.ifBlank { now.backupApiToken }
            )
        }
        return keys.count
    }

    fun setKeepReelSound(enabled: Boolean) {
        prefs.edit().putBoolean("keep_reel_sound", enabled).apply()
        _settings.value = _settings.value.copy(keepReelSound = enabled)
    }

    fun setReelAudio(enabled: Boolean) {
        prefs.edit().putBoolean("reel_audio", enabled).apply()
        _settings.value = _settings.value.copy(reelAudio = enabled)
    }

    fun setBackupFirst(enabled: Boolean) {
        prefs.edit().putBoolean("backup_first", enabled).apply()
        _settings.value = _settings.value.copy(backupFirst = enabled)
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

    fun setScreenshotPrompt(enabled: Boolean) {
        prefs.edit().putBoolean("screenshot_prompt", enabled).apply()
        _settings.value = _settings.value.copy(screenshotPrompt = enabled)
    }

    fun setAiAskLimit(limit: Int) {
        val safe = limit.coerceIn(1, 200)
        prefs.edit().putInt("ai_ask_limit", safe).apply()
        _settings.value = _settings.value.copy(aiAskLimit = safe)
    }

    fun removeRecentSearch(query: String) {
        val updated = _settings.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) }
        prefs.edit().putString("recent_searches", updated.joinToString("||")).apply()
        _settings.value = _settings.value.copy(recentSearches = updated)
    }

    fun addRecentSearch(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val updated = (listOf(q) + _settings.value.recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(6)
        prefs.edit().putString("recent_searches", updated.joinToString("||")).apply()
        _settings.value = _settings.value.copy(recentSearches = updated)
    }

    private val _aiLog = MutableStateFlow(loadAiLog())
    val aiLog: StateFlow<List<AiLogEntry>> = _aiLog.asStateFlow()

    @Synchronized
    fun addAiLog(entry: AiLogEntry) {
        val updated = (listOf(entry) + _aiLog.value).take(12)
        val json = JSONArray()
        updated.forEach {
            json.put(
                JSONObject().put("time", it.time).put("model", it.model).put("code", it.code)
                    .put("millis", it.millis).put("note", it.note)
            )
        }
        prefs.edit().putString("ai_log", json.toString()).apply()
        _aiLog.value = updated
    }

    private fun loadAiLog(): List<AiLogEntry> = runCatching {
        val json = JSONArray(prefs.getString("ai_log", "[]"))
        (0 until json.length()).map { i ->
            val o = json.getJSONObject(i)
            AiLogEntry(o.getLong("time"), o.getString("model"), o.getInt("code"), o.getLong("millis"), o.getString("note"))
        }
    }.getOrDefault(emptyList())

    // --- Film pages and posters (looked up on Wikipedia, kept so each film is asked about once) ---

    private val _movieInfo = MutableStateFlow(MovieInfo.fromJson(prefs.getString("movie_info", null)))
    val movieInfo: StateFlow<Map<String, MovieInfo>> = _movieInfo.asStateFlow()

    override fun get(key: String): MovieInfo? = _movieInfo.value[key]

    @Synchronized
    override fun put(info: MovieInfo) {
        val updated = _movieInfo.value + (info.key to info)
        val kept = if (updated.size > MovieInfo.MAX_KEPT) updated.values.sortedByDescending { it.checkedAt }.take(MovieInfo.MAX_KEPT).associateBy { it.key } else updated
        prefs.edit().putString("movie_info", MovieInfo.toJson(kept.values)).apply()
        _movieInfo.value = kept
    }

    /** Forgets the films that have no poster (so they are searched again); films with a poster stay. */
    @Synchronized
    fun clearMovieInfoWithoutPoster() {
        val kept = _movieInfo.value.filterValues { it.hasPoster }
        prefs.edit().putString("movie_info", MovieInfo.toJson(kept.values)).apply()
        _movieInfo.value = kept
    }

    fun clearMovieInfo() {
        prefs.edit().remove("movie_info").apply()
        _movieInfo.value = emptyMap()
    }

    // --- Song covers + YouTube videos and app icons (found once, kept so each is asked about once) ---

    private val _art = MutableStateFlow(ArtEntry.fromJson(prefs.getString("art_cache", null)))
    val artCache: StateFlow<Map<String, ArtEntry>> = _art.asStateFlow()

    override fun art(key: String): ArtEntry? = _art.value[key]

    @Synchronized
    override fun putArt(entry: ArtEntry) {
        val updated = _art.value + (entry.key to entry)
        val kept = if (updated.size > ArtEntry.MAX_KEPT) updated.values.sortedByDescending { it.checkedAt }.take(ArtEntry.MAX_KEPT).associateBy { it.key } else updated
        prefs.edit().putString("art_cache", ArtEntry.toJson(kept.values)).apply()
        _art.value = kept
    }

    /** Forgets songs and apps that have no picture or no video yet (so they are searched again). */
    @Synchronized
    fun clearArtWithoutPicture() {
        val kept = _art.value.filterValues { it.complete }
        prefs.edit().putString("art_cache", ArtEntry.toJson(kept.values)).apply()
        _art.value = kept
    }

    fun clearArt() {
        prefs.edit().remove("art_cache").apply()
        _art.value = emptyMap()
    }

    // --- Gemini usage counted on this phone (Google offers no "quota left" call) ---

    private val _usage = MutableStateFlow(rolledOver(GeminiUsageState.fromJson(prefs.getString("gemini_usage", null))))
    val usage: StateFlow<GeminiUsageState> = _usage.asStateFlow()

    private fun rolledOver(state: GeminiUsageState, now: Long = System.currentTimeMillis()): GeminiUsageState {
        val today = GeminiClock.pacificDay(now)
        return if (state.day == today) state else state.copy(day = today, byModel = emptyMap())
    }

    fun isSearchBlocked(): Boolean = _usage.value.searchBlockedUntil > System.currentTimeMillis()

    @Synchronized
    fun clearSearchBlock() {
        saveUsage(_usage.value.copy(searchBlockedUntil = 0L))
    }

    @Synchronized
    fun recordUsage(e: UsageEvent) {
        val state = rolledOver(_usage.value, e.time)
        val before = state.byModel[e.model] ?: ModelUsage()
        val ok = e.code in 200..299
        val limited = e.code == 429
        val after = before.copy(
            requests = before.requests + 1,
            ok = before.ok + if (ok) 1 else 0,
            limited = before.limited + if (limited) 1 else 0,
            failed = before.failed + if (!ok && !limited) 1 else 0,
            promptTokens = before.promptTokens + e.promptTokens,
            outputTokens = before.outputTokens + e.outputTokens,
            searchRequests = before.searchRequests + if (ok && e.usedSearchTool) 1 else 0,
            asks = before.asks + if (ok && e.isAsk) 1 else 0
        )
        var blockedUntil = state.searchBlockedUntil
        var last = state.lastLimit
        if (limited) {
            val q = e.quota
            last = LimitNote(e.time, e.model, q?.kind ?: LimitKind.UNKNOWN, q?.limit, q?.retryAfterSec)
            if (e.usedSearchTool) {
                val until = when {
                    q?.kind == LimitKind.PER_MINUTE -> e.time + (q?.retryAfterSec ?: 60).coerceIn(10, 180) * 1000L
                    q?.kind == LimitKind.SEARCH || q?.kind == LimitKind.PER_DAY || q?.limit == 0L ->
                        GeminiClock.nextResetMillis(e.time)
                    else -> e.time + 30 * 60_000L
                }
                blockedUntil = maxOf(blockedUntil, until)
            }
        } else if (ok && e.usedSearchTool) {
            blockedUntil = 0L
        }
        saveUsage(state.copy(byModel = state.byModel + (e.model to after), lastLimit = last, searchBlockedUntil = blockedUntil))
    }

    private fun saveUsage(state: GeminiUsageState) {
        prefs.edit().putString("gemini_usage", state.toJson()).apply()
        _usage.value = state
    }
}
