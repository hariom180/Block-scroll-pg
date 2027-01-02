package com.secondmind.app.data.media

import android.content.Context
import com.secondmind.app.data.local.AiLogEntry
import java.io.File

/**
 * The small edition of Snag has no yt-dlp and no ffmpeg, so it cannot save playlists.
 * This stand-in has the same name as the real one in the full edition, so the rest of the app is identical.
 */
@Suppress("UNUSED_PARAMETER")
class YtDlpPlaylist(
    context: Context,
    onLog: (AiLogEntry) -> Unit = {}
) : PlaylistDownloader {
    override fun loadInfo(listId: String): Result<PlaylistInfo> = Result.failure(IllegalStateException(MESSAGE))

    override fun fetchSong(songId: String, dir: File, format: SongFormat, onPercent: (Int) -> Unit): Result<File> =
        Result.failure(IllegalStateException(MESSAGE))

    override fun cancelCurrent() {}

    private companion object {
        const val MESSAGE = "This is the small edition of Snag, which cannot save playlists. Install the full edition for that."
    }
}
