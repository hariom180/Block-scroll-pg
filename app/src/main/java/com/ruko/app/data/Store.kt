package com.ruko.app.data

import android.content.Context
import com.ruko.app.core.Language
import com.ruko.app.core.RuleSettings
import com.ruko.app.core.TargetApp
import java.time.LocalDate

/** Today's numbers. They start again from zero at midnight. */
data class DayStats(val shown: Int, val wentBack: Int, val passesUsed: Int)

/** Everything Ruko remembers. It stays on the phone. */
class Store(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("ruko", Context.MODE_PRIVATE)

    var language: Language
        get() = Language.entries.firstOrNull { it.name == prefs.getString("language", null) } ?: Language.HINGLISH
        set(value) = prefs.edit().putString("language", value.name).apply()

    var setupDone: Boolean
        get() = prefs.getBoolean("setup_done", false)
        set(value) = prefs.edit().putBoolean("setup_done", value).apply()

    /** Set while Ruko has muted the media volume, so a restarted service can undo it. */
    var mutedByUs: Boolean
        get() = prefs.getBoolean("muted_by_us", false)
        set(value) = prefs.edit().putBoolean("muted_by_us", value).apply()

    val lastReason: String
        get() = prefs.getString("last_reason", "").orEmpty()

    fun settings(): RuleSettings {
        val defaults = RuleSettings()
        return RuleSettings(
            dailyPasses = prefs.getInt("daily_passes", defaults.dailyPasses),
            growingWait = prefs.getBoolean("growing_wait", defaults.growingWait),
            nightBlock = prefs.getBoolean("night_block", defaults.nightBlock),
            swipeStop = prefs.getBoolean("swipe_stop", defaults.swipeStop),
            strict = prefs.getBoolean("strict", defaults.strict)
        )
    }

    fun save(settings: RuleSettings) {
        prefs.edit()
            .putInt("daily_passes", settings.dailyPasses)
            .putBoolean("growing_wait", settings.growingWait)
            .putBoolean("night_block", settings.nightBlock)
            .putBoolean("swipe_stop", settings.swipeStop)
            .putBoolean("strict", settings.strict)
            .apply()
    }

    fun isBlocked(app: TargetApp): Boolean = prefs.getBoolean("block_${app.name}", true)

    fun setBlocked(app: TargetApp, blocked: Boolean) {
        prefs.edit().putBoolean("block_${app.name}", blocked).apply()
    }

    fun today(): DayStats {
        if (prefs.getString("day", null) != LocalDate.now().toString()) return DayStats(0, 0, 0)
        return DayStats(
            shown = prefs.getInt("shown", 0),
            wentBack = prefs.getInt("went_back", 0),
            passesUsed = prefs.getInt("passes_used", 0)
        )
    }

    fun recordShown() = write(today().let { it.copy(shown = it.shown + 1) })

    fun recordWentBack() = write(today().let { it.copy(wentBack = it.wentBack + 1) })

    fun recordPass(reason: String) {
        write(today().let { it.copy(passesUsed = it.passesUsed + 1) })
        prefs.edit().putString("last_reason", reason.trim()).apply()
    }

    private fun write(stats: DayStats) {
        prefs.edit()
            .putString("day", LocalDate.now().toString())
            .putInt("shown", stats.shown)
            .putInt("went_back", stats.wentBack)
            .putInt("passes_used", stats.passesUsed)
            .apply()
    }
}
