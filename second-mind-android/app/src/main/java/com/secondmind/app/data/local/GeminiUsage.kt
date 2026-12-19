package com.secondmind.app.data.local

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Which kind of "429 quota" answer Google sent back. */
enum class LimitKind { PER_DAY, PER_MINUTE, SEARCH, UNKNOWN }

/** What Google said about a limit it enforced (read from the error body, never guessed). */
data class QuotaInfo(
    val kind: LimitKind,
    val metric: String = "",
    val limit: Long? = null,
    val retryAfterSec: Int? = null,
    val model: String? = null
)

/** One answer received from Gemini (success or error), used to keep the daily counters. */
data class UsageEvent(
    val time: Long,
    val model: String,
    val code: Int,
    val promptTokens: Long = 0,
    val outputTokens: Long = 0,
    /** True when the request asked Gemini to use Google Search. */
    val usedSearchTool: Boolean = false,
    val quota: QuotaInfo? = null,
    /** True for a question asked in the Search tab's AI mode. */
    val isAsk: Boolean = false
)

data class ModelUsage(
    val requests: Int = 0,
    val ok: Int = 0,
    val limited: Int = 0,
    val failed: Int = 0,
    val promptTokens: Long = 0,
    val outputTokens: Long = 0,
    val searchRequests: Int = 0,
    /** AI-mode questions that got an answer. */
    val asks: Int = 0
)

data class LimitNote(
    val time: Long,
    val model: String,
    val kind: LimitKind,
    val limit: Long?,
    val retryAfterSec: Int?
)

/**
 * Counted on this phone only. Google gives apps no way to read the quota that is left,
 * so this shows what Snag itself used today plus whatever limit Google reported in an error.
 */
data class GeminiUsageState(
    val day: String = GeminiClock.pacificDay(),
    val byModel: Map<String, ModelUsage> = emptyMap(),
    val lastLimit: LimitNote? = null,
    /** While this time is in the future, Snag skips Google Search (the key's quota refuses it). */
    val searchBlockedUntil: Long = 0L
) {
    fun toJson(): String {
        val models = JSONObject()
        byModel.forEach { (name, u) ->
            models.put(
                name,
                JSONObject().put("requests", u.requests).put("ok", u.ok).put("limited", u.limited)
                    .put("failed", u.failed).put("prompt", u.promptTokens).put("output", u.outputTokens)
                    .put("search", u.searchRequests).put("asks", u.asks)
            )
        }
        val root = JSONObject().put("day", day).put("models", models).put("blockedUntil", searchBlockedUntil)
        lastLimit?.let {
            root.put(
                "last",
                JSONObject().put("time", it.time).put("model", it.model).put("kind", it.kind.name)
                    .put("limit", it.limit ?: -1L).put("retry", it.retryAfterSec ?: -1)
            )
        }
        return root.toString()
    }

    /** AI-mode questions answered today (the counters roll over at midnight Pacific). */
    fun asksToday(): Int =
        if (day == GeminiClock.pacificDay()) byModel.values.sumOf { it.asks } else 0

    companion object {
        fun fromJson(raw: String?): GeminiUsageState = runCatching {
            val root = JSONObject(raw ?: return@runCatching GeminiUsageState())
            val models = root.optJSONObject("models") ?: JSONObject()
            val map = mutableMapOf<String, ModelUsage>()
            models.keys().forEach { name ->
                val o = models.getJSONObject(name)
                map[name] = ModelUsage(
                    requests = o.optInt("requests"), ok = o.optInt("ok"), limited = o.optInt("limited"),
                    failed = o.optInt("failed"), promptTokens = o.optLong("prompt"),
                    outputTokens = o.optLong("output"), searchRequests = o.optInt("search"),
                    asks = o.optInt("asks")
                )
            }
            val last = root.optJSONObject("last")?.let {
                LimitNote(
                    time = it.optLong("time"),
                    model = it.optString("model"),
                    kind = runCatching { LimitKind.valueOf(it.optString("kind")) }.getOrDefault(LimitKind.UNKNOWN),
                    limit = it.optLong("limit", -1L).takeIf { v -> v >= 0 },
                    retryAfterSec = it.optInt("retry", -1).takeIf { v -> v >= 0 }
                )
            }
            GeminiUsageState(
                day = root.optString("day").ifBlank { GeminiClock.pacificDay() },
                byModel = map,
                lastLimit = last,
                searchBlockedUntil = root.optLong("blockedUntil")
            )
        }.getOrDefault(GeminiUsageState())
    }
}

/** Google's daily Gemini limits reset at midnight Pacific time. */
object GeminiClock {
    private val pacific: TimeZone = TimeZone.getTimeZone("America/Los_Angeles")

    fun pacificDay(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = pacific }.format(Date(now))

    fun nextResetMillis(now: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance(pacific)
        cal.timeInMillis = now
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** "12:30 PM" style time of the next reset, in the phone's own time zone. */
    fun nextResetLabel(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(nextResetMillis(now)))
}
