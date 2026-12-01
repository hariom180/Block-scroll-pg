package com.example

/**
 * Rules that decide whether a view belongs to a Shorts / Reels / Spotlight player.
 *
 * Apps rename their view IDs often, so these rules are the part most likely to break after an app update.
 * To make that fixable without rebuilding the app, two helpers live here:
 *  - extra IDs: the user can add part of a new view ID in Developer Settings and it is matched as well;
 *  - [DetectionReport]: an optional list of the big views seen on screen, to find out which ID to add.
 *
 * All view IDs passed in are expected to be lower-case.
 */
object DetectionRules {
    const val KEY_EXTRA_YOUTUBE = "extra_ids_youtube"
    const val KEY_EXTRA_INSTAGRAM = "extra_ids_instagram"
    const val KEY_EXTRA_SNAPCHAT = "extra_ids_snapchat"
    const val KEY_REPORT_ENABLED = "detection_report_enabled"
    const val KEY_REPORT_TEXT = "detection_report_text"

    /** Shorter fragments would match far too many views (a typo could block a whole app). */
    const val MIN_EXTRA_ID_LENGTH = 4

    /** Splits what the user typed (commas, semicolons, spaces or new lines) into lower-case ID fragments. */
    fun parseExtraIds(raw: String?): List<String> =
        (raw ?: "")
            .split(',', ';', ' ', '\n')
            .map { it.trim().lowercase() }
            .filter { it.length >= MIN_EXTRA_ID_LENGTH }
            .distinct()

    fun matchesExtra(viewId: String, extras: List<String>): Boolean =
        viewId.isNotEmpty() && extras.any { viewId.contains(it) }

    /** Bottom bars, tabs, buttons and similar: never treated as the player itself. */
    fun isNavElement(viewId: String): Boolean =
        viewId.contains("tab") || viewId.contains("nav") || viewId.contains("bottom") ||
            viewId.contains("bar") || viewId.contains("menu") || viewId.contains("icon") ||
            viewId.contains("badge") || viewId.contains("button")

    fun isYouTubeShortsId(viewId: String): Boolean =
        viewId == "com.google.android.youtube:id/reel_recycler" ||
            viewId == "com.google.android.youtube:id/shorts_player" ||
            viewId == "com.google.android.youtube:id/shorts_video_player" ||
            viewId == "com.google.android.youtube:id/reel_video_player" ||
            viewId.endsWith(":id/reel_recycler") ||
            (viewId.contains("shorts_") && viewId.contains("player")) ||
            (viewId.contains("reel_") && viewId.contains("player"))

    fun isInstagramReelsId(viewId: String): Boolean =
        viewId.contains("clips_video") ||
            viewId.contains("reels_viewer") ||
            viewId.contains("clips_viewer") ||
            viewId.contains("reels_video") ||
            viewId.contains("clips_post") ||
            viewId.contains("clips_layout") ||
            viewId.contains("reels_clip") ||
            viewId.contains("clips_item") ||
            viewId.contains("layout_clips_viewer") ||
            viewId.endsWith(":id/reels_viewer_root") ||
            viewId.endsWith(":id/clips_viewer_root") ||
            viewId.contains("reels_video_player_layout")

    fun isSnapchatSpotlightId(viewId: String): Boolean =
        viewId.contains("spotlight") ||
            viewId.contains("discover_playback") ||
            viewId.contains("ngs_spotlight") ||
            viewId.contains("neon_spotlight") ||
            viewId.contains("playback_view")
}

/**
 * Collects the big views (60%+ of the screen in both directions) seen in YouTube, Instagram and Snapchat,
 * with how often each was seen and how often the whole screen was judged to be Shorts/Reels at that moment.
 *
 * A player container that shows up here with "blocked=0" while you were watching Shorts is the ID to add
 * under "Extra View IDs". Only view IDs, class names and sizes are kept. No text from the screen is stored.
 */
class DetectionReport(private val maxEntries: Int = 150) {
    private class Entry {
        var seen = 0
        var blocked = 0
    }

    private val entries = LinkedHashMap<String, Entry>()
    private var changed = false

    @Synchronized
    fun record(app: String, viewId: String, className: String, widthPct: Int, heightPct: Int, blocked: Boolean) {
        val id = if (viewId.isEmpty()) "(no id)" else viewId
        val key = "$app | $id | ${className.substringAfterLast('.')} | ${widthPct}x${heightPct}%"
        var entry = entries[key]
        if (entry == null) {
            if (entries.size >= maxEntries) return
            entry = Entry()
            entries[key] = entry
        }
        entry.seen++
        if (blocked) entry.blocked++
        changed = true
    }

    /** True once after every change, so the caller writes the report to storage only when needed. */
    @Synchronized
    fun consumeChanged(): Boolean {
        val result = changed
        changed = false
        return result
    }

    @Synchronized
    fun clear() {
        entries.clear()
        changed = false
    }

    @Synchronized
    fun render(): String {
        val sb = StringBuilder()
        sb.append("Shorts Blocker detection report\n")
        sb.append("Format: app | view id | class | width x height of the screen | seen / blocked\n")
        sb.append("Only big views are listed. No text from your screen is recorded.\n\n")
        entries.entries
            .sortedWith(compareByDescending<Map.Entry<String, Entry>> { it.value.blocked }.thenByDescending { it.value.seen })
            .forEach { sb.append(it.key).append(" | seen=").append(it.value.seen).append(" blocked=").append(it.value.blocked).append('\n') }
        return sb.toString()
    }
}
