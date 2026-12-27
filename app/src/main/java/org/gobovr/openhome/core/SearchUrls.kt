package org.gobovr.openhome.core

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** URL builders for the DuckDuckGo search bar and the Google News web feed. */
object SearchUrls {
    const val DUCKDUCKGO_BASE = "https://duckduckgo.com/?q="
    const val GOOGLE_NEWS_URL = "https://news.google.com/"
    const val IPS_UNIVERSAL_URL = "https://www.iconpackstudio.com/ips-universal/"

    /** Returns null for a blank query. Spaces are encoded as %20 so the URL is easy to read. */
    fun duckDuckGoUrl(query: String): String? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return DUCKDUCKGO_BASE + encoded
    }
}
