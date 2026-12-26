package com.secondmind.app.data.search

import java.text.Normalizer
import java.util.Locale

/**
 * Makes two spellings of the same word look the same, so a voice-typed Hindi question can find a save.
 * Speech typing and keyboards write the same Hindi word in several ways ("टूल" / "टुल", "हिंदी" / "हिन्दी",
 * "ऐप" / "एप" / "ऍप"), and Latin text may carry accents. Both the question and the saved text go through here.
 */
object SearchText {
    private val nasalBeforeConsonant = Regex("[\u0919\u091E\u0923\u0928\u092E]\u094D(?=[\u0915-\u0939])")
    private val combiningMarks = Regex("[\u0300-\u036F]")
    private val invisible = Regex("[\u200B-\u200D\u2060\uFEFF]")

    private val fold = mapOf(
        '\u0940' to '\u093F', // ी -> ि
        '\u0942' to '\u0941', // ू -> ु
        '\u0908' to '\u0907', // ई -> इ
        '\u090A' to '\u0909', // ऊ -> उ
        '\u0901' to '\u0902', // ँ -> ं
        '\u0949' to '\u094B', // ॉ -> ो
        '\u0911' to '\u0913', // ऑ -> ओ
        '\u0945' to '\u0947', // ॅ -> े
        '\u090D' to '\u090F', // ऍ -> ए
        '\u0948' to '\u0947', // ै -> े
        '\u0910' to '\u090F', // ऐ -> ए
        '\u094C' to '\u094B', // ौ -> ो
        '\u0914' to '\u0913'  // औ -> ओ
    )

    fun normalize(text: String): String {
        if (text.isEmpty()) return text
        // NFD splits letters with a nukta (क़, ज़, ड़) and accents (é) into base + mark, which are then dropped.
        var s = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        s = invisible.replace(s, "")
        s = combiningMarks.replace(s, "")
        s = s.replace("\u093C", "")
        s = nasalBeforeConsonant.replace(s, "\u0902")
        val out = StringBuilder(s.length)
        for (ch in s) out.append(fold[ch] ?: ch)
        return out.toString()
    }

    private val splitter = Regex("""[^\p{L}\p{M}\p{N}]+""")

    fun words(text: String): List<String> = normalize(text).split(splitter).filter { it.isNotEmpty() }
}
