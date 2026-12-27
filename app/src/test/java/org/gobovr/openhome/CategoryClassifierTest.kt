package org.gobovr.openhome

import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryClassifierTest {
    @Test
    fun androidCategoriesWinWhenPresent() {
        assertEquals(AutoCategory.GAMES, CategoryClassifier.classify("com.unknown", "Mystery", 0))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.unknown", "Mystery", 1))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.unknown", "Mystery", 2))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.unknown", "Mystery", 3))
        assertEquals(AutoCategory.SOCIAL, CategoryClassifier.classify("com.unknown", "Mystery", 4))
        assertEquals(AutoCategory.NEWS, CategoryClassifier.classify("com.unknown", "Mystery", 5))
        assertEquals(AutoCategory.TRAVEL, CategoryClassifier.classify("com.unknown", "Mystery", 6))
        assertEquals(AutoCategory.PRODUCTIVITY, CategoryClassifier.classify("com.unknown", "Mystery", 7))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.unknown", "Mystery", 8))
    }

    @Test
    fun commonAppsFallIntoUsefulCategories() {
        assertEquals(AutoCategory.GAMES, CategoryClassifier.classify("com.mojang.minecraftpe", "Minecraft"))
        assertEquals(AutoCategory.SHOPPING, CategoryClassifier.classify("com.amazon.mShop.android.shopping", "Amazon Shopping"))
        assertEquals(AutoCategory.COMMUNICATION, CategoryClassifier.classify("com.whatsapp", "WhatsApp"))
        assertEquals(AutoCategory.COMMUNICATION, CategoryClassifier.classify("com.google.android.apps.messaging", "Messages"))
        assertEquals(AutoCategory.COMMUNICATION, CategoryClassifier.classify("com.google.android.gm", "Gmail"))
        assertEquals(AutoCategory.SOCIAL, CategoryClassifier.classify("com.instagram.android", "Instagram"))
        assertEquals(AutoCategory.SOCIAL, CategoryClassifier.classify("com.reddit.frontpage", "Reddit"))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.spotify.music", "Spotify"))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.google.android.youtube", "YouTube"))
        assertEquals(AutoCategory.MEDIA, CategoryClassifier.classify("com.sec.android.app.camera", "Camera"))
        assertEquals(AutoCategory.PRODUCTIVITY, CategoryClassifier.classify("com.google.android.calendar", "Calendar"))
        assertEquals(AutoCategory.PRODUCTIVITY, CategoryClassifier.classify("com.example.notes", "Notes"))
        assertEquals(AutoCategory.FINANCE, CategoryClassifier.classify("com.paypal.android.p2pmobile", "PayPal"))
        assertEquals(AutoCategory.TRAVEL, CategoryClassifier.classify("com.ubercab", "Uber"))
        assertEquals(AutoCategory.HEALTH, CategoryClassifier.classify("com.fitbit.FitbitMobile", "Fitbit"))
        assertEquals(AutoCategory.NEWS, CategoryClassifier.classify("com.google.android.apps.magazines", "Google News"))
    }

    @Test
    fun storesBrowsersAndSystemToolsAreTools() {
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.android.vending", "Google Play Store"))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.sec.android.app.samsungapps", "Galaxy Store"))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.android.chrome", "Chrome"))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.sec.android.app.sbrowser", "Samsung Internet"))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.android.settings", "Settings"))
        assertEquals(AutoCategory.TOOLS, CategoryClassifier.classify("com.google.android.apps.nbu.files", "Files"))
    }

    @Test
    fun unknownAppsAreUncategorized() {
        assertEquals(AutoCategory.OTHER, CategoryClassifier.classify("com.example.random", "Random"))
        assertEquals(AutoCategory.OTHER, CategoryClassifier.classify("org.zeta.thing", "Thing"))
    }
}
