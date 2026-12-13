package com.secondmind.app.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.secondmind.app.SecondMindApp
import com.secondmind.app.data.local.ItemStatus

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

        if (isBareInstagram) {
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

        return try {
            val enriched = gemini.enrichItem(existing, apiKey, model)
            repo.replaceItemAndLinks(
                item = existing.copy(
                    title = enriched.title,
                    summary = enriched.summary,
                    category = enriched.category,
                    primaryCtaLabel = enriched.primaryCtaLabel,
                    primaryUrl = enriched.primaryUrl,
                    isPrimaryVerified = enriched.isPrimaryVerified,
                    tagsCsv = enriched.tags.joinToString(","),
                    status = ItemStatus.READY,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis()
                ),
                links = enriched.links
            )
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                repo.updateStatus(itemId, ItemStatus.FAILED, e.message ?: "AI research failed")
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_ITEM_ID = "item_id"
    }
}
