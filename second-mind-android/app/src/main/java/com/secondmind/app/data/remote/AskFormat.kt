package com.secondmind.app.data.remote

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * What "ask my saves" and "search words" look like on the wire, shared by every AI that can answer them
 * (Gemini and the backup AI): the instructions, the text that is sent, and how the reply is read.
 */
object AskFormat {
    val askPrompt = """
You search a person's own list of saved items (apps, tools, songs, places, notes).
You are shown only the saves that looked closest on the phone, NOT the whole vault.
Answer ONLY from the numbered list you are given, never from general knowledge.
The question may be Hindi (Devanagari), Hinglish or English, while the saves are mostly English: match by meaning (एडिटिंग = editing, टूल = tool).
A save can be a list. After "links:" you see the names inside it (films, songs, apps). If the thing asked about is named there, it IS in the saves: say so and name the list it is in.
Lines that start with "Library" list everything saved of one kind. Use them for "which / how many / list" questions: give the count and name up to 8.
Reply in the language the question was written in: English letters only, answer in English; Devanagari, answer in Devanagari; Hinglish, answer in Hinglish. At most 4 short sentences.
If none of the shown saves fits, say you did not find it among the saves you were shown. Never say the person has no such save, because you cannot see all of them.
Reply as JSON only: {"answer":"...","items":[numbers of the saves that fit, at most 8]}
""".trimIndent()

    val indexPrompt = """
You search a person's own saved items (apps, tools, songs, places, notes).
You are given the COMPLETE index of their vault, one line per save: number|title|category|tags.
Answer ONLY from this index, never from general knowledge.
The question may be Hindi (Devanagari), Hinglish or English, while the saves are mostly English: match by meaning (एडिटिंग = editing, टूल = tool, सॉन्ग = song). Use the title, category and tags to decide.
A line may end with "has:", the names inside that save that match the question. If the thing asked about is named there, it IS in the saves: say so and name the save.
Lines that start with "Library" list everything saved of one kind. Use them for "which / how many / list" questions: give the count and name up to 8.
Reply in the language the question was written in: English letters only, answer in English; Devanagari, answer in Devanagari; Hinglish, answer in Hinglish. At most 4 short sentences. Name the matching saves.
If nothing in the index fits, say that no save looks like a match.
Reply as JSON only: {"answer":"...","items":[numbers of the saves that fit, best first, at most 8]}
""".trimIndent()

    val aliasPrompt = """
For each numbered save, write 4 to 8 extra search words a person might type to find it later.
Mix Hindi in Devanagari (e.g. एडिटिंग, वीडियो एडिटर), Hinglish in Latin letters, and English synonyms.
Single words or very short phrases only. Do not repeat the tags. Do not invent facts about the save.
Reply as JSON only: {"items":[{"n":1,"aliases":["...","..."]}]}
""".trimIndent()

    fun systemFor(indexMode: Boolean): String = if (indexMode) indexPrompt else askPrompt

    fun askUserText(
        records: List<String>,
        question: String,
        total: Int,
        indexMode: Boolean,
        /** "Library movies (31): …" lines, when the question names a kind of thing. */
        library: List<String> = emptyList()
    ): String = buildString {
        if (indexMode) {
            appendLine("Index of ${records.size} saves (number|title|category|tags):")
        } else {
            appendLine("The ${records.size} closest of ${maxOf(total, records.size)} saves (number|title|category|tags|summary|links):")
        }
        records.forEach { appendLine(it) }
        if (library.isNotEmpty()) {
            appendLine()
            library.forEach { appendLine(it) }
        }
        appendLine()
        append("Question: ").append(question.trim())
    }

    fun aliasUserText(lines: List<String>): String = buildString {
        appendLine("Saves (number|title|category|tags|summary):")
        lines.forEach { appendLine(it) }
    }

    private fun jsonObjectIn(raw: String): JSONObject? {
        val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start >= 0 && end > start) runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull() else null
    }

    fun parseAsk(raw: String, tokens: Long): AskReply {
        val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = jsonObjectIn(raw) ?: return AskReply(cleaned.take(600), emptyList(), tokens)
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

    fun parseAliasReply(raw: String): Map<Int, List<String>> {
        val items = jsonObjectIn(raw)?.optJSONArray("items") ?: return emptyMap()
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

    /** Clean search words: trimmed, no commas or hashes, no repeats, not just the tags again, at most 8. */
    fun readAliases(arr: JSONArray?, tags: List<String>): List<String> {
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
}
