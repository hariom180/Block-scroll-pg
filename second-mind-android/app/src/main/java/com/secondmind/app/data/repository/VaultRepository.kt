package com.secondmind.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
import com.secondmind.app.data.local.MAX_SAVE_IMAGES
import com.secondmind.app.data.local.imagePaths
import com.secondmind.app.data.local.toImagePathColumn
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
        imageUris: List<Uri>
    ): String {
        val itemId = UUID.randomUUID().toString()
        val cleanedUrl = extractFirstUrl(sourceUrl)
        val platform = detectPlatform(cleanedUrl, rawSummaryText, imageUris.isNotEmpty())
        val savedPaths = saveImages(itemId, imageUris)

        val placeholderTitle = when {
            userGuidance.isNotBlank() -> userGuidance.take(48)
            platform == "YOUTUBE" -> "YouTube Short · Researching..."
            platform == "INSTAGRAM" -> "Instagram Reel · Researching..."
            savedPaths.size > 1 -> "Screenshots · Reading text..."
            savedPaths.isNotEmpty() -> "Screenshot · Reading text..."
            else -> "Saved Resource · Researching..."
        }

        val item = VaultItemEntity(
            id = itemId,
            sourceUrl = cleanedUrl,
            sourcePlatform = platform,
            rawSummaryText = rawSummaryText.trim(),
            userGuidance = userGuidance.trim(),
            localScreenshotPath = savedPaths.toImagePathColumn(),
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
        newImageUris: List<Uri>
    ) {
        val current = dao.getItemById(itemId)?.item ?: return
        // New pictures replace the old ones; with none picked, the old ones stay.
        val newPaths = if (newImageUris.isNotEmpty()) saveImages(itemId, newImageUris) else emptyList()
        val savedColumn = if (newPaths.isNotEmpty()) {
            deleteImageFiles(current.imagePaths)
            newPaths.toImagePathColumn()
        } else {
            current.localScreenshotPath
        }
        dao.upsertItem(
            current.copy(
                userGuidance = newGuidance.trim(),
                rawSummaryText = newSummary.trim(),
                localScreenshotPath = savedColumn,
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
    suspend fun deleteItem(id: String) {
        dao.getItemById(id)?.item?.let { deleteImageFiles(it.imagePaths) }
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            File(context.filesDir, "screenshots").listFiles()?.forEach { runCatching { it.delete() } }
        }
        dao.deleteAll()
    }

    suspend fun updateTags(id: String, tags: List<String>) {
        val existing = dao.getItemById(id)?.item ?: return
        dao.updateItem(existing.copy(tagsCsv = tags.joinToString(","), updatedAt = System.currentTimeMillis()))
    }

    suspend fun exportVaultJson(items: List<VaultItemWithLinks>): String =
        withContext(Dispatchers.IO) { VaultBackup.toJson(items) }

    /** Adds saves from a backup. Saves already in the vault are left alone, nothing is overwritten or researched again. */
    suspend fun importVaultJson(raw: String): Result<ImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = VaultBackup.parse(raw)
            var added = 0
            parsed.forEach { w ->
                if (dao.getItemById(w.item.id) == null) {
                    dao.replaceItemAndLinks(w.item, w.links)
                    added++
                }
            }
            ImportResult(added = added, skipped = parsed.size - added)
        }
    }

    /** Shrinks and stores up to [MAX_SAVE_IMAGES] pictures; returns the files that were written, in order. */
    private suspend fun saveImages(itemId: String, uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "screenshots").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        uris.take(MAX_SAVE_IMAGES).mapIndexedNotNull { index, uri ->
            compressImage(uri, File(dir, "$itemId-$stamp-$index.jpg"))
        }
    }

    private suspend fun deleteImageFiles(paths: List<String>) = withContext(Dispatchers.IO) {
        paths.forEach { runCatching { File(it).delete() } }
    }

    private fun compressImage(uri: Uri, outFile: File): String? = runCatching {
        val maxDim = 1080
        // First only read the size, so a huge screenshot is never loaded at full size.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return@runCatching null

        // Camera photos carry their rotation in a tag, so turn them upright before storing.
        val rotation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }
        val finished = if (scale < 1f || rotation != 0f) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        } else decoded

        FileOutputStream(outFile).use { fos -> finished.compress(Bitmap.CompressFormat.JPEG, 78, fos) }
        outFile.absolutePath
    }.getOrNull()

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
