package com.secondmind.app

import com.secondmind.app.data.local.KeysBackup
import com.secondmind.app.data.local.SavedKeys
import com.secondmind.app.data.local.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeysBackupTest {
    private val keys = SavedKeys(
        gemini = "gem-123",
        tavily = "tvly-456",
        backupAccountId = "acct-789",
        backupApiToken = "cf-token"
    )

    @Test
    fun keys_survive_a_round_trip_through_the_file() {
        val parsed = KeysBackup.parse(KeysBackup.toJson(keys)).getOrThrow()
        assertEquals(keys, parsed)
        assertEquals(3, parsed.count)
    }

    @Test
    fun settings_are_turned_into_keys() {
        val settings = UserSettings(geminiApiKey = "g", tavilyApiKey = "t", backupAccountId = "a", backupApiToken = "b")
        assertEquals(SavedKeys("g", "t", "a", "b"), KeysBackup.fromSettings(settings))
        assertTrue(KeysBackup.fromSettings(UserSettings()).isEmpty)
    }

    @Test
    fun spaces_and_a_byte_order_mark_are_ignored() {
        val raw = "\uFEFF" + """{"app":"snag-keys","gemini_api_key":"  abc  "}"""
        val parsed = KeysBackup.parse(raw).getOrThrow()
        assertEquals("abc", parsed.gemini)
        assertEquals("", parsed.tavily)
        assertEquals(1, parsed.count)
    }

    @Test
    fun a_file_from_somewhere_else_is_refused() {
        val vaultBackup = KeysBackup.parse("""{"items":[{"title":"x"}]}""")
        assertTrue(vaultBackup.isFailure)
        assertEquals("That is not a Snag keys file", vaultBackup.exceptionOrNull()?.message)
        assertTrue(KeysBackup.parse("not json at all").isFailure)
        assertTrue(KeysBackup.parse("").isFailure)
    }

    @Test
    fun a_file_without_keys_is_refused() {
        val result = KeysBackup.parse(KeysBackup.toJson(SavedKeys()))
        assertTrue(result.isFailure)
        assertEquals("The file has no keys in it", result.exceptionOrNull()?.message)
    }

    @Test
    fun a_null_value_is_treated_as_empty() {
        val parsed = KeysBackup.parse("""{"app":"snag-keys","gemini_api_key":null,"tavily_api_key":"t"}""").getOrThrow()
        assertEquals("", parsed.gemini)
        assertEquals("t", parsed.tavily)
        assertFalse(parsed.isEmpty)
    }
}
