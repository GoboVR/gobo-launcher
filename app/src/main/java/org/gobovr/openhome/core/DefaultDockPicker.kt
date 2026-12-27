package org.gobovr.openhome.core

import java.util.Locale

data class DockCandidate(
    val key: String,
    val packageName: String,
    val label: String,
)

/**
 * Picks a small first-run dock (phone, messages, browser, camera) when those apps exist.
 * It only runs once; after that the dock belongs to the user.
 */
object DefaultDockPicker {
    private val priorityHints = listOf(
        listOf("dialer", "phone", "contacts"),
        listOf("messaging", "messages", "sms", "mms"),
        listOf("browser", "internet", "chrome", "firefox", "duckduckgo", "sbrowser"),
        listOf("camera"),
    )

    private val fallbackHints = listOf(
        listOf("settings"),
        listOf("clock", "alarm"),
        listOf("calculator"),
        listOf("gallery", "photos"),
        listOf("my files", "files", "file manager"),
        listOf("calendar"),
        listOf("notes"),
    )

    fun pick(candidates: List<DockCandidate>, capacity: Int = 4): List<String> {
        if (capacity <= 0) return emptyList()
        val picked = ArrayList<String>(capacity)
        val used = HashSet<String>()

        fun score(candidate: DockCandidate, hints: List<String>): Boolean {
            val text = (candidate.packageName + " " + candidate.label).lowercase(Locale.ROOT)
            return hints.any { text.contains(it) }
        }

        for (hints in priorityHints) {
            if (picked.size >= capacity) break
            val match = candidates.firstOrNull { it.key !in used && score(it, hints) } ?: continue
            picked += match.key
            used += match.key
        }

        for (hints in fallbackHints) {
            if (picked.size >= capacity) break
            val match = candidates.firstOrNull { it.key !in used && score(it, hints) } ?: continue
            picked += match.key
            used += match.key
        }

        for (candidate in candidates) {
            if (picked.size >= capacity) break
            if (used.add(candidate.key)) picked += candidate.key
        }
        return picked
    }
}
