package com.ruko.app.core

/**
 * Decides what a single view on screen means.
 *
 * These rules depend on the internal view IDs of other apps. Those IDs can change with any update of
 * YouTube, Instagram or Snapchat, so this file is the first place to look when a feed is no longer caught.
 */
object Detection {

    enum class Kind {
        /** A short-video player, if it also fills the screen. */
        PLAYER,

        /** A screen that must never be stopped: camera, editor, chat. */
        SAFE,
        OTHER
    }

    private val navWords = listOf("tab", "nav", "bottom", "bar", "menu", "icon", "badge", "button")

    private val instagramSafe = listOf(
        "direct_thread", "direct_edit_text", "message_list", "chat_input",
        "camera_shutter", "capture_button", "story_compose"
    )
    private val youtubeSafe = listOf("shutter", "record_button", "shorts_editor", "shorts_creation")
    private val snapchatSafe = listOf("memories", "camera_capture")

    private val instagramPlayers = listOf(
        "clips_video", "clips_viewer", "clips_post", "clips_layout", "clips_item",
        "reels_viewer", "reels_video", "reels_clip"
    )

    fun classify(app: TargetApp, viewId: String, description: String): Kind {
        // "com.instagram.android:id/clips_video" -> "clips_video"
        val id = viewId.lowercase().substringAfter(":id/")
        val desc = description.lowercase()

        val safe = when (app) {
            TargetApp.YOUTUBE -> youtubeSafe
            TargetApp.INSTAGRAM -> instagramSafe
            TargetApp.SNAPCHAT -> snapchatSafe
        }
        if (safe.any { it in id }) return Kind.SAFE

        // Bottom bars, tabs and buttons are never the player itself.
        if (navWords.any { it in id }) return Kind.OTHER

        val isPlayer = when (app) {
            TargetApp.YOUTUBE ->
                id == "reel_recycler" ||
                    ("shorts_" in id && "player" in id) ||
                    ("reel_" in id && "player" in id)

            TargetApp.INSTAGRAM ->
                instagramPlayers.any { it in id } ||
                    (("reels" in desc || "clips" in desc) && listOf("tab", "button", "tray").none { it in desc })

            TargetApp.SNAPCHAT ->
                "spotlight" in id || ("spotlight" in desc && "tab" !in desc && "button" !in desc)
        }
        return if (isPlayer) Kind.PLAYER else Kind.OTHER
    }

    /** Feed videos and carousels are smaller than this; a full-screen player is not. */
    fun fillsScreen(width: Int, height: Int, screenWidth: Int, screenHeight: Int): Boolean =
        screenWidth > 0 && screenHeight > 0 && width >= screenWidth * 0.75 && height >= screenHeight * 0.75
}
