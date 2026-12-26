package com.secondmind.app

import androidx.sqlite.db.SupportSQLiteDatabase
import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.local.VaultMigrations
import com.secondmind.app.data.search.SearchText
import com.secondmind.app.data.search.VaultRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Hindi spellings, search words and the database step that adds them. */
class SearchTextTest {
    private fun n(text: String) = SearchText.normalize(text)

    @Test
    fun hindiSpellingVariantsBecomeTheSameWord() {
        assertEquals(n("टूल"), n("टुल"))
        assertEquals(n("हिंदी"), n("हिन्दी"))
        assertEquals(n("हिंदी"), n("हिँदी"))
        assertEquals(n("ऐप"), n("एप"))
        assertEquals(n("ज़रूर"), n("जरूर"))
        assertEquals(n("ऑडियो"), n("ओडियो"))
        assertFalse(n("टूल") == n("गाना"))
    }

    @Test
    fun latinTextIsLowercasedAndLosesAccents() {
        assertEquals("cafe", n("Café"))
        assertEquals("editing", n("EDITING"))
        assertEquals("", n(""))
    }

    @Test
    fun wordsSplitOnPunctuationAndKeepHindiLettersTogether() {
        assertEquals(listOf("video", "editing", "टुल्स"), SearchText.words("Video-Editing, टूल्स!"))
    }

    private fun save(
        id: String,
        title: String,
        summary: String = "",
        tags: String = "",
        aliases: String = "",
        category: String = VaultCategories.TOOL
    ) = VaultItemWithLinks(
        VaultItemEntity(
            id = id, title = title, summary = summary, tagsCsv = tags, aliases = aliases, category = category,
            status = ItemStatus.READY
        )
    )

    private val vn = save("vn", "VN Video Editor", "Free editor for reels.", "video,editing,reels", "एडिटिंग,वीडियो एडिटर")
    private val goa = save("goa", "Goa trip plan", "Beaches and cafes.", "travel,goa", "गोवा,घूमना", VaultCategories.PLACE)

    @Test
    fun normalSearchFindsASaveByItsHindiSearchWords() {
        assertTrue(VaultRetriever.matchesQuery(vn, "एडिटिंग"))
        assertTrue(VaultRetriever.matchesQuery(vn, "वीडियो एडिटर"))
        // A different spelling of the same Hindi word still matches.
        assertTrue(VaultRetriever.matchesQuery(vn, "ऐडिटिंग"))
        assertFalse(VaultRetriever.matchesQuery(goa, "एडिटिंग"))
    }

    @Test
    fun normalSearchAcceptsMostOfTheWordsNotOnlyTheExactPhrase() {
        assertTrue(VaultRetriever.matchesQuery(vn, "video tool"))
        assertTrue(VaultRetriever.matchesQuery(vn, "video reels music"))
        assertFalse(VaultRetriever.matchesQuery(vn, "goa beach plan"))
        assertTrue(VaultRetriever.matchesQuery(vn, "   "))
    }

    @Test
    fun aSaveWithoutSearchWordsStillWorks() {
        val old = save("o", "Remove BG", "Removes backgrounds", "ai,image")
        assertEquals("", old.item.aliases)
        assertTrue(old.item.aliasList().isEmpty())
        assertTrue(VaultRetriever.matchesQuery(old, "background"))
    }

    @Test
    fun migrationOneToTwoOnlyAddsTheColumnSoSavesAreKept() {
        val sql = mutableListOf<String>()
        val db = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SupportSQLiteDatabase::class.java)) { _, method, args ->
            if (method.name == "execSQL") sql.add(args!![0] as String)
            null
        } as SupportSQLiteDatabase

        VaultMigrations.V1_TO_2.migrate(db)

        assertEquals(1, VaultMigrations.V1_TO_2.startVersion)
        assertEquals(2, VaultMigrations.V1_TO_2.endVersion)
        assertEquals(listOf("ALTER TABLE vault_items ADD COLUMN aliases TEXT NOT NULL DEFAULT ''"), sql)
        assertTrue(VaultMigrations.all.contains(VaultMigrations.V1_TO_2))
    }
}
