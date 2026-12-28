package com.secondmind.app.data.remote

import com.secondmind.app.data.local.AiLogEntry
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

data class GitHubRepo(val fullName: String, val url: String, val description: String, val stars: Int) {
    val name: String get() = fullName.substringAfter('/')
}

/** What GitHub said about one owner/name pair. [Unknown] means "could not find out" (no network, rate limit): never "it does not exist". */
sealed interface RepoLookup {
    data class Found(val repo: GitHubRepo) : RepoLookup
    object Missing : RepoLookup
    object Unknown : RepoLookup
}

/**
 * Checks GitHub projects through GitHub's public API (no key; 60 questions an hour per phone is plenty).
 * A repository link from a video is kept only if GitHub knows it; otherwise the repository is searched by name.
 */
class GitHubClient(
    private val baseUrl: String = "https://api.github.com",
    private val onLog: (AiLogEntry) -> Unit = {}
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun request(url: okhttp3.HttpUrl): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Snag-Android")
        .build()

    fun repo(owner: String, name: String): RepoLookup {
        val url = "${baseUrl.trimEnd('/')}/repos/${owner.trim()}/${name.trim()}".toHttpUrl()
        return try {
            http.newCall(request(url)).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> parseRepo(JSONObject(text))?.let { RepoLookup.Found(it) } ?: RepoLookup.Unknown
                    response.code == 404 || response.code == 410 -> RepoLookup.Missing
                    else -> {
                        log(response.code, "Repo check '$owner/$name' did not finish (${response.code}).")
                        RepoLookup.Unknown
                    }
                }
            }
        } catch (e: IOException) {
            RepoLookup.Unknown
        } catch (e: org.json.JSONException) {
            RepoLookup.Unknown
        }
    }

    /** Repositories whose name or description match, best match first. Empty when GitHub could not be asked. */
    fun search(query: String): List<GitHubRepo> {
        val url = "${baseUrl.trimEnd('/')}/search/repositories".toHttpUrl().newBuilder()
            .addQueryParameter("q", "${query.trim().take(100)} in:name,description")
            .addQueryParameter("per_page", "6")
            .build()
        return try {
            http.newCall(request(url)).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    log(response.code, "Repo search did not finish (${response.code}).")
                    return emptyList()
                }
                val arr = JSONObject(text).optJSONArray("items") ?: return emptyList()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> parseRepo(o) } }
            }
        } catch (e: IOException) {
            emptyList()
        } catch (e: org.json.JSONException) {
            emptyList()
        }
    }

    private fun log(code: Int, message: String) {
        onLog(AiLogEntry(System.currentTimeMillis(), "GitHub", code, 0, message))
    }

    private fun parseRepo(o: JSONObject): GitHubRepo? {
        val full = o.optString("full_name", "").trim()
        val html = o.optString("html_url", "").trim()
        if (full.isEmpty() || !full.contains('/') || !html.startsWith("https://github.com/")) return null
        return GitHubRepo(
            fullName = full,
            url = html,
            description = o.optString("description", "").takeIf { it != "null" }.orEmpty().trim().take(160),
            stars = o.optInt("stargazers_count", 0)
        )
    }

    companion object {
        /** First path words that are GitHub pages, not an owner. */
        private val NOT_OWNERS = setOf(
            "features", "topics", "orgs", "marketplace", "sponsors", "settings", "explore", "search", "about", "pricing",
            "collections", "trending", "login", "join", "apps", "notifications", "issues", "pulls", "enterprise",
            "readme", "customer-stories", "security", "team", "events", "new", "organizations", "users", "codespaces"
        )

        /** ("owner", "name") for an address like https://github.com/owner/name(/anything); null for anything else. */
        fun parseRepoUrl(url: String): Pair<String, String>? {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
            val host = uri.host.orEmpty().removePrefix("www.").lowercase()
            if (host != "github.com") return null
            val parts = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
            if (parts.size < 2) return null
            val owner = parts[0]
            val name = parts[1].removeSuffix(".git")
            if (owner.lowercase() in NOT_OWNERS || name.isBlank()) return null
            val valid = Regex("""[A-Za-z0-9_.\-]+""")
            if (!valid.matches(owner) || !valid.matches(name)) return null
            return owner to name
        }

        /** The repository that really is [label], or null when none is clearly it (a wrong project is worse than a search link). */
        fun bestMatch(label: String, repos: List<GitHubRepo>): GitHubRepo? {
            val want = squash(label)
            if (want.length < 3) return null
            val exact = repos.filter { squash(it.name) == want }
            if (exact.isNotEmpty()) return exact.maxByOrNull { it.stars }
            // "Open WebUI" for open-webui/open-webui, "ComfyUI manager" for ltdrdata/ComfyUI-Manager: the whole name is inside.
            if (want.length >= 5) {
                val inside = repos.filter { squash(it.fullName).contains(want) || squash(it.name).let { n -> n.length >= 5 && want.contains(n) } }
                if (inside.isNotEmpty()) return inside.maxByOrNull { it.stars }
            }
            return null
        }

        private fun squash(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }
    }
}
