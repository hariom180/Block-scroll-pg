package com.secondmind.app.data.media

import android.content.Context
import com.secondmind.app.data.local.AiLogEntry

/**
 * The small edition of Snag has no yt-dlp (it would add about 50 MB), so it cannot listen to reels.
 * This stand-in has the same name as the real one in the full edition, so the rest of the app is identical.
 */
@Suppress("UNUSED_PARAMETER")
class YtDlpAudioFetcher(
    context: Context,
    onLog: (AiLogEntry) -> Unit = {}
) : AudioFetcher {
    override fun fetch(itemId: String, url: String, onProgress: (AudioStage, Int) -> Unit): AudioFetchResult =
        AudioFetchResult.Missed(MESSAGE)

    override fun update(): Result<String> = Result.failure(IllegalStateException(MESSAGE))

    companion object {
        const val AVAILABLE = false
        const val MAX_SECONDS = 300
        private const val MESSAGE = "This is the small edition of Snag, which cannot listen to reels. Install the full edition for that."
    }
}
