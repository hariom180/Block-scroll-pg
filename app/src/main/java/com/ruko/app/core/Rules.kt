package com.ruko.app.core

/** What the user chose on the Rules screen. */
data class RuleSettings(
    val dailyPasses: Int = 3,
    val growingWait: Boolean = true,
    val nightBlock: Boolean = true,
    val swipeStop: Boolean = true,
    val strict: Boolean = false
)

object Rules {
    const val MIN_PASSES = 1
    const val MAX_PASSES = 10
    const val SWIPE_LIMIT = 5
    const val NIGHT_START = 23
    const val NIGHT_END = 6
    const val MIN_REASON_WORDS = 3
    val PASS_MINUTES = listOf(1, 2, 5)

    enum class Action { ALLOW, PAUSE, SEND_BACK }

    /** 15s each time, or 15s, 30s, 60s, then 120s when the wait grows. */
    fun waitSeconds(passesUsed: Int, growing: Boolean): Int =
        if (!growing) 15 else (15 shl passesUsed.coerceIn(0, 3))

    fun isNight(hour: Int): Boolean = hour >= NIGHT_START || hour < NIGHT_END

    /**
     * @param passUntil when the running pass ends, 0 if there is none (same clock as [now])
     * @param swipes swipes made during the running pass
     */
    fun decide(settings: RuleSettings, hour: Int, passUntil: Long, now: Long, swipes: Int): Action {
        if (settings.strict || (settings.nightBlock && isNight(hour))) return Action.SEND_BACK
        val swipedTooMuch = settings.swipeStop && swipes >= SWIPE_LIMIT
        return if (now < passUntil && !swipedTooMuch) Action.ALLOW else Action.PAUSE
    }

    fun isReasonValid(reason: String): Boolean =
        reason.trim().split(Regex("\\s+")).count { it.isNotEmpty() } >= MIN_REASON_WORDS
}
