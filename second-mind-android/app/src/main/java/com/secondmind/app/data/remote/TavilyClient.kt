package com.secondmind.app.data.remote

import com.secondmind.app.data.local.AiLogEntry
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/** [code] is the HTTP status, or 0 when no answer arrived. */
class TavilyException(val code: Int, message: String) : IOException(message)

/** One real web page found by a search. The address comes from the search engine, never from an AI. */
data class WebHit(val title: String, val url: String, val snippet: String, val score: Double) {
    /** "play.google.com" for a Play Store page. */
    val host: String
        get() = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
}

/**
 * Web search through Tavily (free plan: 1,000 credits a month, no card; a basic search costs 1 credit).
 * Used to put real, working links on a card, and for the "search the web" button.
 */
class TavilyClient(
    private val baseUrl: String = "https://api.tavily.com",
    private val onLog: (AiLogEntry) -> Unit = {}
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun search(apiKey: String, query: String, domains: List<String> = emptyList(), maxResults: Int = 5): List<WebHit> {
        val body = JSONObject()
            .put("query", query.trim().take(380))
            .put("search_depth", "basic")
            .put("max_results", maxResults.coerceIn(1, 10))
        if (domains.isNotEmpty()) body.put("include_domains", JSONArray(domains))

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/search")
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        val started = System.currentTimeMillis()
        val hits = try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val millis = System.currentTimeMillis() - started
                if (!response.isSuccessful) {
                    val message = errorMessage(response.code)
                    onLog(AiLogEntry(System.currentTimeMillis(), "Tavily", response.code, millis, message))
                    throw TavilyException(response.code, message)
                }
                val found = parse(text)
                onLog(AiLogEntry(System.currentTimeMillis(), "Tavily", response.code, millis, "Search '${query.take(40)}': ${found.size} results"))
                found
            }
        } catch (e: TavilyException) {
            throw e
        } catch (e: IOException) {
            val message = "Could not reach Tavily. Check the internet and try again."
            onLog(AiLogEntry(System.currentTimeMillis(), "Tavily", 0, System.currentTimeMillis() - started, message))
            throw TavilyException(0, message)
        }
        return hits
    }

    /** One tiny search, so the person can tell the key works. Costs 1 credit. */
    fun test(apiKey: String): Result<String> = runCatching {
        val hits = search(apiKey, "Tavily", maxResults = 1)
        "Connected. Search works (${hits.size} result, 1 credit used)."
    }

    private fun errorMessage(code: Int): String = when (code) {
        401, 403 -> "Tavily did not accept this key. Copy it again from app.tavily.com."
        429 -> "Tavily is busy right now. Try again in a minute."
        432, 433 -> "This month's free Tavily credits are used up."
        else -> "Tavily answered with an error ($code)."
    }

    private fun parse(raw: String): List<WebHit> {
        val arr = runCatching { JSONObject(raw).optJSONArray("results") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<WebHit>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "").trim()
            if (!(url.startsWith("https://") || url.startsWith("http://"))) continue
            out.add(
                WebHit(
                    title = o.optString("title", "").trim().ifBlank { url },
                    url = url,
                    snippet = o.optString("content", "").trim().replace(Regex("""\s+"""), " ").take(300),
                    score = o.optDouble("score", 0.0)
                )
            )
        }
        return out
    }
}
