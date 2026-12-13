package com.secondmind.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OutOfQuotaPolicy
import java.util.concurrent.TimeUnit
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.secondmind.app.data.local.AppPreferences
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultDao
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.worker.EnrichItemWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class VaultRepository(
    private val context: Context,
    private val dao: VaultDao,
    private val prefs: AppPreferences
) {
    fun observeAllItems(): Flow<List<VaultItemWithLinks>> = dao.observeAllItems()
    fun observeItemById(id: String): Flow<VaultItemWithLinks?> = dao.observeItemById(id)
    suspend fun getItemById(id: String): VaultItemWithLinks? = dao.getItemById(id)

    fun searchFts(rawQuery: String): Flow<List<VaultItemWithLinks>> {
        val tokens = rawQuery.trim()
            .replace(Regex("[^\\p{L}\\p{N}\\s#_-]"), " ")
            .split(Regex("\\s+"))
            .map { it.removePrefix("#") }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return dao.observeAllItems()
        val ftsExpr = tokens.joinToString(" ") { "$it*" }
        return dao.searchItemsFts(ftsExpr)
    }

    suspend fun saveCompoundCapture(
        sourceUrl: String,
        rawSummaryText: String,
        userGuidance: String,
        screenshotUri: Uri?
    ): String {
        val itemId = UUID.randomUUID().toString()
        val cleanedUrl = extractFirstUrl(sourceUrl)
        val platform = detectPlatform(cleanedUrl, rawSummaryText, screenshotUri != null)
        val savedScreenshotPath = screenshotUri?.let { saveCompressedScreenshot(itemId, it) }

        val placeholderTitle = when {
            userGuidance.isNotBlank() -> userGuidance.take(48)
            platform == "YOUTUBE" -> "YouTube Short · Researching..."
            platform == "INSTAGRAM" -> "Instagram Reel · Researching..."
            savedScreenshotPath != null -> "Screenshot · Reading text..."
            else -> "Saved Resource · Researching..."
        }

        val item = VaultItemEntity(
            id = itemId,
            sourceUrl = cleanedUrl,
            sourcePlatform = platform,
            rawSummaryText = rawSummaryText.trim(),
            userGuidance = userGuidance.trim(),
            localScreenshotPath = savedScreenshotPath,
            title = placeholderTitle,
            summary = rawSummaryText.trim().take(120),
            primaryUrl = cleanedUrl,
            status = ItemStatus.PENDING
        )

        dao.upsertItem(item)
        enqueueEnrich(itemId)
        return itemId
    }

    suspend fun updateContextAndReResearch(
        itemId: String,
        newGuidance: String,
        newSummary: String,
        newScreenshotUri: Uri?
    ) {
        val current = dao.getItemById(itemId)?.item ?: return
        val savedPath = newScreenshotUri?.let { saveCompressedScreenshot(itemId, it) } ?: current.localScreenshotPath
        dao.upsertItem(
            current.copy(
                userGuidance = newGuidance.trim(),
                rawSummaryText = newSummary.trim(),
                localScreenshotPath = savedPath,
                status = ItemStatus.PENDING,
                errorMessage = "",
                updatedAt = System.currentTimeMillis()
            )
        )
        enqueueEnrich(itemId)
    }

    suspend fun retry(itemId: String) {
        dao.updateStatus(itemId, ItemStatus.PENDING)
        enqueueEnrich(itemId)
    }

    /** Sends everything that was waiting for a key, or failed earlier, to Gemini again. */
    suspend fun retryWaiting() {
        dao.idsWithStatus(listOf(ItemStatus.NEEDS_API_KEY, ItemStatus.FAILED)).forEach { retry(it) }
    }

    fun enqueueEnrich(itemId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val builder = OneTimeWorkRequestBuilder<EnrichItemWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setInputData(workDataOf(EnrichItemWorker.KEY_ITEM_ID to itemId))
        // Start right away instead of waiting for the battery saver's next window.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(context)
            .enqueueUniqueWork("enrich-$itemId", ExistingWorkPolicy.REPLACE, builder.build())
    }

    suspend fun updateItem(item: VaultItemEntity) = dao.updateItem(item)
    suspend fun updateStatus(id: String, status: String, errorMessage: String = "") = dao.updateStatus(id, status, errorMessage)
    suspend fun replaceItemAndLinks(item: VaultItemEntity, links: List<ResolvedLinkEntity>) = dao.replaceItemAndLinks(item, links)
    suspend fun togglePin(id: String, currentPinned: Boolean) = dao.setPinned(id, !currentPinned)
    suspend fun deleteItem(id: String) = dao.deleteById(id)
    suspend fun clearAll() = dao.deleteAll()

    suspend fun updateTags(id: String, tags: List<String>) {
        val existing = dao.getItemById(id)?.item ?: return
        dao.updateItem(existing.copy(tagsCsv = tags.joinToString(","), updatedAt = System.currentTimeMillis()))
    }

    suspend fun exportVaultJson(items: List<VaultItemWithLinks>): String = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        items.forEach { wrapper ->
            val i = wrapper.item
            val obj = JSONObject().apply {
                put("id", i.id)
                put("title", i.title)
                put("summary", i.summary)
                put("category", i.category)
                put("primary_url", i.primaryUrl)
                put("source_url", i.sourceUrl)
                put("source_platform", i.sourcePlatform)
                put("user_guidance", i.userGuidance)
                put("raw_summary_text", i.rawSummaryText)
                put("tags", JSONArray(i.tagList()))
                put("links", JSONArray().apply {
                    wrapper.links.forEach { l ->
                        put(JSONObject().apply {
                            put("label", l.label)
                            put("url", l.url)
                            put("verified", l.isVerified)
                        })
                    }
                })
            }
            arr.put(obj)
        }
        arr.toString(2)
    }

    private suspend fun saveCompressedScreenshot(itemId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "screenshots").apply { mkdirs() }
            val outFile = File(dir, "$itemId.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val bmp = BitmapFactory.decodeStream(input) ?: return@runCatching null
                val maxDim = 1080
                val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
                val resized = if (scale < 1f) {
                    Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                } else bmp
                FileOutputStream(outFile).use { fos ->
                    resized.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                }
            }
            outFile.absolutePath
        }.getOrNull()
    }

    companion object {
        fun extractFirstUrl(text: String): String {
            val match = Regex("https?://[^\\s]+").find(text)
            return match?.value?.trimEnd('.', ',', ')', ']') ?: ""
        }

        fun detectPlatform(url: String, text: String, hasImage: Boolean): String {
            val lower = url.lowercase()
            return when {
                lower.contains("youtube.com") || lower.contains("youtu.be") -> "YOUTUBE"
                lower.contains("instagram.com") || lower.contains("instagr.am") -> "INSTAGRAM"
                url.isNotBlank() -> "WEB"
                hasImage -> "SCREENSHOT"
                text.length > 80 -> "META_AI"
                else -> "TEXT"
            }
        }
    }
}
