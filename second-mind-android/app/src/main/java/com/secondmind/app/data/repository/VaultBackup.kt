package com.secondmind.app.data.repository

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/** How many saves an import added and how many it left alone because they were already there. */
data class ImportResult(val added: Int, val skipped: Int)

/**
 * The backup file: a JSON list of saves, with their links and tags. Plain code so it can be tested without a phone.
 * Everything read back is checked, so a damaged or foreign file cannot put odd values into the vault.
 */
object VaultBackup {
    /** A real backup is far smaller; this only stops an unrelated huge file from being read into memory. */
    const val MAX_CHARS = 20_000_000

    private val platforms = setOf("YOUTUBE", "INSTAGRAM", "WEB", "SCREENSHOT", "TEXT", "META_AI")
    private val linkTypes = setOf("WEBSITE", "ANDROID_APP", "SONG", "PLACE", "PRODUCT", "SOURCE", "GITHUB", "MOVIE")

    fun toJson(items: List<VaultItemWithLinks>): String {
        val arr = JSONArray()
        items.forEach { wrapper ->
            val i = wrapper.item
            arr.put(JSONObject().apply {
                put("id", i.id)
                put("title", i.title)
                put("summary", i.summary)
                put("category", i.category)
                put("primary_url", i.primaryUrl)
                put("primary_cta_label", i.primaryCtaLabel)
                put("is_primary_verified", i.isPrimaryVerified)
                put("source_url", i.sourceUrl)
                put("source_platform", i.sourcePlatform)
                put("user_guidance", i.userGuidance)
                put("raw_summary_text", i.rawSummaryText)
                put("tags", JSONArray(i.tagList()))
                put("aliases", JSONArray(i.aliasList()))
                put("pinned", i.isPinned)
                put("created_at", i.createdAt)
                put("updated_at", i.updatedAt)
                put("links", JSONArray().apply {
                    wrapper.links.forEach { l ->
                        put(JSONObject().apply {
                            put("label", l.label)
                            put("description", l.description)
                            put("entity_type", l.entityType)
                            put("url", l.url)
                            put("cta_label", l.ctaLabel)
                            put("verified", l.isVerified)
                            put("sort_order", l.sortOrder)
                        })
                    }
                })
            })
        }
        return arr.toString(2)
    }

    /** Reads a backup. Throws [IllegalArgumentException] with a plain message when the file is not one. */
    fun parse(raw: String, now: Long = System.currentTimeMillis()): List<VaultItemWithLinks> {
        val text = raw.trim().removePrefix("\uFEFF")
        require(text.length <= MAX_CHARS) { "This file is too large to be a Snag backup." }
        val notBackup = "This file is not a Snag backup."
        val arr = try {
            when {
                text.startsWith("[") -> JSONArray(text)
                text.startsWith("{") -> JSONObject(text).optJSONArray("items") ?: throw IllegalArgumentException(notBackup)
                else -> throw IllegalArgumentException(notBackup)
            }
        } catch (e: JSONException) {
            throw IllegalArgumentException(notBackup)
        }

        val seen = HashSet<String>()
        val out = ArrayList<VaultItemWithLinks>()
        for (n in 0 until arr.length()) {
            val o = arr.optJSONObject(n) ?: continue
            val id = str(o, "id").trim().take(80).ifBlank { UUID.randomUUID().toString() }
            if (!seen.add(id)) continue

            val summary = str(o, "summary").trim().take(8_000)
            val sourceUrl = cleanUrl(str(o, "source_url"))
            val rawSummary = str(o, "raw_summary_text").take(20_000)
            val guidance = str(o, "user_guidance").take(2_000)
            val title = str(o, "title").trim().take(300)
            if (title.isBlank() && summary.isBlank() && sourceUrl.isBlank() && rawSummary.isBlank() && guidance.isBlank()) continue

            val tags = LinkedHashSet<String>()
            o.optJSONArray("tags")?.let { t ->
                for (k in 0 until t.length()) {
                    val tag = t.optString(k, "").trim().removePrefix("#").replace(",", " ").take(40)
                    if (tag.isNotEmpty() && tags.size < 30) tags.add(tag)
                }
            }

            // Optional: backups made before search words existed simply have none.
            val aliases = LinkedHashSet<String>()
            o.optJSONArray("aliases")?.let { t ->
                for (k in 0 until t.length()) {
                    val alias = t.optString(k, "").trim().removePrefix("#").replace(",", " ").take(40)
                    if (alias.isNotEmpty() && aliases.size < 12) aliases.add(alias)
                }
            }

            val created = o.optLong("created_at", now).takeIf { it > 0 } ?: now
            val updated = o.optLong("updated_at", created).takeIf { it > 0 } ?: created
            val category = str(o, "category").takeIf { it in VaultCategories.all } ?: VaultCategories.TOOL
            val platform = str(o, "source_platform").uppercase().takeIf { it in platforms } ?: "WEB"
            // Research is not rerun on import: a save with a summary is ready, one without can be retried by hand.
            val ready = summary.isNotBlank()

            val item = VaultItemEntity(
                id = id,
                sourceUrl = sourceUrl,
                sourcePlatform = platform,
                rawSummaryText = rawSummary,
                userGuidance = guidance,
                localScreenshotPath = null,
                title = title.ifBlank { "Untitled save" },
                summary = summary,
                category = category,
                primaryCtaLabel = str(o, "primary_cta_label").trim().take(40).ifBlank { "Open Link" },
                primaryUrl = cleanUrl(str(o, "primary_url")),
                isPrimaryVerified = o.optBoolean("is_primary_verified", false),
                tagsCsv = tags.joinToString(","),
                aliases = aliases.joinToString(","),
                status = if (ready) ItemStatus.READY else ItemStatus.FAILED,
                errorMessage = if (ready) "" else "Imported before research finished. Tap retry to research it again.",
                isPinned = o.optBoolean("pinned", false),
                createdAt = created,
                updatedAt = updated
            )

            val links = ArrayList<ResolvedLinkEntity>()
            o.optJSONArray("links")?.let { l ->
                for (k in 0 until l.length()) {
                    val lo = l.optJSONObject(k) ?: continue
                    val url = cleanUrl(str(lo, "url"))
                    if (url.isBlank() || links.size >= 30) continue
                    links.add(
                        ResolvedLinkEntity(
                            itemId = id,
                            label = str(lo, "label").trim().take(120).ifBlank { url },
                            description = str(lo, "description").trim().take(500),
                            entityType = str(lo, "entity_type").uppercase().takeIf { it in linkTypes } ?: "WEBSITE",
                            url = url,
                            ctaLabel = str(lo, "cta_label").trim().take(40).ifBlank { "Open" },
                            isVerified = lo.optBoolean("verified", lo.optBoolean("is_verified", false)),
                            sortOrder = lo.optInt("sort_order", k)
                        )
                    )
                }
            }
            out.add(VaultItemWithLinks(item, links))
        }
        require(out.isNotEmpty() || arr.length() == 0) { "No saves could be read from this file." }
        return out
    }

    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")

    /** Only web links are kept, so a backup cannot smuggle in other kinds of addresses. */
    private fun cleanUrl(value: String): String {
        val t = value.trim()
        return if (t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)) t.take(2_000) else ""
    }
}
