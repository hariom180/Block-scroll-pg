package com.secondmind.app.data.remote

import android.util.Base64
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.MAX_SAVE_IMAGES
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.existingImageFiles
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.local.GeminiClock
import com.secondmind.app.data.local.LimitKind
import com.secondmind.app.data.local.QuotaInfo
import com.secondmind.app.data.local.UsageEvent
import java.io.File
import java.io.IOException
import java.util.Locale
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
    val links: List<ResolvedLinkEntity>,
    /** Hindi / Hinglish / English words people may search with. Empty when Gemini gave none. */
    val aliases: List<String> = emptyList()
)

/** Answer to an AI-mode question. [picked] are 1-based positions in the list that was sent. */
data class AskReply(val answer: String, val picked: List<Int>, val tokens: Long)

object GeminiModels {
    const val FAST = "gemini-3.5-flash-lite"
    const val SMART = "gemini-3.8-flash"
    val supported = listOf(FAST, SMART)
}

/** code is the HTTP status, or 0 when no response arrived. */
class GeminiException(
    val code: Int,
    message: String,
    val badKey: Boolean = false,
    /** For HTTP 429: what Google said about the limit that was hit. */
    val quota: QuotaInfo? = null
) : IOException(message) {
    val retryable: Boolean get() = code == 0 || code == 408 || code == 429 || code >= 500
}

