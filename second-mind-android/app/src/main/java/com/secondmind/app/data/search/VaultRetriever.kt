package com.secondmind.app.data.search

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemWithLinks
import java.util.Locale

enum class SuggestionKind { RECENT, TAG, TITLE }

data class Suggestion(val text: String, val kind: SuggestionKind)

/** What to send to Gemini for one question. [indexMode] = a short index of everything, because too few saves matched. */
data class Selection(
    val items: List<VaultItemWithLinks>,
    val indexMode: Boolean,
    /** How many saves matched the question's words on the phone. */
    val matched: Int,
    /** How many saves could have been read. */
    val total: Int
)

/**
 * Picks the few saved items that are worth sending to Gemini, entirely on the phone (no tokens).
 * Everything here is plain code so it can be tested without a device.
 */
object VaultRetriever {
    /** How many saves are ever sent along with one question when enough of them match. */
    const val MAX_CONTEXT = 8

    /** Fewer matches than this and the whole vault is sent as a short index instead (still one request). */
    const val MIN_MATCHES = 3

    /** The index never lists more than this many saves, so the prompt stays small. */
    const val MAX_INDEX = 200

    private val rawStopWords = setOf(
        "a", "an", "the", "is", "are", "was", "were", "be", "i", "me", "my", "mine", "we", "you", "your", "to", "for", "of",
        "in", "on", "at", "and", "or", "it", "its", "this", "that", "these", "those", "which", "what", "who", "where", "when",
        "how", "did", "do", "does", "have", "had", "has", "saved", "save", "saves", "give", "show", "tell", "find", "about",
        "some", "any", "one", "need", "needed", "want", "wanted", "with", "from", "can", "could", "please", "kind",
        "tha", "thi", "the", "hai", "hain", "mein", "ko", "ka", "ki", "ke", "kya", "kaun", "kaunsa", "kaunsi", "mera",
        "meri", "mere", "maine", "jo", "wo", "woh", "ye", "yeh", "aur", "se", "ne", "par", "liye", "lie", "ek", "bata",
        "batao", "dikhao", "chahiye", "wala", "wali", "karna", "kaam",
        "की", "का", "के", "में", "को", "से", "है", "था", "थी", "थे", "क्या", "कौन", "कौनसा", "कौन-सा", "मैंने", "मेरा", "मेरी",
        "मेरे", "जो", "वो", "ये", "और", "पर", "लिए", "एक", "बताओ", "बता", "दिखाओ", "चाहिए", "वाला", "वाली", "काम", "कौनसे",
        "कौनसी", "कोई", "सेव", "सेल्स", "सेव्स", "अवेलेबल", "हैं", "हूँ", "हूं", "कर", "करने", "करना", "कैसे", "कहाँ", "कहां"
    )
    private val stopWords = rawStopWords.map(SearchText::normalize).toSet()

    fun tokens(text: String): List<String> =
        SearchText.words(text).filter { it.length >= 2 && it !in stopWords }.distinct()

    private val suffixes = listOf("es", "s", "ing", "\u094D\u0938", "\u094B\u0902", "\u0947\u0902")

    private fun variants(token: String): List<String> {
        val v = mutableListOf(token)
        suffixes.forEach { suffix ->
            if (token.length > suffix.length + 2 && token.endsWith(suffix)) v.add(token.removeSuffix(suffix))
        }
        return v.distinct()
    }

    /** The text of a save, split into the fields that count differently, already normalized for matching. */
    private class Fields(w: VaultItemWithLinks) {
        val title = SearchText.normalize(w.item.title)
        val tags = SearchText.normalize(w.item.tagsCsv)
        val aliases = SearchText.normalize(w.item.aliases)
        val category = SearchText.normalize(w.item.category + " " + VaultCategories.shortLabel(w.item.category))
        val summary = SearchText.normalize(w.item.summary)
        val notes = SearchText.normalize(w.item.userGuidance + " " + w.item.rawSummaryText)
        val links = SearchText.normalize(w.links.joinToString(" ") { it.label + " " + it.description })
        val all = "$title $tags $aliases $category $summary $notes $links"
    }

    private fun usable(w: VaultItemWithLinks): Boolean {
        val i = w.item
        return i.status != ItemStatus.RESEARCHING && (i.summary.isNotBlank() || i.tagsCsv.isNotBlank() ||
            i.userGuidance.isNotBlank() || i.rawSummaryText.isNotBlank() || i.title != "Researching link...")
    }

