package com.secondmind.app.data.search

import com.secondmind.app.data.art.MediaKind
import com.secondmind.app.data.art.MediaShelf
import com.secondmind.app.data.local.VaultItemWithLinks

/**
 * For "which movies did I save?" or "how many apps do I have?", the 8 closest saves are never enough: the answer is
 * everything of that kind. When the question names a kind, the Library's own list of it (titles only, cheap) goes
 * along, so the AI can count and name them like a personal assistant would.
 */
object LibraryCatalog {
    /** At most this many titles of one kind, and this many characters, so the prompt stays small. */
    private const val MAX_NAMES = 40
    private const val MAX_CHARS = 700

    private val kindWords: Map<MediaKind, Set<String>> = mapOf(
        MediaKind.MOVIE to setOf(
            "movie", "movies", "film", "films", "cinema", "picture",
            "मूवी", "मूवीज", "मूवीज़", "फिल्म", "फिल्में", "फिल्मे", "फ़िल्म", "फ़िल्में", "पिक्चर"
        ),
        MediaKind.SONG to setOf(
            "song", "songs", "gana", "gane", "music", "track", "tracks",
            "गाना", "गाने", "सॉन्ग", "सॉन्ग्स", "गीत", "म्यूजिक", "संगीत"
        ),
        MediaKind.APP to setOf(
            "app", "apps", "application", "applications",
            "ऐप", "ऐप्स", "एप", "एप्स", "एप्लीकेशन", "ऐप्लिकेशन"
        ),
        MediaKind.REPO to setOf(
            "repo", "repos", "repository", "repositories", "github",
            "रिपो", "रिपॉजिटरी", "गिटहब"
        ),
        MediaKind.SITE to setOf(
            "site", "sites", "website", "websites",
            "वेबसाइट", "साइट"
        )
    ).mapValues { (_, words) -> words.map(SearchText::normalize).toSet() }

    /** The kinds the question talks about. */
    fun kindsIn(question: String): List<MediaKind> {
        val words = SearchText.words(question).toSet()
        if (words.isEmpty()) return emptyList()
        return MediaKind.values().filter { kind -> kindWords.getValue(kind).any { it in words } }
    }

    /** "Library movies (31): The Godfather; Fight Club; …" for each kind the question names; empty when it names none. */
    fun lines(items: List<VaultItemWithLinks>, question: String): List<String> {
        val kinds = kindsIn(question)
        if (kinds.isEmpty()) return emptyList()
        val entries = MediaShelf.build(items, emptyMap(), emptyMap())
        return kinds.mapNotNull { kind ->
            val names = entries.filter { it.kind == kind }
                .map { it.name.trim().replace('|', '/').replace('\n', ' ').take(40) }
                .filter { it.isNotBlank() }
                .distinct()
            if (names.isEmpty()) {
                null
            } else {
                val out = StringBuilder("Library ${kind.label.lowercase()} (${names.size}): ")
                var count = 0
                for (name in names) {
                    if (count >= MAX_NAMES || out.length + name.length + 2 > MAX_CHARS) break
                    if (count > 0) out.append("; ")
                    out.append(name)
                    count++
                }
                if (count < names.size) out.append("; and ${names.size - count} more")
                out.toString()
            }
        }
    }
}
