package com.secondmind.app.data.worker

import android.content.Context
import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.remote.GeminiException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.secondmind.app.SecondMindApp
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.media.AudioClip
import com.secondmind.app.data.media.AudioFetchResult
import com.secondmind.app.data.media.AudioStage
import com.secondmind.app.data.media.FileNames
import com.secondmind.app.data.media.SoundSaver
import com.secondmind.app.data.media.ReelNotifier
import com.secondmind.app.data.media.ReelSoundNotice
import com.secondmind.app.data.media.ReelSites
import com.secondmind.app.data.media.YtDlpAudioFetcher

class EnrichItemWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(KEY_ITEM_ID) ?: return Result.failure()
        val app = applicationContext as SecondMindApp
        val repo = app.container.repository
        val prefs = app.container.preferences
        val gemini = app.container.geminiClient

        val existing = repo.getItemById(itemId)?.item ?: return Result.failure()

        // Guard: Bare Instagram link with zero summary, screenshot, or voice guidance
        val isBareInstagram = existing.sourcePlatform == "INSTAGRAM" &&
            existing.rawSummaryText.isBlank() &&
            existing.userGuidance.isBlank() &&
            existing.localScreenshotPath.isNullOrBlank()

        // A reel link alone used to stop here. Now Snag can listen to it (yt-dlp), so it only stops if that fails.
        val reelSite = ReelSites.wantsAudio(existing.sourcePlatform, existing.sourceUrl)
        val wantsAudio = YtDlpAudioFetcher.AVAILABLE && prefs.settings.value.reelAudio && reelSite
        // A reel whose sound is not even tried (small edition, or switched off) is still told to the person.
        val notTriedReason = ReelSoundNotice.whyNotTried(YtDlpAudioFetcher.AVAILABLE)

        if (isBareInstagram && !wantsAudio) {
            if (reelSite) ReelNotifier(app).missed(itemId, notTriedReason)
            app.container.preferences.addAiLog(
                AiLogEntry(
                    System.currentTimeMillis(), prefs.settings.value.geminiModel, -1, 0,
                    "Instagram link alone: add a screenshot, voice note or summary first."
                )
            )
            repo.updateItem(
                existing.copy(
                    title = "Instagram Reel Saved",
                    summary = "Add a Screenshot, Voice Note, or Meta AI Summary so Gemini can find the exact direct link.",
                    status = ItemStatus.NEEDS_CONTEXT,
                    primaryUrl = existing.sourceUrl,
                    primaryCtaLabel = "Watch Reel",
                    updatedAt = System.currentTimeMillis()
                )
            )
            return Result.success()
        }

        val apiKey = prefs.settings.value.geminiApiKey
        val model = prefs.settings.value.geminiModel
        if (apiKey.isBlank()) {
            app.container.preferences.addAiLog(
                AiLogEntry(System.currentTimeMillis(), model, -1, 0, "No API key saved. Add it above and tap Save Key.")
            )
            repo.updateItem(
                existing.copy(
                    title = existing.title.ifBlank { "Saved Resource" },
                    summary = existing.userGuidance.ifBlank { existing.rawSummaryText.take(120) }
                        .ifBlank { "Link your free Gemini API key in Settings to auto-research direct links." },
                    status = ItemStatus.NEEDS_API_KEY,
                    primaryUrl = existing.sourceUrl,
                    updatedAt = System.currentTimeMillis()
                )
            )
            return Result.success()
        }

        repo.updateStatus(itemId, ItemStatus.RESEARCHING)
        if (reelSite && !wantsAudio && !isBareInstagram) ReelNotifier(app).missed(itemId, notTriedReason)

        // The sound of the video, got on the phone. Missing sound never fails a save by itself.
        var audio: AudioClip? = null
        var heardNothing = ""
        // A small progress notification while the sound is fetched and Gemini listens.
        val notifier = if (wantsAudio) ReelNotifier(app) else null
        if (wantsAudio) {
            val got = withContext(Dispatchers.IO) {
                app.container.audioFetcher.fetch(existing.id, existing.sourceUrl) { stage, percent ->
                    notifier?.update(stage, percent)
                }
            }
            when (got) {
                is AudioFetchResult.Heard -> {
                    audio = got.clip
                    notifier?.update(AudioStage.LISTENING, 0)
                }
                is AudioFetchResult.Missed -> {
                    heardNothing = got.reason
                    notifier?.missed(itemId, got.reason)
                }
            }
        }
        if (isBareInstagram && audio == null) {
            notifier?.finish()
            repo.updateItem(
                existing.copy(
                    title = "Instagram Reel Saved",
                    summary = "$heardNothing Add a Screenshot, Voice Note, or Meta AI Summary so Gemini can find the exact direct link.".trim(),
                    status = ItemStatus.NEEDS_CONTEXT,
                    primaryUrl = existing.sourceUrl,
                    primaryCtaLabel = "Watch Reel",
                    updatedAt = System.currentTimeMillis()
                )
            )
            return Result.success()
        }

        var soundTitle = ""
        return try {
            val researched = try {
                withContext(Dispatchers.IO) { gemini.enrichItem(existing, apiKey, model, audio) }
                    .also { soundTitle = it.title }
            } finally {
                // Only when the person asked for it. Whether Gemini answered or not, the sound is theirs to keep.
                audio?.let { clip ->
                    if (prefs.settings.value.keepReelSound) {
                        runCatching { keepSound(app, clip, soundTitle.ifBlank { existing.title }) }
                    }
                }
                audio?.delete()
                notifier?.finish()
            }
            // Real links: Gemini named the things, a web search supplies the addresses. Never blocks the save.
            val enriched = withContext(Dispatchers.IO) {
                runCatching { app.container.linkFinder.improve(researched, existing.rawSummaryText + "\n" + existing.userGuidance) }.getOrDefault(researched)
            }
            repo.replaceItemAndLinks(
                item = existing.copy(
                    title = enriched.title,
                    summary = enriched.summary,
                    category = enriched.category,
                    primaryCtaLabel = enriched.primaryCtaLabel,
                    primaryUrl = enriched.primaryUrl,
                    isPrimaryVerified = enriched.isPrimaryVerified,
                    tagsCsv = enriched.tags.joinToString(","),
                    // A new research without search words keeps the ones the save already had.
                    aliases = if (enriched.aliases.isNotEmpty()) enriched.aliases.joinToString(",") else existing.aliases,
                    status = ItemStatus.READY,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis()
                ),
                links = enriched.links
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = if (e is GeminiException) {
                e.message.orEmpty()
            } else {
                "Gemini's reply could not be read (${e.message?.take(120)})."
            }
            if (e is GeminiException && e.retryable && runAttemptCount < 2) {
                repo.updateStatus(itemId, ItemStatus.RESEARCHING, "$message Retrying...")
                Result.retry()
            } else {
                val placeholder = listOf("Researching", "Reading text").any { existing.title.contains(it) }
                repo.updateItem(
                    existing.copy(
                        title = if (placeholder) "Saved link (not researched)" else existing.title,
                        status = ItemStatus.FAILED,
                        errorMessage = message,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                Result.failure()
            }
        }
    }

    /** Copies the reel's sound into Music/Snag/Reels. Never the video copy that is taken when a site has no sound track. */
    private fun keepSound(context: Context, clip: AudioClip, title: String) {
        val ext = clip.file.extension.lowercase()
        if (ext !in SOUND_EXTENSIONS || !clip.file.exists()) return
        val mime = if (ext == "m4a") "audio/mp4" else AudioClip.mimeFor(ext)
        val name = FileNames.safe(title, "Reel sound") + "." + ext
        SoundSaver(context).save(clip.file, "Reels", name, mime)
    }

    companion object {
        const val KEY_ITEM_ID = "item_id"
        private val SOUND_EXTENSIONS = setOf("m4a", "aac", "mp3", "ogg", "opus", "wav", "flac")
    }
}
