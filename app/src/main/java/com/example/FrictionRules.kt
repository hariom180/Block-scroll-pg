package com.example

import android.content.SharedPreferences
import java.util.Calendar
import java.util.Locale

/**
 * Settings and pure rules for two extra frictions:
 *  - Swipe limit: while Shorts are allowed (after an unlock, or inside the daily allowance), the overlay
 *    comes back after this many swipes.
 *  - Night mode: between a start and an end hour, Shorts are closed straight away (Strict Mode), no password.
 */
object FrictionRules {
    const val KEY_SWIPE_LIMIT_ENABLED = "swipe_limit_enabled"
    const val KEY_SWIPE_LIMIT = "swipe_limit_count"
    const val KEY_NIGHT_ENABLED = "night_strict_enabled"
    const val KEY_NIGHT_START = "night_start_hour"
    const val KEY_NIGHT_END = "night_end_hour"

    // Defaults shared by the blocker service and the Home screen, so the UI shows what is really applied.
    const val DEFAULT_SESSION_MINUTES = 2
    const val DEFAULT_RELIEF_MINUTES = 0
    const val MAX_RELIEF_MINUTES = 30

    const val DEFAULT_SWIPE_LIMIT = 5
    const val MIN_SWIPE_LIMIT = 3
    const val MAX_SWIPE_LIMIT = 10

    /** One swipe fires several scroll events; events closer than this count as the same swipe. */
    const val SWIPE_DEBOUNCE_MS = 700L

    /** If Shorts were off screen for longer than this, the next Shorts visit starts a fresh swipe count. */
    const val SWIPE_SESSION_RESET_MS = 20_000L

    const val DEFAULT_NIGHT_START = 23
    const val DEFAULT_NIGHT_END = 6

    fun swipeLimitEnabled(prefs: SharedPreferences?): Boolean =
        prefs?.getBoolean(KEY_SWIPE_LIMIT_ENABLED, true) ?: true

    fun swipeLimit(prefs: SharedPreferences?): Int =
        (prefs?.getInt(KEY_SWIPE_LIMIT, DEFAULT_SWIPE_LIMIT) ?: DEFAULT_SWIPE_LIMIT)
            .coerceIn(MIN_SWIPE_LIMIT, MAX_SWIPE_LIMIT)

    fun nightEnabled(prefs: SharedPreferences?): Boolean =
        prefs?.getBoolean(KEY_NIGHT_ENABLED, true) ?: true

    fun nightStart(prefs: SharedPreferences?): Int =
        (prefs?.getInt(KEY_NIGHT_START, DEFAULT_NIGHT_START) ?: DEFAULT_NIGHT_START).coerceIn(0, 23)

    fun nightEnd(prefs: SharedPreferences?): Int =
        (prefs?.getInt(KEY_NIGHT_END, DEFAULT_NIGHT_END) ?: DEFAULT_NIGHT_END).coerceIn(0, 23)

    /** True when [hour] (0-23) is inside [start, end). Handles windows that cross midnight, e.g. 23 to 6. */
    fun isHourInWindow(hour: Int, start: Int, end: Int): Boolean {
        if (start == end) return false
        return if (start < end) hour in start until end else hour >= start || hour < end
    }

    fun isNightStrict(
        prefs: SharedPreferences?,
        hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        if (!nightEnabled(prefs)) return false
        return isHourInWindow(hour, nightStart(prefs), nightEnd(prefs))
    }

    fun formatHour(hour: Int): String = String.format(Locale.getDefault(), "%02d:00", hour)
}