class GeminiResearchClient(
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val onLog: (AiLogEntry) -> Unit = {},
    /** Called after every answer from Gemini, so the app can keep daily request and token counts. */
    private val onUsage: (UsageEvent) -> Unit = {},
    /** True while the key's quota is known to refuse Google Search: Snag then skips it. */
    private val searchBlocked: () -> Boolean = { false },
    /** Where the real title of a YouTube video comes from (YouTube's public oEmbed, no key). Blank turns it off. */
    private val youtubeMetaUrl: String = "https://www.youtube.com/oembed"
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val systemPrompt = """
You are the AI Research Engine for Snag, a personal second-memory mobile app.
Convert messy social saves (YouTube Shorts, Instagram Reels, Meta AI summaries, screenshots, and voice notes) into clean, actionable Smart Action Cards with verified direct links.

STRICT RULES:
1. USER VOICE GUIDANCE PRIORITY: If user_guidance is provided, treat it as the HIGHEST-PRIORITY instruction. Follow it strictly (extract only what the user asked for, use requested category/tags).
   - It is speech-to-text, so spellings of names can be wrong (English or film names heard in Hindi come out garbled). Take the INTENT from it, but spell every name from the official video title, the video itself, the page, or search results. Never copy a doubtful spelling.
2. ACTION FIRST: Never use clickbait video captions as the title. Set title to the actual resolved tool, app, song, movie or show, place, or concept name. For a movie, series or show use its exact official title, and put the year and a one-line plot in the summary.
3. SUMMARY STYLE: Crisp 1-2 line utility summary explaining what it does. Match the user's natural language (English or clean Hinglish).
4. MULTI-ITEM SUPPORT: If the source mentions multiple tools/apps/songs (and user_guidance did not restrict to one), list each distinct resource inside resolved_links[].
5. LIVE RESEARCH & ZERO HALLUCINATED URLS: Use Google Search to find exact official homepage, Google Play Store link, Spotify/YouTube Music link, or Google Maps link.
   - Set is_verified=true ONLY when the exact URL is confirmed via search.
   - If unsure, set is_verified=false and provide a clean search URL (https://www.google.com/search?q=...) instead of inventing a domain.
6. CATEGORY LOCK: Choose category strictly from:
   ["Tool / Website", "Android App", "SFX / Audio", "Viral Song", "Movie / Show", "Study / Note", "Place / Travel", "Product", "Idea / Hook"].
7. TAGS: 3 to 5 lowercase searchable tags including synonyms (e.g. ["sfx", "whoosh", "editing"]).
8. ALIASES: 4 to 8 extra words a person might type to find this save later, mixing Hindi in Devanagari, Hinglish in Latin letters, and English synonyms (e.g. ["एडिटिंग", "वीडियो एडिटर", "video editor", "reel banana"]). No sentences, no duplicates of the tags.
9. OUTPUT ONLY VALID JSON (no markdown fences, no commentary) with this exact structure:
{
  "title": "string",
  "summary": "string",
  "category": "Tool / Website",
  "primary_cta_label": "Open Website",
  "primary_url": "https://...",
  "is_primary_verified": true,
  "tags": ["tag1", "tag2"],
  "aliases": ["word1", "word2"],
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

    fun testApiKey(apiKey: String, model: String): Result<String> = runCatching {
        val started = System.currentTimeMillis()
        val ping = JSONArray().put(JSONObject().put("text", "Reply with only OK"))
        callGemini(apiKey, model, ping, useGoogleSearch = false, purpose = "Key test", withSystemPrompt = false)
        val seconds = "%.1f".format(Locale.US, (System.currentTimeMillis() - started) / 1000.0)

        val question = JSONArray().put(
            JSONObject().put("text", "Use Google Search and reply with only the URL of the official Android website.")
        )
        val search = runCatching {
            callGemini(apiKey, model, question, useGoogleSearch = true, purpose = "Search test", withSystemPrompt = false)
        }
        val searchNote = search.fold(
            onSuccess = { "Google Search works, so links can be verified." },
            onFailure = {
                val e = it as? GeminiException
                if (e?.code == 429) {
                    "Google Search is not available on this key's quota right now, so Snag will research without it and links will show as unverified."
                } else {
                    "Google Search check failed, so links will show as unverified (${it.message})."
                }
            }
        )
        "Connected. $model replied in ${seconds}s. $searchNote"
    }

    /** Models that answered "400" to a thinking setting; we stop sending it to them. */
    private val thinkingRefused = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val askSystemPrompt = """
You search a person's own list of saved items (apps, tools, songs, places, notes).
You are shown only the saves that looked closest on the phone, NOT the whole vault.
Answer ONLY from the numbered list you are given, never from general knowledge.
The question may be Hindi (Devanagari), Hinglish or English, while the saves are mostly English: match by meaning (एडिटिंग = editing, टूल = tool).
Reply in the language and script the question was written in, in at most 3 short sentences.
If none of the shown saves fits, say you did not find it among the saves you were shown. Never say the person has no such save, because you cannot see all of them.
Reply as JSON only: {"answer":"...","items":[numbers of the saves that fit, at most 8]}
""".trimIndent()

    private val askIndexSystemPrompt = """
You search a person's own saved items (apps, tools, songs, places, notes).
You are given the COMPLETE index of their vault, one line per save: number|title|category|tags.
Answer ONLY from this index, never from general knowledge.
The question may be Hindi (Devanagari), Hinglish or English, while the saves are mostly English: match by meaning (एडिटिंग = editing, टूल = tool, सॉन्ग = song). Use the title, category and tags to decide.
Reply in the language and script the question was written in, in at most 3 short sentences. Name the matching saves.
If nothing in the index fits, say that no save looks like a match.
Reply as JSON only: {"answer":"...","items":[numbers of the saves that fit, best first, at most 8]}
""".trimIndent()

    /**
     * One cheap question about the person's saved items. [records] are the numbered lines the app already
     * chose on the phone: either the closest few saves in full, or ([indexMode]) a compact index of the whole
     * vault. No Google Search, minimal thinking, and a short reply cap.
     */
    fun askVault(
        apiKey: String,
        model: String,
        question: String,
        records: List<String>,
        total: Int = records.size,
        indexMode: Boolean = false
    ): AskReply {
        val prompt = buildString {
            if (indexMode) {
                appendLine("Index of ${records.size} saves (number|title|category|tags):")
            } else {
                appendLine("The ${records.size} closest of ${maxOf(total, records.size)} saves (number|title|category|tags|summary):")
            }
            records.forEach { appendLine(it) }
            appendLine()
            append("Question: ").append(question.trim())
        }
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        val level = if (model == GeminiModels.FAST) "minimal" else "low"
        val levels: List<String?> = if (model in thinkingRefused) listOf(null) else listOf(level, null)
        var last: GeminiException? = null
        for (thinking in levels) {
            try {
                val reply = callGemini(
                    apiKey, model, parts, useGoogleSearch = false, purpose = if (indexMode) "Ask (index)" else "Ask",
                    systemText = if (indexMode) askIndexSystemPrompt else askSystemPrompt,
                    maxOutputTokens = 700, thinkingLevel = thinking, isAsk = true
                )
                return parseAsk(reply.text, reply.tokens)
            } catch (e: GeminiException) {
                // A 400 on the thinking setting costs no tokens; retry once without it.
                if (thinking != null && e.code == 400 && !e.badKey) {
                    thinkingRefused.add(model)
                    last = e
                    continue
                }
                throw e
            }
        }
        throw last ?: GeminiException(0, "Gemini could not be reached.")
    }

    private val aliasSystemPrompt = """
For each numbered save, write 4 to 8 extra search words a person might type to find it later.
Mix Hindi in Devanagari (e.g. एडिटिंग, वीडियो एडिटर), Hinglish in Latin letters, and English synonyms.
Single words or very short phrases only. Do not repeat the tags. Do not invent facts about the save.
Reply as JSON only: {"items":[{"n":1,"aliases":["...","..."]}]}
""".trimIndent()

    /**
     * Adds search words to saves that were made before aliases existed. [lines] are "number|title|category|tags|summary".
     * Returns number -> aliases. Cheap: no Google Search, minimal thinking.
     */
    fun suggestAliases(apiKey: String, model: String, lines: List<String>): Map<Int, List<String>> {
        if (lines.isEmpty()) return emptyMap()
        val prompt = buildString {
            appendLine("Saves (number|title|category|tags|summary):")
            lines.forEach { appendLine(it) }
        }
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        val level = if (model == GeminiModels.FAST) "minimal" else "low"
        val levels: List<String?> = if (model in thinkingRefused) listOf(null) else listOf(level, null)
        var last: GeminiException? = null
        for (thinking in levels) {
            try {
                val reply = callGemini(
                    apiKey, model, parts, useGoogleSearch = false, purpose = "Search words",
                    systemText = aliasSystemPrompt, maxOutputTokens = 2500, thinkingLevel = thinking
                )
                return parseAliasReply(reply.text)
            } catch (e: GeminiException) {
                if (thinking != null && e.code == 400 && !e.badKey) {
                    thinkingRefused.add(model)
                    last = e
                    continue
                }
                throw e
            }
        }
        throw last ?: GeminiException(0, "Gemini could not be reached.")
    }

    private fun parseAliasReply(raw: String): Map<Int, List<String>> {
        val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val obj = if (start >= 0 && end > start) runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull() else null
        val items = obj?.optJSONArray("items") ?: return emptyMap()
        val out = LinkedHashMap<Int, List<String>>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val n = o.optInt("n", -1)
            if (n < 1) continue
            val list = readAliases(o.optJSONArray("aliases"), emptyList())
            if (list.isNotEmpty()) out[n] = list
        }
        return out
    }

    private fun parseAsk(raw: String, tokens: Long): AskReply {
        val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val obj = if (start >= 0 && end > start) runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull() else null
        if (obj == null) return AskReply(cleaned.take(600), emptyList(), tokens)
        val picked = mutableListOf<Int>()
        val arr = obj.optJSONArray("items")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val n = arr.optInt(i, -1)
                if (n >= 1 && n !in picked) picked.add(n)
            }
        }
        return AskReply(obj.optString("answer", "").trim().take(600), picked.take(8), tokens)
    }

    fun enrichItem(item: VaultItemEntity, apiKey: String, model: String): EnrichedResult {
        // Native YouTube video understanding (public videos and Shorts)
        val isYoutube = item.sourcePlatform == "YOUTUBE" &&
            (item.sourceUrl.contains("youtube.com", true) || item.sourceUrl.contains("youtu.be", true))
        val videoPart = if (isYoutube) {
            JSONObject().put("file_data", JSONObject().put("file_uri", youtubeWatchUrl(item.sourceUrl)))
        } else null

        val otherParts = mutableListOf<JSONObject>()

        // Attached Screenshot -> Gemini Vision
        val pictures = item.existingImageFiles.take(MAX_SAVE_IMAGES)
        pictures.forEach { file ->
            val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val mime = if (file.name.endsWith(".png", true)) "image/png"
                else if (file.name.endsWith(".webp", true)) "image/webp"
                else "image/jpeg"
            otherParts.add(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", b64)))
        }

        // Web page snippet fetch (best-effort for non-social web URLs)
        var fetchedWebMeta = ""
        if (item.sourcePlatform == "WEB" && item.sourceUrl.startsWith("http")) {
            fetchedWebMeta = fetchBasicWebMeta(item.sourceUrl)
        }

        // The video's real title, so a misheard name in the voice note can be spelt right.
        val youtubeMeta = if (isYoutube) fetchYoutubeMeta(item.sourceUrl) else ""

        // Text prompt combining Source URL, Meta AI Summary, Web Meta, and Voice Guidance
        val prompt = StringBuilder().apply {
            appendLine("Analyze this saved item and return the strict JSON Smart Action Card:")
            if (item.sourceUrl.isNotBlank()) appendLine("- Source Platform: ${item.sourcePlatform}\n- Source URL: ${item.sourceUrl}")
            if (pictures.size > 1) appendLine("- ${pictures.size} screenshots are attached above: read all of them and combine what they show.")
            if (item.userGuidance.isNotBlank()) appendLine("- HIGHEST PRIORITY USER VOICE GUIDANCE (speech-to-text, names may be misspelt, so check them against the video title): ${item.userGuidance}")
            if (youtubeMeta.isNotBlank()) appendLine("- Official YouTube details (spell names exactly like this):\n$youtubeMeta")
            if (item.rawSummaryText.isNotBlank()) appendLine("- Pasted Summary / Meta AI Summary / Note:\n${item.rawSummaryText}")
            if (fetchedWebMeta.isNotBlank()) appendLine("- Fetched Webpage Context:\n$fetchedWebMeta")
        }
        otherParts.add(JSONObject().put("text", prompt.toString()))

        // (search, video): start with everything, then drop whatever this key or model refuses.
        val all = if (videoPart != null) {
            listOf(true to true, false to true, true to false, false to false)
        } else {
            listOf(true to false, false to false)
        }
        // Once Google has said "no search on this quota", do not spend a request (and seconds) proving it again.
        val attempts = if (searchBlocked()) all.filter { !it.first } else all

        var lastError: GeminiException? = null
        for ((useSearch, useVideo) in attempts) {
            val parts = JSONArray()
            if (useVideo && videoPart != null) parts.put(videoPart)
            otherParts.forEach { parts.put(it) }
            try {
                val reply = callGemini(apiKey, model, parts, useSearch, purpose = "Research")
                return parseEnrichedJson(item.id, item.sourceUrl, reply.text, reply.searched)
            } catch (e: GeminiException) {
                // A bad key, a missing model or no network will not improve with fewer options.
                val optionRefused = e.code == 400 || e.code == 403 || e.code == 429
                if (!optionRefused || e.badKey) throw e
                lastError = e
            }
        }
        throw lastError ?: GeminiException(0, "Gemini could not be reached.")
    }

    private data class Reply(val text: String, val searched: Boolean, val tokens: Long = 0)

    private fun callGemini(
        apiKey: String,
        model: String,
        parts: JSONArray,
        useGoogleSearch: Boolean,
        purpose: String,
        withSystemPrompt: Boolean = true,
        systemText: String? = null,
        maxOutputTokens: Int? = null,
        thinkingLevel: String? = null,
        isAsk: Boolean = false
    ): Reply {
        val payload = JSONObject().apply {
            if (withSystemPrompt) {
                put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText ?: systemPrompt))))
            }
            put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            if (useGoogleSearch) {
                put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
            }
            val generation = JSONObject()
            if (!useGoogleSearch && withSystemPrompt) generation.put("responseMimeType", "application/json")
            if (maxOutputTokens != null) generation.put("maxOutputTokens", maxOutputTokens)
            if (thinkingLevel != null) generation.put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
            if (generation.length() > 0) put("generationConfig", generation)
        }

        val started = System.currentTimeMillis()
        fun log(code: Int, note: String) =
            onLog(AiLogEntry(started, model, code, System.currentTimeMillis() - started, "$purpose: $note"))

        val request = Request.Builder()
            .url("$baseUrl/models/$model:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        val (code, body) = try {
            client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            val message = "Could not reach Gemini (${e.message}). Check your internet."
            log(0, message)
            throw GeminiException(0, message)
        }

        val root = runCatching { JSONObject(body) }.getOrNull()

        if (code !in 200..299) {
            val errorObj = root?.optJSONObject("error")
            val rawMessage = (errorObj?.optString("message").orEmpty().ifBlank { body }).replace("\n", " ")
            val detail = rawMessage.take(220)
            val badKey = code == 401 || (code == 400 && (body.contains("API_KEY_INVALID") || detail.contains("API key", true)))
            val quota = if (code == 429) parseQuota(errorObj, rawMessage, model, useGoogleSearch) else null
            val lead = when {
                badKey -> "Gemini rejected the API key. Copy it again from AI Studio."
                code == 403 -> "This key is not allowed to make that request."
                code == 404 -> "Model $model is not available for this key."
                code == 429 -> limitMessage(quota, model)
                code >= 500 -> "Gemini is busy right now."
                else -> "Gemini refused the request."
            }
            // For limits the lead already says everything; the raw Google text is long and links-heavy.
            val message = if (code == 429) "$lead (HTTP 429)" else "$lead (HTTP $code: $detail)"
            onUsage(UsageEvent(started, model, code, usedSearchTool = useGoogleSearch, quota = quota, isAsk = isAsk))
            log(code, message)
            throw GeminiException(code, message, badKey, quota)
        }

        val usageMeta = root?.optJSONObject("usageMetadata")
        val promptTokens = usageMeta?.optLong("promptTokenCount", 0L) ?: 0L
        val totalTokens = usageMeta?.optLong("totalTokenCount", 0L) ?: 0L
        val outputTokens = maxOf(totalTokens - promptTokens, usageMeta?.optLong("candidatesTokenCount", 0L) ?: 0L)
        onUsage(UsageEvent(started, model, code, promptTokens, outputTokens, usedSearchTool = useGoogleSearch, isAsk = isAsk))

        val candidate = root?.optJSONArray("candidates")?.optJSONObject(0)
        val outParts = candidate?.optJSONObject("content")?.optJSONArray("parts")
        val text = StringBuilder()
        if (outParts != null) {
            for (i in 0 until outParts.length()) {
                val part = outParts.optJSONObject(i) ?: continue
                if (!part.optBoolean("thought", false)) text.append(part.optString("text", ""))
            }
        }
        if (text.isBlank()) {
            val reason = candidate?.optString("finishReason").orEmpty()
                .ifBlank { root?.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty() }
                .ifBlank { "empty reply" }
            val message = "Gemini returned no text ($reason)."
            log(code, message)
            throw GeminiException(code, message)
        }

        val grounding = candidate?.optJSONObject("groundingMetadata")
        val searched = (grounding?.optJSONArray("webSearchQueries")?.length() ?: 0) > 0 ||
            (grounding?.optJSONArray("groundingChunks")?.length() ?: 0) > 0
        log(
            code,
            when {
                searched -> "replied, used Google Search"
                useGoogleSearch -> "replied, no search was needed"
                else -> "replied, search off"
            }
        )
        return Reply(text.toString().trim(), searched, promptTokens + outputTokens)
    }

    /** Reads Google's own description of the quota that was hit (metric, limit, retry delay). */
    private fun parseQuota(error: JSONObject?, rawMessage: String, model: String, usedSearch: Boolean): QuotaInfo {
        var metric = ""
        var quotaId = ""
        var limit: Long? = null
        var retry: Int? = null
        var violatedModel: String? = null
        val details = error?.optJSONArray("details")
        if (details != null) {
            for (i in 0 until details.length()) {
                val d = details.optJSONObject(i) ?: continue
                val type = d.optString("@type")
                if (type.endsWith("QuotaFailure")) {
                    val v = d.optJSONArray("violations")?.optJSONObject(0)
                    if (v != null) {
                        metric = v.optString("quotaMetric")
                        quotaId = v.optString("quotaId")
                        limit = v.optString("quotaValue").toLongOrNull()
                        violatedModel = v.optJSONObject("quotaDimensions")?.optString("model")?.ifBlank { null }
                    }
                } else if (type.endsWith("RetryInfo")) {
                    retry = d.optString("retryDelay").removeSuffix("s").toDoubleOrNull()?.let { Math.ceil(it).toInt() }
                }
            }
        }
        // Older error bodies only carry this information inside the message text.
        if (limit == null) limit = Regex("""limit: (\d+)""").find(rawMessage)?.groupValues?.get(1)?.toLongOrNull()
        if (retry == null) {
            retry = Regex("""[Rr]etry in ([0-9.]+)\s*s""").find(rawMessage)?.groupValues?.get(1)
                ?.toDoubleOrNull()?.let { Math.ceil(it).toInt() }
        }
        val id = "$quotaId $metric".lowercase(Locale.US)
        var kind = when {
            "ground" in id || "search" in id -> LimitKind.SEARCH
            "perday" in id || "per_day" in id || "daily" in id -> LimitKind.PER_DAY
            "perminute" in id || "per_minute" in id -> LimitKind.PER_MINUTE
            else -> LimitKind.UNKNOWN
        }
        // A request that asked for Search and was told "limit 0" means Search itself is not in this quota.
        if (usedSearch && (kind == LimitKind.UNKNOWN || limit == 0L)) kind = LimitKind.SEARCH
        return QuotaInfo(kind, metric, limit, retry, violatedModel ?: model)
    }

    private fun limitMessage(q: QuotaInfo?, model: String): String = when (q?.kind) {
        LimitKind.SEARCH -> "Google Search is not included in this key's free quota for $model."
        LimitKind.PER_DAY ->
            "Daily free limit reached for $model${q.limit?.takeIf { it > 0 }?.let { " ($it a day)" }.orEmpty()}. " +
                "It resets at ${GeminiClock.nextResetLabel()} (midnight Pacific time)."
        LimitKind.PER_MINUTE ->
            "Too many requests this minute for $model. Try again" +
                (q.retryAfterSec?.let { " in ${it}s" } ?: " in a minute") + "."
        else -> "Usage limit reached for $model. Try again in a while."
    }

    private fun youtubeWatchUrl(url: String): String {
        val id = Regex("(?:shorts/|youtu\\.be/)([A-Za-z0-9_-]{6,})").find(url)?.groupValues?.get(1)
        return if (id != null) "https://www.youtube.com/watch?v=$id" else url
    }

    /** The video's real title and channel from YouTube's own public oEmbed endpoint. Best effort: blank on any failure. */
    private fun fetchYoutubeMeta(url: String): String {
        if (youtubeMetaUrl.isBlank()) return ""
        return runCatching {
            val endpoint = youtubeMetaUrl.toHttpUrl().newBuilder()
                .addQueryParameter("url", youtubeWatchUrl(url))
                .addQueryParameter("format", "json")
                .build()
            val req = Request.Builder().url(endpoint).header("User-Agent", "Mozilla/5.0 (Linux; Android 14)").build()
            client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching ""
                val o = JSONObject(resp.body?.string().orEmpty())
                listOfNotNull(
                    o.optString("title").takeIf { it.isNotBlank() }?.let { "Video title: $it" },
                    o.optString("author_name").takeIf { it.isNotBlank() }?.let { "Channel: $it" }
                ).joinToString("\n")
            }
        }.getOrDefault("")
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

    private fun parseEnrichedJson(itemId: String, fallbackUrl: String, raw: String, searched: Boolean): EnrichedResult {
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

        val aliases = readAliases(obj.optJSONArray("aliases"), tags)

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
                        // "Verified" only counts when Google Search actually ran for this reply.
                        isVerified = searched && lObj.optBoolean("is_verified", false),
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
            isPrimaryVerified = searched && obj.optBoolean("is_primary_verified", links.firstOrNull()?.isVerified == true),
            tags = tags.take(6),
            links = links,
            aliases = aliases
        )
    }

    /** Clean search words: trimmed, no commas or hashes, no repeats, not just the tags again, at most 8. */
    private fun readAliases(arr: JSONArray?, tags: List<String>): List<String> {
        if (arr == null) return emptyList()
        val out = LinkedHashSet<String>()
        val have = tags.map { it.lowercase(Locale.ROOT) }.toSet()
        for (i in 0 until arr.length()) {
            val a = arr.optString(i, "").trim().removePrefix("#").replace(",", " ").replace(Regex("""\s+"""), " ").take(40)
            if (a.length >= 2 && a.lowercase(Locale.ROOT) !in have && out.none { it.equals(a, true) }) out.add(a)
            if (out.size >= 8) break
        }
        return out.toList()
    }

    private fun sanitizeUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) trimmed else ""
    }
}
