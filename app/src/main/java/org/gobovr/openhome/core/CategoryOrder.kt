package org.gobovr.openhome.core

import org.gobovr.openhome.data.ManualCategory

/** Stable ids for automatic and manual drawer categories, plus ordering helpers. */
object CategoryOrder {
    const val AUTO_PREFIX = "auto:"
    const val MANUAL_PREFIX = "manual:"

    fun autoId(category: AutoCategory): String = AUTO_PREFIX + category.name.lowercase()

    fun manualId(id: String): String = MANUAL_PREFIX + id

    fun autoCategoryOf(id: String): AutoCategory? {
        if (!id.startsWith(AUTO_PREFIX)) return null
        val name = id.removePrefix(AUTO_PREFIX)
        return AutoCategory.entries.firstOrNull { it.name.lowercase() == name }
    }

    fun manualIdOf(id: String): String? {
        if (!id.startsWith(MANUAL_PREFIX)) return null
        return id.removePrefix(MANUAL_PREFIX).takeIf { it.isNotBlank() }
    }

    /**
     * Returns a complete, duplicate-free order: known entries from [order] first, then any
     * automatic categories and manual categories that are not in it yet.
     */
    fun effectiveOrder(order: List<String>, manualCategories: List<ManualCategory>): List<String> {
        val valid = LinkedHashSet<String>()
        valid += AutoCategory.entries.map(::autoId)
        valid += manualCategories.map { manualId(it.id) }

        val result = LinkedHashSet<String>()
        for (id in order) {
            if (id in valid) result += id
        }
        for (id in valid) {
            result += id
        }
        return result.toList()
    }
}
