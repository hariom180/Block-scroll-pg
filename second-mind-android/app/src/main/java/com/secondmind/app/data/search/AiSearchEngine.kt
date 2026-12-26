package com.secondmind.app.data.search

import com.secondmind.app.data.local.UserSettings
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.remote.GeminiResearchClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.Locale

data class AiAnswer(
    val answer: String,
    /** Ids of the saves Gemini pointed at (already mapped back from the numbers it saw). */
    val itemIds: List<String>,
    val tokens: Long,
    /** How many saves were sent to answer. */
    val considered: Int,
    /** How many saves the vault could have offered. */
    val total: Int,
    /** True when only a short index (title, category, tags) of everything was sent, because too few saves matched. */
    val indexMode: Boolean,
    val fromCache: Boolean
)

class AiSearchException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { TOO_SHORT, NO_KEY, NO_SAVES, DAILY_CAP }
}

/**
 * AI mode of the Search tab. Built to be gentle on the free Gemini quota:
 * only on an explicit ask, only a handful of saves picked on the phone, no web search,
 * a short answer, repeats served from memory, and a per-day cap the user can change.
 */
class AiSearchEngine(
    private val client: GeminiResearchClient,
    private val settings: () -> UserSettings,
    private val asksToday: () -> Int
) {
    private val cache = object : LinkedHashMap<String, AiAnswer>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AiAnswer>?): Boolean = size > 24
    }

    /** [fresh] skips the remembered answer ("Ask again"). It still counts as one of today's questions. */
    suspend fun ask(question: String, items: List<VaultItemWithLinks>, fresh: Boolean = false): Result<AiAnswer> {
        val q = question.trim()
        if (q.length < 3) return fail(AiSearchException.Kind.TOO_SHORT, "Type a few more words so I can look it up.")
        val s = settings()
        if (s.geminiApiKey.isBlank()) {
            return fail(AiSearchException.Kind.NO_KEY, "Add your free Gemini key in Settings to use AI mode.")
        }

        val picked = VaultRetriever.select(items, q)
        val context = picked.items
        if (context.isEmpty()) return fail(AiSearchException.Kind.NO_SAVES, "Your vault has nothing to search yet. Save something first.")

        // The key says what Gemini would be shown, so a new save, new aliases or a different mode never reuse an old answer.
        val shown = context.joinToString(",") { "${it.item.id}:${it.item.updatedAt}:${it.item.aliases.hashCode()}" }.hashCode()
        val key = "${s.geminiModel}|${picked.indexMode}|$shown|${q.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")}"
        if (!fresh) synchronized(cache) { cache[key] }?.let { return Result.success(it.copy(fromCache = true, tokens = 0)) }

        val cap = s.aiAskLimit
        if (asksToday() >= cap) {
            return fail(
                AiSearchException.Kind.DAILY_CAP,
                "You have used today's $cap AI questions. Normal search is still free. You can change the limit in Settings."
            )
        }

        return try {
            // Not cancellable: once the tokens are spent, the answer must still be kept for the next ask.
            val answer = withContext(Dispatchers.IO + NonCancellable) {
                val lines = context.mapIndexed { n, w ->
                    if (picked.indexMode) VaultRetriever.indexRecord(n + 1, w) else VaultRetriever.record(n + 1, w)
                }
                val reply = client.askVault(
                    s.geminiApiKey, s.geminiModel, q, lines, total = picked.total, indexMode = picked.indexMode
                )
                val ids = reply.picked.mapNotNull { context.getOrNull(it - 1)?.item?.id }
                AiAnswer(
                    answer = reply.answer.ifBlank { "I could not find a clear match in the saves I looked at." },
                    itemIds = ids,
                    tokens = reply.tokens,
                    considered = context.size,
                    total = picked.total,
                    indexMode = picked.indexMode,
                    fromCache = false
                ).also {
                    // Only a real match is remembered. A "nothing found" answer is asked again next time.
                    if (ids.isNotEmpty()) synchronized(cache) { cache[key] = it }
                }
            }
            Result.success(answer)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fail(kind: AiSearchException.Kind, message: String): Result<AiAnswer> =
        Result.failure(AiSearchException(kind, message))
}
