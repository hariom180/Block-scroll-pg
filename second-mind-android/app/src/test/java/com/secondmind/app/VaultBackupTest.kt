package com.secondmind.app

import com.secondmind.app.data.local.ItemStatus
import com.secondmind.app.data.local.ResolvedLinkEntity
import com.secondmind.app.data.local.VaultCategories
import com.secondmind.app.data.local.VaultItemEntity
import com.secondmind.app.data.local.VaultItemWithLinks
import com.secondmind.app.data.repository.VaultBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The backup file: what goes out can come back, and a bad file cannot put bad data in. */
class VaultBackupTest {
    private val item = VaultItemEntity(
        id = "a1", title = "remove.bg", summary = "Removes image backgrounds.", category = VaultCategories.TOOL,
        primaryUrl = "https://www.remove.bg", isPrimaryVerified = true, sourceUrl = "https://youtu.be/x",
        sourcePlatform = "YOUTUBE", userGuidance = "official site", tagsCsv = "ai,image", isPinned = true,
        status = ItemStatus.READY, createdAt = 1_000L, updatedAt = 2_000L
    )
    private val link = ResolvedLinkEntity(
        itemId = "a1", label = "remove.bg", url = "https://www.remove.bg", entityType = "WEBSITE",
        isVerified = true, sortOrder = 0
    )

    @Test
    fun whatIsExportedComesBackTheSame() {
        val back = VaultBackup.parse(VaultBackup.toJson(listOf(VaultItemWithLinks(item, listOf(link)))))

        assertEquals(1, back.size)
        val got = back.single()
        assertEquals("a1", got.item.id)
        assertEquals("remove.bg", got.item.title)
        assertEquals("Removes image backgrounds.", got.item.summary)
        assertEquals(listOf("ai", "image"), got.item.tagList())
        assertTrue(got.item.isPinned)
        assertTrue(got.item.isPrimaryVerified)
        assertEquals("YOUTUBE", got.item.sourcePlatform)
        assertEquals(1_000L, got.item.createdAt)
        assertEquals(2_000L, got.item.updatedAt)
        assertEquals(ItemStatus.READY, got.item.status)
        assertEquals(listOf("https://www.remove.bg"), got.links.map { it.url })
        assertTrue(got.links.single().isVerified)
        assertEquals("a1", got.links.single().itemId)
    }

    @Test
    fun movieCategoryIsKept() {
        val json = """[{"id":"m","title":"Interstellar","summary":"Space film","category":"Movie / Show","primary_url":"https://a.com",
            "source_url":"","source_platform":"TEXT","user_guidance":"","raw_summary_text":"","tags":["film"],
            "links":[{"label":"A","url":"https://a.com","verified":false}]}]"""

        assertEquals(VaultCategories.MOVIE, VaultBackup.parse(json).single().item.category)
    }

    @Test
    fun anOlderPlainExportStillImports() {
        val old = """[{"id":"x","title":"Lofi","summary":"Calm beats","category":"Viral Song","primary_url":"https://a.com",
            "source_url":"","source_platform":"TEXT","user_guidance":"","raw_summary_text":"","tags":["music"],
            "links":[{"label":"A","url":"https://a.com","verified":true}]}]"""

        val got = VaultBackup.parse(old).single()

        assertEquals("Lofi", got.item.title)
        assertEquals(VaultCategories.SONG, got.item.category)
        assertEquals(ItemStatus.READY, got.item.status)
        assertEquals(1, got.links.size)
    }

    @Test
    fun saveWithoutSummaryIsKeptButNotMarkedReady() {
        val got = VaultBackup.parse("""[{"id":"y","title":"Half done","source_url":"https://a.com"}]""").single()

        assertEquals(ItemStatus.FAILED, got.item.status)
        assertTrue(got.item.errorMessage.isNotBlank())
    }

    @Test
    fun oddValuesAreCleaned() {
        val raw = """[{"id":"z","title":"T","summary":"S","category":"Nonsense","source_platform":"weird",
            "primary_url":"javascript:alert(1)","tags":["#a","  ","b,c"],
            "links":[{"label":"bad","url":"intent://x"},{"label":"ok","url":"https://ok.com","entity_type":"nope"}]}]"""

        val got = VaultBackup.parse(raw).single()

        assertEquals(VaultCategories.TOOL, got.item.category)
        assertEquals("WEB", got.item.sourcePlatform)
        assertEquals("", got.item.primaryUrl)
        assertEquals(listOf("a", "b c"), got.item.tagList())
        assertEquals(listOf("https://ok.com"), got.links.map { it.url })
        assertEquals("WEBSITE", got.links.single().entityType)
    }

    @Test
    fun duplicateIdsInOneFileAreReadOnce() {
        val raw = """[{"id":"d","title":"One","summary":"s"},{"id":"d","title":"Two","summary":"s"}]"""
        assertEquals(listOf("One"), VaultBackup.parse(raw).map { it.item.title })
    }

    @Test
    fun anObjectWithAnItemsListWorksToo() {
        assertEquals(1, VaultBackup.parse("""{"items":[{"id":"w","title":"W","summary":"s"}]}""").size)
    }

    @Test
    fun notABackupGivesAPlainError() {
        listOf("hello", "", "{\"a\":1}", "[1,2,3]", "[{\"foo\":\"bar\"}]", "[{broken").forEach { raw ->
            try {
                VaultBackup.parse(raw)
                if (raw != "[]") fail("accepted: $raw")
            } catch (e: IllegalArgumentException) {
                assertFalse(e.message.isNullOrBlank())
            }
        }
    }

    @Test
    fun anEmptyBackupIsFineAndAddsNothing() {
        assertTrue(VaultBackup.parse("[]").isEmpty())
    }

    @Test
    fun searchWordsSurviveABackup() {
        val withWords = item.copy(aliases = "एडिटिंग,video editor")
        val raw = VaultBackup.toJson(listOf(VaultItemWithLinks(withWords)))
        assertTrue(raw.contains("aliases"))
        assertEquals(listOf("एडिटिंग", "video editor"), VaultBackup.parse(raw).single().item.aliasList())
    }

    @Test
    fun aBackupMadeBeforeSearchWordsExistedStillImports() {
        val got = VaultBackup.parse("""[{"id":"o","title":"Old","summary":"s"}]""").single().item
        assertEquals("", got.aliases)
    }
}
