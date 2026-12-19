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
    /** How many saves were read to answer. */
    val considered: Int,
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

    suspend fun ask(question: String, items: List<VaultItemWithLinks>): Result<AiAnswer> {
        val q = question.trim()
        if (q.length < 3) return fail(AiSearchException.Kind.TOO_SHORT, "Type a few more words so I can look it up.")
        val s = settings()
        if (s.geminiApiKey.isBlank()) {
            return fail(AiSearchException.Kind.NO_KEY, "Add your free Gemini key in Settings to use AI mode.")
        }

        val context = VaultRetriever.rank(items, q)
        if (context.isEmpty()) return fail(AiSearchException.Kind.NO_SAVES, "Your vault has nothing to search yet. Save something first.")

        val version = items.maxOf { it.item.updatedAt } to items.size
        val key = "${s.geminiModel}|$version|${q.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")}"
        synchronized(cache) { cache[key] }?.let { return Result.success(it.copy(fromCache = true, tokens = 0)) }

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
                val reply = client.askVault(
                    s.geminiApiKey, s.geminiModel, q, context.mapIndexed { n, w -> VaultRetriever.record(n + 1, w) }
                )
                AiAnswer(
                    answer = reply.answer.ifBlank { "I could not find a clear match in your saves." },
                    itemIds = reply.picked.mapNotNull { context.getOrNull(it - 1)?.item?.id },
                    tokens = reply.tokens,
                    considered = context.size,
                    fromCache = false
                ).also { synchronized(cache) { cache[key] = it } }
            }
            Result.success(answer)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fail(kind: AiSearchException.Kind, message: String): Result<AiAnswer> =
        Result.failure(AiSearchException(kind, message))
}
