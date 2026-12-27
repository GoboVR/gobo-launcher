package org.gobovr.openhome.core

/** Categories that are assigned automatically from Android app info and package/label hints. */
enum class AutoCategory(val displayName: String) {
    GAMES("Games"),
    SHOPPING("Shopping"),
    SOCIAL("Social"),
    COMMUNICATION("Communication"),
    MEDIA("Media"),
    PRODUCTIVITY("Productivity"),
    TOOLS("Tools"),
    FINANCE("Finance"),
    TRAVEL("Travel"),
    HEALTH("Health"),
    NEWS("News"),
    OTHER("Other"),
}
