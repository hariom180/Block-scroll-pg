package com.secondmind.app.data.remote

import com.secondmind.app.data.local.AiLogEntry
import com.secondmind.app.data.local.UserSettings
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** [code] is the HTTP status, or 0 when no answer arrived. */
class BackupAiException(val code: Int, message: String) : IOException(message)

data class BackupReply(val text: String, val tokens: Long)

/**
 * The backup AI: Gemma 4 on Cloudflare Workers AI (free: 10,000 Neurons a day, no card, no training on your data).
 * It only does text jobs (answering questions about saves, search words), and takes over when Gemini's free limit
 * is used up. Videos and pictures always stay with Gemini.
 */
class BackupAiClient(
    private val settings: () -> UserSettings,
    private val baseUrl: String = "https://api.cloudflare.com/client/v4/accounts/{account}/ai/v1",
    private val onLog: (AiLogEntry) -> Unit = {}
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun isConfigured(): Boolean = settings().let { it.backupAccountId.isNotBlank() && it.backupApiToken.isNotBlank() }

    fun ask(records: List<String>, question: String, total: Int, indexMode: Boolean, library: List<String> = emptyList()): AskReply {
        val reply = complete(
            system = AskFormat.systemFor(indexMode),
            user = AskFormat.askUserText(records, question, total, indexMode, library),
            maxTokens = 700,
            purpose = if (indexMode) "Ask (index)" else "Ask"
        )
        return AskFormat.parseAsk(reply.text, reply.tokens)
    }

    fun suggestAliases(lines: List<String>): Map<Int, List<String>> {
        if (lines.isEmpty()) return emptyMap()
        val reply = complete(AskFormat.aliasPrompt, AskFormat.aliasUserText(lines), 2500, "Search words")
        return AskFormat.parseAliasReply(reply.text)
    }

    /** One tiny question, so the person can tell the account ID and token work. */
    fun test(accountId: String, token: String): Result<String> = runCatching {
        val started = System.currentTimeMillis()
        val reply = complete("Reply with only OK.", "Say OK.", 16, "Key test", accountId.trim(), token.trim())
        val seconds = "%.1f".format(java.util.Locale.US, (System.currentTimeMillis() - started) / 1000.0)
        "Connected. $MODEL replied in ${seconds}s (${reply.text.trim().take(20)})."
    }

    fun complete(
        system: String,
        user: String,
        maxTokens: Int,
        purpose: String,
        accountId: String = settings().backupAccountId.trim(),
        token: String = settings().backupApiToken.trim()
    ): BackupReply {
        if (!ACCOUNT_ID.matches(accountId)) throw BackupAiException(0, "The Cloudflare Account ID looks wrong. It is about 32 letters and digits.")
        if (token.isBlank()) throw BackupAiException(0, "Add your Cloudflare API token first.")

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject().put("model", MODEL).put("messages", messages).put("max_tokens", maxTokens)

        val request = Request.Builder()
            .url(baseUrl.replace("{account}", accountId).trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        val started = System.currentTimeMillis()
        val reply = try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val millis = System.currentTimeMillis() - started
                if (!response.isSuccessful) {
                    val message = errorMessage(response.code, text)
                    onLog(AiLogEntry(System.currentTimeMillis(), "Backup AI", response.code, millis, message))
                    throw BackupAiException(response.code, message)
                }
                val read = readReply(text)
                onLog(AiLogEntry(System.currentTimeMillis(), "Backup AI", response.code, millis, "$purpose: ${read.tokens} tokens"))
                read
            }
        } catch (e: BackupAiException) {
            throw e
        } catch (e: IOException) {
            val message = "Could not reach the backup AI. Check the internet."
            onLog(AiLogEntry(System.currentTimeMillis(), "Backup AI", 0, System.currentTimeMillis() - started, message))
            throw BackupAiException(0, message)
        }
        return reply
    }

    /** The reply is the usual chat shape, either at the top or wrapped in "result". */
    private fun readReply(raw: String): BackupReply {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: throw BackupAiException(200, "The backup AI sent something unreadable.")
        val root = obj.optJSONObject("result") ?: obj
        val content = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "").orEmpty()
        if (content.isBlank()) throw BackupAiException(200, "The backup AI sent an empty reply.")
        val tokens = root.optJSONObject("usage")?.optLong("total_tokens", 0L) ?: 0L
        return BackupReply(content.trim(), tokens)
    }

    private fun errorMessage(code: Int, raw: String): String {
        val said = runCatching { JSONObject(raw).optJSONArray("errors")?.optJSONObject(0)?.optString("message", "") }.getOrNull().orEmpty()
        return when (code) {
            401, 403 -> "Cloudflare did not accept this token or Account ID."
            429 -> "The backup AI's free allowance for today is used up."
            else -> said.take(160).ifBlank { "The backup AI answered with an error ($code)." }
        }
    }

    companion object {
        const val MODEL = "@cf/google/gemma-4-26b-a4b-it"
        private val ACCOUNT_ID = Regex("^[A-Za-z0-9]{8,64}$")
    }
}