    private fun scoreAll(pool: List<VaultItemWithLinks>, question: String): List<Pair<VaultItemWithLinks, Double>> {
        val words = tokens(question)
        if (words.isEmpty()) return emptyList()
        val newestFirst = pool.sortedByDescending { it.item.updatedAt }
        val recencyRank = newestFirst.withIndex().associate { it.value.item.id to it.index }
        return pool.mapNotNull { w ->
            val f = Fields(w)
            var score = 0.0
            for (word in words) {
                val vs = variants(word)
                if (vs.any { it in f.title }) score += 5.0
                if (vs.any { it in f.tags }) score += 4.0
                if (vs.any { it in f.aliases }) score += 3.5
                if (vs.any { it in f.category }) score += 3.0
                if (vs.any { it in f.summary }) score += 2.0
                if (vs.any { it in f.links }) score += 2.0
                if (vs.any { it in f.notes }) score += 1.5
            }
            if (score <= 0.0) null
            else w to (score + (if (w.item.isPinned) 0.5 else 0.0) + 1.0 - (recencyRank[w.item.id] ?: 0).toDouble() / pool.size)
        }.sortedByDescending { it.second }
    }

    /** Best matches first; never more than [k]; only saves that really match (no padding with unrelated ones). */
    fun rank(items: List<VaultItemWithLinks>, question: String, k: Int = MAX_CONTEXT): List<VaultItemWithLinks> =
        scoreAll(items.filter(::usable), question).take(k).map { it.first }

    /**
     * What to send for one question. Plenty of matches: the best few, in full. Too few: a compact index of the whole
     * vault, matches and pinned and newest first, so Gemini can still pick the right save by meaning.
     */
    fun select(items: List<VaultItemWithLinks>, question: String): Selection {
        val pool = items.filter(::usable)
        if (pool.isEmpty()) return Selection(emptyList(), false, 0, 0)
        val scored = scoreAll(pool, question).map { it.first }
        if (scored.size >= MIN_MATCHES) {
            return Selection(scored.take(MAX_CONTEXT), indexMode = false, matched = scored.size, total = pool.size)
        }
        val seen = HashSet<String>()
        val ordered = ArrayList<VaultItemWithLinks>(pool.size)
        fun take(list: List<VaultItemWithLinks>) = list.forEach { if (seen.add(it.item.id)) ordered.add(it) }
        take(scored)
        take(pool.filter { it.item.isPinned }.sortedByDescending { it.item.updatedAt })
        take(pool.sortedByDescending { it.item.updatedAt })
        return Selection(ordered.take(MAX_INDEX), indexMode = true, matched = scored.size, total = pool.size)
    }

    /**
     * Search-tab matching (free, no tokens). The whole phrase matches, or most of its words do, in any field,
     * including the Hindi/Hinglish aliases. Hindi spelling variants are treated as the same word.
     */
    fun matchesQuery(w: VaultItemWithLinks, query: String): Boolean {
        val phrase = SearchText.normalize(query.trim())
        if (phrase.isBlank()) return true
        val f = Fields(w)
        val urls = w.links.joinToString(" ") { it.url }.lowercase(Locale.ROOT) + " " + w.item.sourceUrl.lowercase(Locale.ROOT)
        if (phrase in f.all || phrase in urls) return true
        val words = tokens(query).ifEmpty { SearchText.words(query).filter { it.length >= 2 }.distinct() }
        if (words.isEmpty()) return false
        val hit = words.count { word -> variants(word).any { it in f.all } }
        return hit >= Math.ceil(words.size * 2.0 / 3.0).toInt().coerceAtLeast(1)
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

    /** Index line for index mode: number|title|category|tags. About 15-20 tokens a save. */
    fun indexRecord(number: Int, w: VaultItemWithLinks): String {
        val i = w.item
        val tags = i.tagList().take(5).joinToString(",").replace('|', '/')
        val parts = mutableListOf(
            number.toString(),
            i.title.take(50).replace('|', '/').replace('\n', ' '),
            VaultCategories.shortLabel(i.category),
            tags
        )
        if (tags.isBlank() && i.summary.isNotBlank()) parts.add(i.summary.take(40).replace('|', '/').replace('\n', ' '))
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
