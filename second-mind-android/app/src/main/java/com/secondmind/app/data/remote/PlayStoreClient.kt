package com.secondmind.app.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Gets an app's own icon from its Google Play page. The page is public and lists its icon in the page header
 * (the same picture a share preview uses). Nothing is guessed: no icon on the page means no icon.
 */
class PlayStoreClient(
    private val baseUrl: String = "https://play.google.com"
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    /** The icon address, or null when the page has none or the app does not exist. Throws [IOException] when Play could not be reached. */
    fun icon(packageName: String): String? {
        val pkg = packageName.trim()
        if (!PACKAGE.matches(pkg)) return null
        val url = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegments("store/apps/details")
            .addQueryParameter("id", pkg)
            .addQueryParameter("hl", "en")
            .addQueryParameter("gl", "in")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ImdbClient.BROWSER_UA)
            .header("Accept-Language", "en-IN,en;q=0.9")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("Play Store answered ${response.code}")
            return iconFrom(response.body?.string().orEmpty())
        }
    }

    companion object {
        private val PACKAGE = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$""")
        private val JSON_LD_IMAGE = Regex("\"image\"\\s*:\\s*\"(https:[^\"]+)\"")
        private val OG_IMAGE = Regex("<meta[^>]+(?:property|name)=\"(?:og|twitter):image\"[^>]+content=\"(https:[^\"]+)\"", RegexOption.IGNORE_CASE)
        private val OG_IMAGE_REVERSED = Regex("<meta[^>]+content=\"(https:[^\"]+)\"[^>]+(?:property|name)=\"(?:og|twitter):image\"", RegexOption.IGNORE_CASE)

        /** The package name in a Play Store app address, or null (a Play search address has none). */
        fun packageOf(url: String): String? = runCatching {
            val u = URI(url.trim())
            if (u.host.orEmpty().removePrefix("www.") != "play.google.com") return null
            if (!u.path.orEmpty().startsWith("/store/apps/details")) return null
            val id = u.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("id=") }?.removePrefix("id=").orEmpty()
            id.takeIf { PACKAGE.matches(it) }
        }.getOrNull()

        /** The icon picture on a page: the page data first, then the share-preview tags. Only Google's picture hosts count. */
        fun iconFrom(html: String): String? {
            val candidates = sequenceOf(
                JSON_LD_IMAGE.find(html)?.groupValues?.get(1),
                OG_IMAGE.find(html)?.groupValues?.get(1),
                OG_IMAGE_REVERSED.find(html)?.groupValues?.get(1)
            )
            for (raw in candidates) {
                val c = raw?.replace("&amp;", "&")?.replace("\\u003d", "=")?.replace("\\/", "/") ?: continue
                if (!c.contains("googleusercontent.com")) continue
                return resize(c, 256)
            }
            return null
        }

        /** Google's picture hosts take the size after the last "=" ("...=w480-h960-rw" becomes "...=s256-rw"). */
        fun resize(url: String, size: Int): String {
            val cut = url.lastIndexOf('=')
            val base = if (cut > url.indexOf("googleusercontent.com")) url.substring(0, cut) else url
            return "$base=s$size-rw"
        }
    }
}
