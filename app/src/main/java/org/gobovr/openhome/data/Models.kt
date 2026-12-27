package org.gobovr.openhome.data

import org.gobovr.openhome.core.AutoCategory

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ItemType { APP, WIDGET, FOLDER }

/** Number of app shortcuts in the dock. The drawer button is pinned and does not count. */
const val DOCK_CAPACITY = 4

val GRID_CHOICES: List<Pair<Int, Int>> = listOf(4 to 4, 4 to 5, 4 to 6, 5 to 5, 5 to 6, 6 to 6)
val ICON_SIZE_CHOICES_DP: List<Int> = listOf(40, 44, 48, 52, 56, 60, 64)

const val MIN_GRID_COLUMNS = 4
const val MAX_GRID_COLUMNS = 6
const val MIN_GRID_ROWS = 4
const val MAX_GRID_ROWS = 6
const val MIN_ICON_SIZE_DP = 36
const val MAX_ICON_SIZE_DP = 72
const val MAX_CATEGORY_NAME_LENGTH = 40

data class LauncherSettings(
    val gridColumns: Int = 5,
    val gridRows: Int = 5,
    val iconSizeDp: Int = 48,
    val showDock: Boolean = true,
    val showSearchBar: Boolean = true,
    val showPageIndicator: Boolean = true,
    val showFeed: Boolean = true,
    /** Package name of the chosen Discover feed provider. Null means nothing is selected. */
    val feedProvider: String? = null,
    /** Optional Google News WebView fallback. Off by default. */
    val feedWebFallback: Boolean = false,
    val promptDefaultHome: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val hiddenApps: Set<String> = emptySet(),
    val iconPackPackage: String? = null,
    /** Custom names for automatic categories, keyed by AutoCategory.name. Empty means defaults. */
    val autoCategoryNames: Map<String, String> = emptyMap(),
    /** User reassignment of an app to another automatic category, keyed by component key. */
    val autoCategoryOverrides: Map<String, AutoCategory> = emptyMap(),
)

data class HomeItem(
    val id: String,
    val type: ItemType,
    val x: Int,
    val y: Int,
    val spanX: Int = 1,
    val spanY: Int = 1,
    val componentKey: String? = null,
    val label: String? = null,
    val appWidgetId: Int? = null,
    /** Component keys of the apps inside a folder. Empty for apps and widgets. */
    val folderApps: List<String> = emptyList(),
) {
    val isWidget: Boolean get() = type == ItemType.WIDGET
    val isFolder: Boolean get() = type == ItemType.FOLDER
}

data class HomePage(
    val items: List<HomeItem> = emptyList(),
)

data class ManualCategory(
    val id: String,
    val name: String,
    val appKeys: Set<String> = emptySet(),
)

data class LauncherState(
    val settings: LauncherSettings = LauncherSettings(),
    val pages: List<HomePage> = listOf(HomePage()),
    val dock: List<String> = emptyList(),
    val manualCategories: List<ManualCategory> = emptyList(),
    val categoryOrder: List<String> = emptyList(),
    val dockSeeded: Boolean = false,
) {
    fun allWidgetIds(): Set<Int> = pages.asSequence()
        .flatMap { it.items.asSequence() }
        .mapNotNull { it.appWidgetId }
        .toSet()
}
