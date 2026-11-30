package com.example

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BypassEntry(val timeMs: Long, val app: String, val reason: String)

/**
 * Shared rules and storage for the "friction" around bypassing the overlay:
 *  - how many times the user bypassed today,
 *  - how long they must wait before the unlock button works (grows with each bypass),
 *  - how long the grace period lasts after unlocking (shrinks with each bypass),
 *  - the reasons they typed, for the weekly log shown on the Home screen.
 */
object BypassLog {
    const val KEY_LIFETIME_COUNT = "bypass_count"
    const val KEY_LOG = "bypass_log"
    const val KEY_TODAY_DATE = "bypass_today_date"
    const val KEY_TODAY_COUNT = "bypass_today_count"
    const val KEY_DAILY_LIMIT = "daily_bypass_limit"

    const val DEFAULT_DAILY_LIMIT = 5
    const val BASE_WAIT_SECONDS = 15
    const val MAX_WAIT_SECONDS = 120
    const val MIN_GRACE_MS = 30_000L
    const val MIN_REASON_WORDS = 3
    private const val MAX_LOG_ENTRIES = 200
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun today(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(nowMs))

    /** Bypasses done today. The stored counter belongs to a date, so it resets by itself at midnight. */
    fun bypassesToday(prefs: SharedPreferences?): Int {
        if (prefs == null) return 0
        return if (prefs.getString(KEY_TODAY_DATE, "") == today()) prefs.getInt(KEY_TODAY_COUNT, 0) else 0
    }

    fun dailyLimit(prefs: SharedPreferences?): Int =
        (prefs?.getInt(KEY_DAILY_LIMIT, DEFAULT_DAILY_LIMIT) ?: DEFAULT_DAILY_LIMIT).coerceAtLeast(1)

    /** Wait before the unlock button works: 15s, 30s, 60s, then 120s for every later bypass of the day. */
    fun unlockWaitSeconds(bypassesToday: Int): Int {
        val shift = bypassesToday.coerceIn(0, 3)
        return (BASE_WAIT_SECONDS shl shift).coerceAtMost(MAX_WAIT_SECONDS)
    }

    /** Grace period after unlocking: the chosen duration halves with each bypass today, never below 30s. */
    fun graceMs(baseMs: Long, bypassesToday: Int): Long {
        val shifted = baseMs shr bypassesToday.coerceIn(0, 10)
        return minOf(baseMs, maxOf(MIN_GRACE_MS, shifted))
    }

    fun isReasonValid(reason: String): Boolean =
        reason.trim().split(Regex("\\s+")).count { it.isNotEmpty() } >= MIN_REASON_WORDS

    /** Records one successful bypass: counters and the typed reason, in a single write. */
    fun recordBypass(prefs: SharedPreferences, appLabel: String, reason: String, nowMs: Long = System.currentTimeMillis()) {
        val countToday = bypassesToday(prefs)
        val lifetime = prefs.getInt(KEY_LIFETIME_COUNT, 0)

        val log = try {
            JSONArray(prefs.getString(KEY_LOG, "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
        log.put(
            JSONObject()
                .put("t", nowMs)
                .put("app", appLabel)
                .put("reason", reason.trim())
        )
        val trimmed = JSONArray()
        for (i in maxOf(0, log.length() - MAX_LOG_ENTRIES) until log.length()) {
            trimmed.put(log.get(i))
        }

        prefs.edit()
            .putInt(KEY_LIFETIME_COUNT, lifetime + 1)
            .putString(KEY_TODAY_DATE, today(nowMs))
            .putInt(KEY_TODAY_COUNT, countToday + 1)
            .putString(KEY_LOG, trimmed.toString())
            .apply()
    }

    /** Bypasses of the last [days] days, newest first. */
    fun loadRecent(prefs: SharedPreferences?, days: Int = 7, nowMs: Long = System.currentTimeMillis()): List<BypassEntry> {
        if (prefs == null) return emptyList()
        return try {
            val arr = JSONArray(prefs.getString(KEY_LOG, "[]") ?: "[]")
            val since = nowMs - days * DAY_MS
            val out = ArrayList<BypassEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("t", 0L)
                if (t >= since) {
                    out.add(BypassEntry(t, o.optString("app", ""), o.optString("reason", "")))
                }
            }
            out.sortedByDescending { it.timeMs }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
