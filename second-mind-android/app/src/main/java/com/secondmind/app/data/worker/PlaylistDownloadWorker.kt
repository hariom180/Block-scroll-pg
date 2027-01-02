package com.secondmind.app.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.secondmind.app.SecondMindApp
import com.secondmind.app.data.media.PlaylistDownloader
import com.secondmind.app.data.media.PlaylistJobState
import com.secondmind.app.data.media.PlaylistJobs
import com.secondmind.app.data.media.PlaylistNotifier
import com.secondmind.app.data.media.PlaylistPhase
import com.secondmind.app.data.media.PlaylistText
import com.secondmind.app.data.media.SongFormat
import com.secondmind.app.data.media.SongNames
import com.secondmind.app.data.media.SongSaver
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saves a whole YouTube playlist, one song after the other, and keeps going with the screen off
 * (it runs as a foreground job with a progress notification). A song saved by an earlier run is skipped,
 * so stopping and starting again simply carries on.
 */
class PlaylistDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val listId = inputData.getString(KEY_LIST) ?: return Result.failure()
        val format = runCatching { SongFormat.valueOf(inputData.getString(KEY_FORMAT).orEmpty()) }
            .getOrDefault(SongFormat.MP3_192)
        val app = applicationContext as SecondMindApp
        val jobs = app.container.playlistJobs
        val downloader = app.container.playlists
        val notifier = PlaylistNotifier(app)

        jobs.set(PlaylistJobState(phase = PlaylistPhase.LOADING, format = format))
        runCatching { setForeground(notifier.foregroundInfo("Saving a playlist", "Getting the song list…")) }

        return coroutineScope {
            // When the person taps Stop, the running yt-dlp process must be killed too, or it would carry on to the end of its song.
            val watcher = launch(Dispatchers.Default) {
                try {
                    awaitCancellation()
                } finally {
                    downloader.cancelCurrent()
                }
            }
            try {
                saveAll(listId, format, jobs, downloader, notifier)
            } catch (e: CancellationException) {
                val now = jobs.state.value
                jobs.set(now.copy(phase = PlaylistPhase.CANCELLED, percent = 0))
                notifier.done(now.playlistTitle.ifBlank { "Playlist stopped" }, "Stopped · " + PlaylistText.summary(now))
                throw e
            } finally {
                watcher.cancel()
            }
        }
    }

    private suspend fun saveAll(
        listId: String,
        format: SongFormat,
        jobs: PlaylistJobs,
        downloader: PlaylistDownloader,
        notifier: PlaylistNotifier
    ): Result {
        val saver = SongSaver(applicationContext)

        val kept = jobs.takePreview(listId)
        val info = if (kept != null) kept else {
            val loaded = withContext(Dispatchers.IO) { downloader.loadInfo(listId) }
            loaded.getOrNull() ?: run {
                val why = loaded.exceptionOrNull()?.message ?: "Could not read the playlist."
                jobs.set(PlaylistJobState(phase = PlaylistPhase.PROBLEM, format = format, message = why))
                notifier.done("Playlist not saved", why)
                return Result.failure()
            }
        }

        val songs = info.songs
        val folder = SongNames.safe(info.title, "YouTube playlist")
        jobs.set(
            PlaylistJobState(
                phase = PlaylistPhase.RUNNING,
                playlistTitle = info.title,
                folder = folder,
                format = format,
                total = songs.size,
                where = saver.locationText(folder)
            )
        )

        val workDir = File(applicationContext.cacheDir, "playlist-songs").apply {
            deleteRecursively()
            mkdirs()
        }
        val usedNames = HashSet<String>()

        for ((index, song) in songs.withIndex()) {
            if (isStopped) break
            var name = SongNames.safe(song.title)
            // Two songs with the same title must not overwrite each other.
            if (!usedNames.add(name.lowercase())) name = "$name (${index + 1})"
            val fileName = "$name.${format.extension}"

            jobs.update { it.copy(position = index + 1, songTitle = song.title, percent = 0) }
            notifier.update(info.title, index + 1, songs.size, song.title, 0)

            val alreadyThere = withContext(Dispatchers.IO) { saver.exists(folder, fileName) }
            if (alreadyThere) {
                jobs.update { it.copy(already = it.already + 1) }
                continue
            }

            val got = withContext(Dispatchers.IO) {
                downloader.fetchSong(song.id, workDir, format) { percent ->
                    jobs.update { it.copy(percent = percent) }
                    notifier.update(info.title, index + 1, songs.size, song.title, percent)
                }
            }
            if (isStopped) break

            val saved = got.mapCatching { file ->
                try {
                    withContext(Dispatchers.IO) { saver.save(file, folder, fileName, format).getOrThrow() }
                } finally {
                    file.delete()
                }
            }
            saved.fold(
                onSuccess = { jobs.update { it.copy(saved = it.saved + 1, percent = 100) } },
                onFailure = { e ->
                    // A song cut short by Stop is not a failed song.
                    if (!isStopped) {
                        val note = "${song.title} — ${e.message.orEmpty().ifBlank { "could not be saved" }}"
                        jobs.update { it.copy(failed = it.failed + 1, failedNotes = (it.failedNotes + note).takeLast(40)) }
                    }
                }
            )
            workDir.listFiles()?.forEach { runCatching { it.delete() } }
        }

        workDir.deleteRecursively()
        val end = jobs.state.value
        val phase = if (isStopped) PlaylistPhase.CANCELLED else PlaylistPhase.DONE
        jobs.set(end.copy(phase = phase, percent = 0))
        notifier.done(
            info.title,
            (if (phase == PlaylistPhase.CANCELLED) "Stopped · " else "Done · ") + PlaylistText.summary(end)
        )
        return Result.success()
    }

    companion object {
        private const val KEY_LIST = "list"
        private const val KEY_FORMAT = "format"
        private const val UNIQUE_NAME = "playlist-download"

        fun enqueue(context: Context, listId: String, format: SongFormat) {
            val request = OneTimeWorkRequestBuilder<PlaylistDownloadWorker>()
                .setInputData(Data.Builder().putString(KEY_LIST, listId).putString(KEY_FORMAT, format.name).build())
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
