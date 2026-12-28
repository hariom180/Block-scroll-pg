package com.secondmind.app.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What looking at a web address showed. */
sealed interface PageCheck {
    /** The page opened; [title] is its <title> (may be empty). */
    data class Alive(val title: String) : PageCheck
    /** The server said "no such page" (404 / 410). */
    object Dead : PageCheck
    /** Could not tell: no network, a slow site, or a site that keeps robots out. Never treated as "wrong". */
    object Unknown : PageCheck
}

fun interface PageProbe {
    fun check(url: String): PageCheck
}

/** Looks at nothing: every address is "could not tell". */
object NoProbe : PageProbe {
    override fun check(url: String): PageCheck = PageCheck.Unknown
}

/** Opens the address once (first 64 KB only) to see that it exists and what the page calls itself. */
class HttpPageProbe : PageProbe {
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override fun check(url: String): PageCheck {
        val request = try {
            Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en")
                .build()
        } catch (e: IllegalArgumentException) {
            return PageCheck.Dead
        }
        return try {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 404 || response.code == 410 -> PageCheck.Dead
                    !response.isSuccessful -> PageCheck.Unknown
                    else -> PageCheck.Alive(titleOf(response.peekBody(65536).string()))
                }
            }
        } catch (e: IOException) {
            PageCheck.Unknown
        }
    }

    companion object {
        private val titleTag = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        fun titleOf(html: String): String = titleTag.find(html)?.groupValues?.get(1).orEmpty()
            .replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
            .replace(Regex("""\s+"""), " ").trim().take(200)
    }
}
