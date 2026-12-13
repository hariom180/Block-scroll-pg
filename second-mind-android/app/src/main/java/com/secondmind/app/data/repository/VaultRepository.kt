package com.secondmind.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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

    fun enqueueEnrich(itemId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<EnrichItemWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(EnrichItemWorker.KEY_ITEM_ID to itemId))
            .build()
        WorkManager.getInstance(context).enqueue(req)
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

    suspend fun seedDemoDataIfEmpty() {
        if (prefs.isSeeded() || dao.countItems() > 0) return
        val now = System.currentTimeMillis()

        val id1 = UUID.randomUUID().toString()
        dao.replaceItemAndLinks(
            VaultItemEntity(
                id = id1,
                sourceUrl = "https://youtube.com/shorts/demo1",
                sourcePlatform = "YOUTUBE",
                title = "ElevenLabs Sound Effects",
                summary = "Text prompt se free cinematic whoosh, riser aur video editing SFX generate karne ka AI tool.",
                category = VaultCategories.SFX,
                primaryCtaLabel = "Open Website",
                primaryUrl = "https://elevenlabs.io/sound-effects",
                isPrimaryVerified = true,
                tagsCsv = "sfx,whoosh,editing",
                status = ItemStatus.READY,
                createdAt = now - 1000L
            ),
            listOf(
                ResolvedLinkEntity(
                    itemId = id1,
                    label = "ElevenLabs Sound Effects",
                    description = "Generate custom cinematic SFX from text prompts.",
                    entityType = "WEBSITE",
                    url = "https://elevenlabs.io/sound-effects",
                    ctaLabel = "Open",
                    isVerified = true,
                    sortOrder = 0
                )
            )
        )

        val id2 = UUID.randomUUID().toString()
        dao.replaceItemAndLinks(
            VaultItemEntity(
                id = id2,
                sourceUrl = "https://instagram.com/reel/demo2",
                sourcePlatform = "INSTAGRAM",
                userGuidance = "Is reel ka background slowed song ka Spotify link nikaal dena",
                title = "Jhol — Maanu & Annural Khalid (Slowed)",
                summary = "Trending aesthetic reel audio — viral transition beat drop at 0:42.",
                category = VaultCategories.SONG,
                primaryCtaLabel = "Listen on Spotify",
                primaryUrl = "https://open.spotify.com/search/Jhol%20Maanu%20Annural%20Khalid",
                isPrimaryVerified = true,
                tagsCsv = "viral-audio,reels,aesthetic",
                status = ItemStatus.READY,
                createdAt = now - 2000L
            ),
            listOf(
                ResolvedLinkEntity(
                    itemId = id2,
                    label = "Jhol — Maanu & Annural Khalid",
                    description = "Listen directly on Spotify.",
                    entityType = "SONG",
                    url = "https://open.spotify.com/search/Jhol%20Maanu%20Annural%20Khalid",
                    ctaLabel = "Listen",
                    isVerified = true,
                    sortOrder = 0
                )
            )
        )

        val id3 = UUID.randomUUID().toString()
        dao.replaceItemAndLinks(
            VaultItemEntity(
                id = id3,
                sourceUrl = "https://instagram.com/reel/demo3",
                sourcePlatform = "INSTAGRAM",
                rawSummaryText = "Meta AI Summary: This reel highlights 3 free AI websites for video creators — Remove.bg for instant background removal, CapCut Web for browser captions, and Kling AI for short AI B-roll clips.",
                userGuidance = "Teeno websites ke direct links nikaal do, aur video editing mein tag karna",
                title = "3 Free AI Websites for Video Creators",
                summary = "Remove.bg, CapCut Web aur Kling AI — background removal aur AI B-roll ke liye.",
                category = VaultCategories.TOOL,
                primaryCtaLabel = "Open 3 Links",
                primaryUrl = "https://www.remove.bg",
                isPrimaryVerified = true,
                tagsCsv = "ai-tools,video-editing,free",
                status = ItemStatus.READY,
                createdAt = now - 3000L
            ),
            listOf(
                ResolvedLinkEntity(
                    itemId = id3,
                    label = "Remove.bg",
                    description = "Photo ya frame ka background ek click mein hatao.",
                    entityType = "WEBSITE",
                    url = "https://www.remove.bg",
                    ctaLabel = "Open",
                    isVerified = true,
                    sortOrder = 0
                ),
                ResolvedLinkEntity(
                    itemId = id3,
                    label = "CapCut Web",
                    description = "Browser mein edit karo: trim, auto captions, export.",
                    entityType = "WEBSITE",
                    url = "https://www.capcut.com",
                    ctaLabel = "Open",
                    isVerified = true,
                    sortOrder = 1
                ),
                ResolvedLinkEntity(
                    itemId = id3,
                    label = "Kling AI",
                    description = "Text ya image se short AI B-roll clips banao.",
                    entityType = "WEBSITE",
                    url = "https://klingai.com",
                    ctaLabel = "Open",
                    isVerified = true,
                    sortOrder = 2
                )
            )
        )

        val id4 = UUID.randomUUID().toString()
        dao.replaceItemAndLinks(
            VaultItemEntity(
                id = id4,
                sourceUrl = "https://instagram.com/reel/demo4",
                sourcePlatform = "INSTAGRAM",
                title = "Roastery Coffee House, Jaipur",
                summary = "Aesthetic courtyard cafe for laptop work and signature cold brew.",
                category = VaultCategories.PLACE,
                primaryCtaLabel = "Open Maps",
                primaryUrl = "https://maps.google.com/?q=Roastery+Coffee+House+Jaipur",
                isPrimaryVerified = true,
                tagsCsv = "jaipur,cafe,travel",
                status = ItemStatus.READY,
                createdAt = now - 4000L
            ),
            listOf(
                ResolvedLinkEntity(
                    itemId = id4,
                    label = "Roastery Coffee House, Jaipur",
                    description = "Open location directly in Google Maps.",
                    entityType = "PLACE",
                    url = "https://maps.google.com/?q=Roastery+Coffee+House+Jaipur",
                    ctaLabel = "Maps",
                    isVerified = true,
                    sortOrder = 0
                )
            )
        )

        val id5 = UUID.randomUUID().toString()
        dao.replaceItemAndLinks(
            VaultItemEntity(
                id = id5,
                sourceUrl = "",
                sourcePlatform = "SCREENSHOT",
                userGuidance = "Class 12 Physics revision ke liye save kar lo",
                title = "Ray Optics — Lens Maker Formula",
                summary = "Sign convention rules aur convex/concave lens derivation quick revision.",
                category = VaultCategories.STUDY,
                primaryCtaLabel = "View Note",
                primaryUrl = "",
                isPrimaryVerified = false,
                tagsCsv = "physics,class12,revision",
                status = ItemStatus.READY,
                createdAt = now - 5000L
            ),
            emptyList()
        )

        prefs.markSeeded()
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
