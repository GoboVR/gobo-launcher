package org.gobovr.openhome.core

import org.gobovr.openhome.data.ManualCategory
import java.util.Locale

/** The part of an app that drawer tabs and filtering need. Keeps the model JVM-testable. */
data class DrawerApp(
    val key: String,
    val label: String,
    val autoCategory: AutoCategory,
)

enum class DrawerTabKind { AUTO, MANUAL }

data class DrawerTab(
    val id: String,
    val name: String,
    val kind: DrawerTabKind,
    val count: Int,
)

object DrawerModel {
    const val ALL_TAB_ID = "all"

    /**
     * Builds the category chips after "All". Automatic tabs appear only when at least one app is
     * in them. Manual tabs always appear, even when empty, so a new category is visible at once.
     * "Other" is the uncategorized automatic tab, and "All" always keeps every app reachable.
     */
    fun buildTabs(
        apps: List<DrawerApp>,
        manualCategories: List<ManualCategory>,
        categoryOrder: List<String>,
        autoNames: Map<String, String> = emptyMap(),
    ): List<DrawerTab> {
        val order = CategoryOrder.effectiveOrder(categoryOrder, manualCategories)
        val autoCounts = apps.groupingBy { it.autoCategory }.eachCount()
        val manualById = manualCategories.associateBy { it.id }
        val appKeys = apps.mapTo(HashSet()) { it.key }
        val tabs = ArrayList<DrawerTab>()

        for (id in order) {
            val auto = CategoryOrder.autoCategoryOf(id)
            if (auto != null) {
                val count = autoCounts[auto] ?: 0
                if (count > 0) {
                    val name = autoNames[auto.name]?.takeIf { it.isNotBlank() } ?: auto.displayName
                    tabs += DrawerTab(id, name, DrawerTabKind.AUTO, count)
                }
                continue
            }
            val manualId = CategoryOrder.manualIdOf(id) ?: continue
            val manual = manualById[manualId] ?: continue
            tabs += DrawerTab(id, manual.name, DrawerTabKind.MANUAL, manual.appKeys.count { it in appKeys })
        }
        return tabs
    }

    /** Filters by hidden state, tab and a case-insensitive label search, then sorts by label. */
    fun filterApps(
        apps: List<DrawerApp>,
        hiddenKeys: Set<String>,
        tabId: String,
        query: String,
        manualCategories: List<ManualCategory>,
    ): List<DrawerApp> {
        val q = query.trim().lowercase(Locale.ROOT)
        val visible = apps.filter { app ->
            app.key !in hiddenKeys && (q.isEmpty() || app.label.lowercase(Locale.ROOT).contains(q))
        }

        val selectedAuto = CategoryOrder.autoCategoryOf(tabId)
        val selectedManualId = CategoryOrder.manualIdOf(tabId)
        val tabApps: List<DrawerApp> = when {
            tabId == ALL_TAB_ID -> visible
            selectedAuto != null -> visible.filter { it.autoCategory == selectedAuto }
            selectedManualId != null -> {
                val category = manualCategories.firstOrNull { it.id == selectedManualId }
                // A deleted or stale tab id falls back to all apps instead of an empty drawer.
                if (category == null) visible else visible.filter { it.key in category.appKeys }
            }
            else -> visible
        }
        return tabApps.sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.key }))
    }
}
