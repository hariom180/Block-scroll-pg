package com.secondmind.app.data.remote

import android.util.Base64
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class EnrichedResult(
    val title: String,
    val summary: String,
    val category: String,
    val primaryCtaLabel: String,
    val primaryUrl: String,
    val isPrimaryVerified: Boolean,
    val tags: List<String>,
    val links: List<ResolvedLinkEntity>
)

class GeminiResearchClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val systemPrompt = """
You are the AI Research Engine for a personal Second Mind mobile app.
Convert messy social saves (YouTube Shorts, Instagram Reels, Meta AI summaries, screenshots, and voice notes) into clean, actionable Smart Action Cards with verified direct links.

STRICT RULES:
1. USER VOICE GUIDANCE PRIORITY: If user_guidance is provided, treat it as the HIGHEST-PRIORITY instruction. Follow it strictly (extract only what the user asked for, use requested category/tags).
2. ACTION FIRST: Never use clickbait video captions as the title. Set title to the actual resolved tool, app, song, place, or concept name.
3. SUMMARY STYLE: Crisp 1-2 line utility summary explaining what it does. Match the user's natural language (English or clean Hinglish).
4. MULTI-ITEM SUPPORT: If the source mentions multiple tools/apps/songs (and user_guidance did not restrict to one), list each distinct resource inside resolved_links[].
5. LIVE RESEARCH & ZERO HALLUCINATED URLS: Use Google Search to find exact official homepage, Google Play Store link, Spotify/YouTube Music link, or Google Maps link.
   - Set is_verified=true ONLY when the exact URL is confirmed via search.
   - If unsure, set is_verified=false and provide a clean search URL (https://www.google.com/search?q=...) instead of inventing a domain.
6. CATEGORY LOCK: Choose category strictly from:
   ["Tool / Website", "Android App", "SFX / Audio", "Viral Song", "Study / Note", "Place / Travel", "Product", "Idea / Hook"].
7. TAGS: 3 to 5 lowercase searchable tags including synonyms (e.g. ["sfx", "whoosh", "editing"]).
8. OUTPUT ONLY VALID JSON (no markdown fences, no commentary) with this exact structure:
{
  "title": "string",
  "summary": "string",
  "category": "Tool / Website",
  "primary_cta_label": "Open Website",
  "primary_url": "https://...",
  "is_primary_verified": true,
  "tags": ["tag1", "tag2"],
  "resolved_links": [
    {
      "label": "Tool Name",
      "description": "1-line description",
      "entity_type": "WEBSITE",
      "url": "https://...",
      "cta_label": "Open",
      "is_verified": true
    }
  ]
}
""".trimIndent()

    fun testApiKey(apiKey: String, model: String): Result<String> {
        return runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply with only OK")))
                ))
            }
            val req = Request.Builder().url(url).post(bodyJson.toString().toRequestBody(jsonMedia)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    error("HTTP ${resp.code}: ${err.take(180)}")
                }
                "Connected to $model"
            }
        }
    }

    fun enrichItem(item: VaultItemEntity, apiKey: String, model: String): EnrichedResult {
        val parts = JSONArray()

        // 1. Native YouTube URL video understanding (public YouTube videos/Shorts)
        val isYoutube = item.sourcePlatform == "YOUTUBE" &&
            (item.sourceUrl.contains("youtube.com", true) || item.sourceUrl.contains("youtu.be", true))
        if (isYoutube) {
            parts.put(
                JSONObject().put(
                    "file_data",
                    JSONObject().put("file_uri", item.sourceUrl)
                )
            )
        }

        // 2. Attached Screenshot -> Gemini Vision
        if (!item.localScreenshotPath.isNullOrBlank()) {
            val file = File(item.localScreenshotPath)
            if (file.exists() && file.length() > 0) {
                val bytes = file.readBytes()
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val mime = if (file.name.endsWith(".png", true)) "image/png"
                    else if (file.name.endsWith(".webp", true)) "image/webp"
                    else "image/jpeg"
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", mime).put("data", b64)
                    )
                )
            }
        }

        // 3. Web page snippet fetch (best-effort for non-social web URLs)
        var fetchedWebMeta = ""
        if (item.sourcePlatform == "WEB" && item.sourceUrl.startsWith("http")) {
            fetchedWebMeta = fetchBasicWebMeta(item.sourceUrl)
        }

        // 4. Text prompt combining Source URL, Meta AI Summary, Web Meta, and Voice Guidance
        val promptBuilder = StringBuilder().apply {
            appendLine("Analyze this saved item and return the strict JSON Smart Action Card:")
            if (item.sourceUrl.isNotBlank()) appendLine("- Source Platform: ${item.sourcePlatform}\n- Source URL: ${item.sourceUrl}")
            if (item.userGuidance.isNotBlank()) appendLine("- HIGHEST PRIORITY USER VOICE GUIDANCE: ${item.userGuidance}")
            if (item.rawSummaryText.isNotBlank()) appendLine("- Pasted Summary / Meta AI Summary / Note:\n${item.rawSummaryText}")
            if (fetchedWebMeta.isNotBlank()) appendLine("- Fetched Webpage Context:\n$fetchedWebMeta")
        }
        parts.put(JSONObject().put("text", promptBuilder.toString()))

        // Try first with Live Google Search Grounding enabled; fallback to standard call if model/tier rejects tools
        val rawResponse = try {
            callGemini(apiKey, model, parts, useGoogleSearch = true)
        } catch (e: Exception) {
            callGemini(apiKey, model, parts, useGoogleSearch = false)
        }

        return parseEnrichedJson(item.id, item.sourceUrl, rawResponse)
    }

    private fun callGemini(apiKey: String, model: String, parts: JSONArray, useGoogleSearch: Boolean): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            if (useGoogleSearch) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
            put("generationConfig", JSONObject().put("temperature", 0.2))
        }

        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        client.newCall(req).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("Gemini API error ${resp.code}: ${respBody.take(240)}")
            }
            val root = JSONObject(respBody)
            val candidates = root.optJSONArray("candidates") ?: error("No candidates returned")
            val content = candidates.getJSONObject(0).getJSONObject("content")
            val outParts = content.getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until outParts.length()) {
                val t = outParts.getJSONObject(i).optString("text", "")
                if (t.isNotBlank()) sb.append(t)
            }
            return sb.toString().trim()
        }
    }

    private fun fetchBasicWebMeta(targetUrl: String): String {
        return runCatching {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching ""
                val html = resp.body?.string()?.take(18000).orEmpty()
                val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                val desc = Regex("""<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                listOfNotNull(
                    title.takeIf { it.isNotBlank() }?.let { "Title: $it" },
                    desc.takeIf { it.isNotBlank() }?.let { "Description: $it" }
                ).joinToString("\n")
            }
        }.getOrDefault("")
    }

    private fun parseEnrichedJson(itemId: String, fallbackUrl: String, raw: String): EnrichedResult {
        val cleaned = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        val jsonStr = if (startIdx >= 0 && endIdx > startIdx) cleaned.substring(startIdx, endIdx + 1) else cleaned

        val obj = JSONObject(jsonStr)
        val rawCategory = obj.optString("category", VaultCategories.TOOL)
        val safeCategory = if (rawCategory in VaultCategories.all) rawCategory else VaultCategories.TOOL

        val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
        val tags = mutableListOf<String>()
        for (i in 0 until tagsArr.length()) {
            val t = tagsArr.optString(i).trim().removePrefix("#")
            if (t.isNotEmpty()) tags.add(t)
        }

        val linksArr = obj.optJSONArray("resolved_links") ?: JSONArray()
        val links = mutableListOf<ResolvedLinkEntity>()
        for (i in 0 until linksArr.length()) {
            val lObj = linksArr.optJSONObject(i) ?: continue
            val safeUrl = sanitizeUrl(lObj.optString("url", ""))
            if (safeUrl.isNotBlank()) {
                links.add(
                    ResolvedLinkEntity(
                        id = UUID.randomUUID().toString(),
                        itemId = itemId,
                        label = lObj.optString("label", "Direct Link").ifBlank { "Direct Link" },
                        description = lObj.optString("description", ""),
                        entityType = lObj.optString("entity_type", "WEBSITE"),
                        url = safeUrl,
                        ctaLabel = lObj.optString("cta_label", "Open").ifBlank { "Open" },
                        isVerified = lObj.optBoolean("is_verified", false),
                        sortOrder = i
                    )
                )
            }
        }

        val primaryUrl = sanitizeUrl(obj.optString("primary_url", ""))
            .ifBlank { links.firstOrNull()?.url ?: sanitizeUrl(fallbackUrl) }

        return EnrichedResult(
            title = obj.optString("title", "Saved Resource").ifBlank { "Saved Resource" },
            summary = obj.optString("summary", ""),
            category = safeCategory,
            primaryCtaLabel = obj.optString("primary_cta_label", "Open Link").ifBlank { "Open Link" },
            primaryUrl = primaryUrl,
            isPrimaryVerified = obj.optBoolean("is_primary_verified", links.firstOrNull()?.isVerified == true),
            tags = tags.take(6),
            links = links
        )
    }

    private fun sanitizeUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) trimmed else ""
    }
}
