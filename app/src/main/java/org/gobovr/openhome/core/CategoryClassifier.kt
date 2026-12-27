package org.gobovr.openhome.core

import java.util.Locale

/**
 * Assigns an automatic drawer category.
 *
 * Android's [android.content.pm.ApplicationInfo.category] is used when an app declares one. Most
 * apps leave it undefined, so package name and label hints fill the gap. The result is only a
 * default: users can put apps into their own manual categories without changing this.
 */
object CategoryClassifier {
    // Values of ApplicationInfo.CATEGORY_* (API 26+). Copied so this file stays JVM-testable.
    private const val ANDROID_UNDEFINED = -1
    private const val ANDROID_GAME = 0
    private const val ANDROID_AUDIO = 1
    private const val ANDROID_VIDEO = 2
    private const val ANDROID_IMAGE = 3
    private const val ANDROID_SOCIAL = 4
    private const val ANDROID_NEWS = 5
    private const val ANDROID_MAPS = 6
    private const val ANDROID_PRODUCTIVITY = 7
    private const val ANDROID_ACCESSIBILITY = 8

    fun classify(packageName: String, label: String, androidCategory: Int = ANDROID_UNDEFINED): AutoCategory {
        when (androidCategory) {
            ANDROID_GAME -> return AutoCategory.GAMES
            ANDROID_AUDIO, ANDROID_VIDEO, ANDROID_IMAGE -> return AutoCategory.MEDIA
            ANDROID_SOCIAL -> return AutoCategory.SOCIAL
            ANDROID_NEWS -> return AutoCategory.NEWS
            ANDROID_MAPS -> return AutoCategory.TRAVEL
            ANDROID_PRODUCTIVITY -> return AutoCategory.PRODUCTIVITY
            ANDROID_ACCESSIBILITY -> return AutoCategory.TOOLS
        }

        val pkg = packageName.lowercase(Locale.ROOT)
        val name = label.lowercase(Locale.ROOT).trim()
        val text = "$pkg $name"

        // Play Store / Galaxy Store are tools, not shopping apps.
        if (hasAny(text, "com.android.vending", "samsungapps", "play store", "galaxy store")) {
            return AutoCategory.TOOLS
        }

        return when {
            hasAny(
                text,
                "dialer", "messaging", "messages", "sms", "mms", "whatsapp", "telegram",
                "signal", "messenger", "slack", "teams", "zoom", "skype", "viber", "wechat",
                "kakaotalk", "kakao", "gmail", "outlook", "mail", "meet", "phone", "jp.naver.line",
            ) -> AutoCategory.COMMUNICATION

            hasAny(
                text,
                "game", "minecraft", "roblox", "supercell", "clash", "brawl", "pubg", "fortnite",
                "among us", "amongus", "pokemon", "com.king.", "com.ea.", "gameloft", "rovio",
                "niantic", "innersloth", "mojang", "legends", "call of duty", "subway surf",
                "candy crush", "stumble guys",
            ) -> AutoCategory.GAMES

            hasAny(
                text,
                "facebook", "instagram", "threads", "snapchat", "tiktok", "musically", "twitter",
                "reddit", "discord", "linkedin", "pinterest", "tumblr", "mastodon", "bluesky",
                "bereal", "nextdoor", "social",
            ) -> AutoCategory.SOCIAL

            hasAny(
                text,
                "calendar", "notes", "docs", "drive", "office", "notion", "todo", "ticktick",
                "keep", "onenote", "sheets", "slides", "word", "excel", "powerpoint", "trello",
                "asana", "obsidian", "evernote", "document", "notepad",
            ) -> AutoCategory.PRODUCTIVITY

            hasAny(
                text,
                "bank", "venmo", "cashapp", "cash app", "paypal", "wallet", "crypto", "coinbase",
                "revolut", "chase", "capitalone", "capital one", "finance", "credit", "kplus",
                "monzo", "money", "payment",
            ) -> AutoCategory.FINANCE

            hasAny(
                text,
                "maps", "uber", "lyft", "airbnb", "booking", "expedia", "flight", "airline",
                "delta", "united", "transit", "navigation", "travel", "hotel", "map",
            ) -> AutoCategory.TRAVEL

            hasAny(
                text,
                "health", "fitness", "workout", "myfitnesspal", "strava", "garmin", "calm",
                "headspace", "medical", "pharmacy", "sleep", "com.fitbit", "samsung.android.app.shealth",
            ) -> AutoCategory.HEALTH

            hasAny(
                text,
                "youtube", "spotify", "netflix", "vlc", "podcast", "music", "video", "player",
                "gallery", "photos", "camera", "cinema", "plex", "jellyfin", "audible", "kindle",
                "tunein", "soundcloud", "deezer", "twitch", "radio", "media",
            ) -> AutoCategory.MEDIA

            hasAny(
                text,
                "amazon", "ebay", "shop", "aliexpress", "temu", "shein", "walmart", "target",
                "etsy", "flipkart", "mercari", "poshmark", "slickdeals", "marketplace", "cart",
            ) -> AutoCategory.SHOPPING

            hasAny(
                text,
                "browser", "chrome", "firefox", "brave", "opera", "edge", "duckduckgo", "internet",
                "settings", "calculator", "clock", "weather", "compass", "flashlight", "scanner",
                "recorder", "translate", "measure", "battery", "wifi", "vpn", "keyboard",
                "maintenance", "device care", "smartthings", "smart things", "quickshare",
                "quick share", "my files", "file", "files", "tool", "utility", "store", "launcher",
            ) -> AutoCategory.TOOLS

            hasAny(text, "news", "feed", "pulse", "newspaper", "daily", "times") -> AutoCategory.NEWS

            else -> AutoCategory.OTHER
        }
    }

    private fun hasAny(text: String, vararg words: String): Boolean = words.any { text.contains(it) }
}
