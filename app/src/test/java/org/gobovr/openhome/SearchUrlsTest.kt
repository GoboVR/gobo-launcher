package org.gobovr.openhome

import org.gobovr.openhome.core.SearchUrls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchUrlsTest {
    @Test
    fun duckDuckGoUrlEncodesSpacesAsPercent20() {
        assertEquals("https://duckduckgo.com/?q=hello%20world", SearchUrls.duckDuckGoUrl("hello world"))
    }

    @Test
    fun duckDuckGoUrlTrimsAndEncodesSpecialCharacters() {
        assertEquals("https://duckduckgo.com/?q=c%2B%2B%20%26%20kotlin%3F", SearchUrls.duckDuckGoUrl("  c++ & kotlin?  "))
    }

    @Test
    fun duckDuckGoUrlEncodesUnicode() {
        assertEquals("https://duckduckgo.com/?q=%C3%BCber", SearchUrls.duckDuckGoUrl("über"))
    }

    @Test
    fun blankQueryHasNoUrl() {
        assertNull(SearchUrls.duckDuckGoUrl(""))
        assertNull(SearchUrls.duckDuckGoUrl("   \t\n"))
    }

    @Test
    fun feedAndIpsUrlsAreStable() {
        assertEquals("https://news.google.com/", SearchUrls.GOOGLE_NEWS_URL)
        assertEquals("https://www.iconpackstudio.com/ips-universal/", SearchUrls.IPS_UNIVERSAL_URL)
    }
}
