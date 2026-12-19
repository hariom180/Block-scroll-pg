package com.secondmind.app.data.search

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import java.util.Locale

enum class SuggestionKind { RECENT, TAG, TITLE }

data class Suggestion(val text: String, val kind: SuggestionKind)

/**
 * Picks the few saved items that are worth sending to Gemini, entirely on the phone (no tokens).
 * Everything here is plain code so it can be tested without a device.
 */
object VaultRetriever {
    /** How many saves are ever sent along with one question. */
    const val MAX_CONTEXT = 8

    /** When too little matches, pad with the newest saves up to this many so vague questions still have something to read. */
    private const val MIN_CONTEXT = 6

    private val stopWords = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "i", "me", "my", "mine", "we", "you", "your", "to", "for", "of",
        "in", "on", "at", "and", "or", "it", "its", "this", "that", "these", "those", "which", "what", "who", "where", "when",
        "how", "did", "do", "does", "have", "had", "has", "saved", "save", "saves", "give", "show", "tell", "find", "about",
        "some", "any", "one", "need", "needed", "want", "wanted", "with", "from", "can", "could", "please", "kind",
        "tha", "thi", "the", "hai", "hain", "mein", "ko", "ka", "ki", "ke", "kya", "kaun", "kaunsa", "kaunsi", "mera",
        "meri", "mere", "maine", "jo", "wo", "woh", "ye", "yeh", "aur", "se", "ne", "par", "liye", "lie", "ek", "bata",
        "batao", "dikhao", "chahiye", "wala", "wali", "karna", "kaam",
        "की", "का", "के", "में", "को", "से", "है", "था", "थी", "थे", "क्या", "कौन", "कौनसा", "मैंने", "मेरा", "मेरी", "मेरे",
        "जो", "वो", "ये", "और", "पर", "लिए", "एक", "बताओ", "बता", "दिखाओ", "चाहिए", "वाला", "वाली", "काम"
    )

    private val splitter = Regex("""[^\p{L}\p{M}\p{N}]+""")

    fun tokens(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(splitter)
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()

    private fun variants(token: String): List<String> {
        val v = mutableListOf(token)
        listOf("es", "s", "ing").forEach { suffix ->
            if (token.length > suffix.length + 2 && token.endsWith(suffix)) v.add(token.removeSuffix(suffix))
        }
        return v.distinct()
    }

    private fun usable(w: VaultItemWithLinks): Boolean {
        val i = w.item
        return i.status != ItemStatus.RESEARCHING && (i.summary.isNotBlank() || i.tagsCsv.isNotBlank() ||
            i.userGuidance.isNotBlank() || i.rawSummaryText.isNotBlank() || i.title != "Researching link...")
    }

    /** Best matches first; never more than [k]. */
    fun rank(items: List<VaultItemWithLinks>, question: String, k: Int = MAX_CONTEXT): List<VaultItemWithLinks> {
        val pool = items.filter(::usable)
        if (pool.isEmpty()) return emptyList()
        val words = tokens(question)
        val newestFirst = pool.sortedByDescending { it.item.updatedAt }
        val recencyRank = newestFirst.withIndex().associate { it.value.item.id to it.index }

        val scored = pool.mapNotNull { w ->
            val i = w.item
            val title = i.title.lowercase(Locale.ROOT)
            val tags = i.tagsCsv.lowercase(Locale.ROOT)
            val category = (i.category + " " + VaultCategories.shortLabel(i.category)).lowercase(Locale.ROOT)
            val summary = i.summary.lowercase(Locale.ROOT)
            val notes = (i.userGuidance + " " + i.rawSummaryText).lowercase(Locale.ROOT)
            val links = w.links.joinToString(" ") { it.label + " " + it.description }.lowercase(Locale.ROOT)
            var score = 0.0
            for (word in words) {
                val vs = variants(word)
                if (vs.any { it in title }) score += 5.0
                if (vs.any { it in tags }) score += 4.0
                if (vs.any { it in category }) score += 3.0
                if (vs.any { it in summary }) score += 2.0
                if (vs.any { it in links }) score += 2.0
                if (vs.any { it in notes }) score += 1.5
            }
            if (score <= 0.0) null
            else w to (score + (if (i.isPinned) 0.5 else 0.0) + 1.0 - (recencyRank[i.id] ?: 0).toDouble() / pool.size)
        }.sortedByDescending { it.second }.map { it.first }

        val picked = scored.take(k).toMutableList()
        val want = minOf(MIN_CONTEXT, k, pool.size)
        if (picked.size < want) {
            for (w in newestFirst) {
                if (picked.size >= want) break
                if (picked.none { it.item.id == w.item.id }) picked.add(w)
            }
        }
        return picked
    }

    /** One short line per save: number|title|category|tags|summary, trimmed so the prompt stays small. */
    fun record(number: Int, w: VaultItemWithLinks): String {
        val i = w.item
        val parts = mutableListOf(
            number.toString(),
            i.title.take(60).replace('|', '/'),
            VaultCategories.shortLabel(i.category),
            i.tagList().take(5).joinToString(",").replace('|', '/'),
            i.summary.take(160).replace('|', '/').replace('\n', ' ')
        )
        if (i.userGuidance.isNotBlank()) parts.add("note: " + i.userGuidance.take(80).replace('|', '/').replace('\n', ' '))
        return parts.joinToString("|")
    }

    /** YouTube-style suggestions while typing: recent searches first, then tags, then titles of saves. */
    fun suggestions(query: String, recents: List<String>, items: List<VaultItemWithLinks>, limit: Int = 8): List<Suggestion> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val out = LinkedHashMap<String, Suggestion>()
        fun add(text: String, kind: SuggestionKind) {
            val key = text.trim().lowercase(Locale.ROOT)
            if (key.isNotEmpty() && key != q && key !in out && out.size < limit) out[key] = Suggestion(text.trim(), kind)
        }
        recents.filter { it.lowercase(Locale.ROOT).contains(q) }.forEach { add(it, SuggestionKind.RECENT) }
        items.flatMap { it.item.tagList() }.groupingBy { it.lowercase(Locale.ROOT) }.eachCount().entries
            .filter { it.key.contains(q) }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.key.startsWith(q) }.thenByDescending { it.value })
            .forEach { add(it.key, SuggestionKind.TAG) }
        items.filter { it.item.title.lowercase(Locale.ROOT).contains(q) }
            .sortedByDescending { it.item.updatedAt }
            .forEach { add(it.item.title, SuggestionKind.TITLE) }
        return out.values.toList()
    }
}
