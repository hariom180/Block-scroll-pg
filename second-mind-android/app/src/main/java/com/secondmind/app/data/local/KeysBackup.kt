package com.secondmind.app.data.local

import org.json.JSONObject

/** The API keys, kept together so they can go into one small file and come back after a reinstall. */
data class SavedKeys(
    val gemini: String = "",
    val tavily: String = "",
    val backupAccountId: String = "",
    val backupApiToken: String = ""
) {
    /** How many real keys this holds (the Cloudflare account id is not a key, it only goes with the token). */
    val count: Int get() = listOf(gemini, tavily, backupApiToken).count { it.isNotBlank() }

    val isEmpty: Boolean
        get() = gemini.isBlank() && tavily.isBlank() && backupAccountId.isBlank() && backupApiToken.isBlank()
}

/**
 * Reads and writes the keys file. It is its own file, apart from the vault backup, so the vault backup
 * can still be shared without keys in it. The keys sit in the file as plain text: the person keeps it private.
 */
object KeysBackup {
    const val APP = "snag-keys"
    const val VERSION = 1

    fun fromSettings(settings: UserSettings): SavedKeys = SavedKeys(
        gemini = settings.geminiApiKey,
        tavily = settings.tavilyApiKey,
        backupAccountId = settings.backupAccountId,
        backupApiToken = settings.backupApiToken
    )

    fun toJson(keys: SavedKeys): String = JSONObject()
        .put("app", APP)
        .put("version", VERSION)
        .put("gemini_api_key", keys.gemini)
        .put("tavily_api_key", keys.tavily)
        .put("cloudflare_account_id", keys.backupAccountId)
        .put("cloudflare_api_token", keys.backupApiToken)
        .toString(2)

    fun parse(raw: String): Result<SavedKeys> {
        val obj = try {
            JSONObject(raw.trim().removePrefix("\uFEFF"))
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("That is not a keys file"))
        }
        if (obj.text("app") != APP) {
            return Result.failure(IllegalArgumentException("That is not a Snag keys file"))
        }
        val keys = SavedKeys(
            gemini = obj.text("gemini_api_key"),
            tavily = obj.text("tavily_api_key"),
            backupAccountId = obj.text("cloudflare_account_id"),
            backupApiToken = obj.text("cloudflare_api_token")
        )
        if (keys.isEmpty) return Result.failure(IllegalArgumentException("The file has no keys in it"))
        return Result.success(keys)
    }

    private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name, "").trim()
}
