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

    /** A save that is a list shows at most this many of its names (and characters) to the AI. */
    private const val MAX_LINK_NAMES = 6
    private const val MAX_LINK_CHARS = 200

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
        /** Names of what is inside a list-type save (films, songs, apps). Asking for one of them must find the list. */
        val linkNames = SearchText.normalize(w.links.joinToString(" ") { it.label })
        val linkNotes = SearchText.normalize(w.links.joinToString(" ") { it.description })
        val all = "$title $tags $aliases $category $summary $notes $linkNames $linkNotes"
    }

    private fun usable(w: VaultItemWithLinks): Boolean {
        val i = w.item
        return i.status != ItemStatus.RESEARCHING && (i.summary.isNotBlank() || i.tagsCsv.isNotBlank() ||
            i.userGuidance.isNotBlank() || i.rawSummaryText.isNotBlank() || i.title != "Researching link...")
    }

    private fun scoreAll(pool: List<VaultItemWithLinks>, question: String): List<Pair<VaultItemWithLinks, Double>> {
        val words = tokens(question)
        if (words.isEmpty()) return emptyList()
        val fields = pool.map { Fields(it) }
        // A rare word says far more than a common one: "godfather" is in one save, "movie" in thirty. Each word is
        // weighted by how few saves contain it, so a common word can no longer push the save that has the rare one out.
        val size = pool.size
        val weights = words.map { word ->
            val vs = variants(word)
            val inHowMany = fields.count { f -> vs.any { it in f.all } }
            val idf = Math.log((size + 1.0) / (inHowMany + 0.5))
            idf * idf
        }
        val newestFirst = pool.sortedByDescending { it.item.updatedAt }
        val recencyRank = newestFirst.withIndex().associate { it.value.item.id to it.index }
        return pool.mapIndexedNotNull { index, w ->
            val f = fields[index]
            var score = 0.0
            for ((n, word) in words.withIndex()) {
                val vs = variants(word)
                var here = 0.0
                if (vs.any { it in f.title }) here += 5.0
                if (vs.any { it in f.linkNames }) here += 4.5
                if (vs.any { it in f.tags }) here += 4.0
                if (vs.any { it in f.aliases }) here += 3.5
                if (vs.any { it in f.category }) here += 3.0
                if (vs.any { it in f.summary }) here += 2.0
                if (vs.any { it in f.linkNotes }) here += 1.5
                if (vs.any { it in f.notes }) here += 1.5
                score += here * weights[n]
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

    /** Names inside a save that match the question's words (a film in a "Top movies" list), at most [max]. */
    private fun matchedNames(w: VaultItemWithLinks, words: List<String>, max: Int): List<String> {
        if (words.isEmpty()) return emptyList()
        return cleanNames(w)
            .filter { name ->
                val n = SearchText.normalize(name)
                words.any { word -> variants(word).any { it in n } }
            }
            .take(max)
    }

    private fun cleanNames(w: VaultItemWithLinks): List<String> {
        val title = SearchText.normalize(w.item.title)
        return w.links.sortedBy { it.sortOrder }
            .map { it.label.trim().replace('|', '/').replace('\n', ' ').take(40) }
            .filter { it.isNotBlank() && SearchText.normalize(it) != title }
            .distinct()
    }

    /** "links: A; B; C": what is inside a list-type save, the names that match the question first. */
    private fun linkNote(w: VaultItemWithLinks, words: List<String>): String? {
        val names = cleanNames(w)
        if (names.isEmpty()) return null
        val matched = matchedNames(w, words, names.size)
        val ordered = matched + names.filterNot { it in matched }
        val out = StringBuilder("links: ")
        var count = 0
        for (name in ordered) {
            if (count >= MAX_LINK_NAMES || out.length + name.length + 2 > MAX_LINK_CHARS) break
            if (count > 0) out.append("; ")
            out.append(name)
            count++
        }
        return if (count == 0) null else out.toString()
    }

    /**
     * One short line per save: number|title|category|tags|summary, and the names inside it after "links:".
     * [words] are the question's words, so the names that match them are listed first.
     */
    fun record(number: Int, w: VaultItemWithLinks, words: List<String> = emptyList()): String {
        val i = w.item
        val parts = mutableListOf(
            number.toString(),
            i.title.take(60).replace('|', '/'),
            VaultCategories.shortLabel(i.category),
            i.tagList().take(5).joinToString(",").replace('|', '/'),
            i.summary.take(160).replace('|', '/').replace('\n', ' ')
        )
        if (i.userGuidance.isNotBlank()) parts.add("note: " + i.userGuidance.take(80).replace('|', '/').replace('\n', ' '))
        linkNote(w, words)?.let { parts.add(it) }
        return parts.joinToString("|")
    }

    /** Index line for index mode: number|title|category|tags. About 15-20 tokens a save, plus "has:" for names that match. */
    fun indexRecord(number: Int, w: VaultItemWithLinks, words: List<String> = emptyList()): String {
        val i = w.item
        val tags = i.tagList().take(5).joinToString(",").replace('|', '/')
        val parts = mutableListOf(
            number.toString(),
            i.title.take(50).replace('|', '/').replace('\n', ' '),
            VaultCategories.shortLabel(i.category),
            tags
        )
        if (tags.isBlank() && i.summary.isNotBlank()) parts.add(i.summary.take(40).replace('|', '/').replace('\n', ' '))
        val has = matchedNames(w, words, 3)
        if (has.isNotEmpty()) parts.add("has: " + has.joinToString("; "))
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
