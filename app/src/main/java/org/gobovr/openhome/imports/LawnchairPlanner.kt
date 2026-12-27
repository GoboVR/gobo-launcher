package org.gobovr.openhome.imports

import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.core.GridRect
import org.gobovr.openhome.data.DOCK_CAPACITY
import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage
import org.gobovr.openhome.data.ItemType
import org.gobovr.openhome.data.MAX_GRID_COLUMNS
import org.gobovr.openhome.data.MAX_GRID_ROWS
import org.gobovr.openhome.data.MIN_GRID_COLUMNS
import org.gobovr.openhome.data.MIN_GRID_ROWS

/** One row from Lawnchair's launcher.db favorites table. */
data class LawnchairFavorite(
    val id: Long,
    val title: String?,
    val intent: String?,
    val container: Long,
    val screen: Int,
    val cellX: Int,
    val cellY: Int,
    val spanX: Int,
    val spanY: Int,
    val itemType: Int,
    val provider: String?,
    val rank: Int,
)

data class SkippedWidget(
    val label: String,
    val provider: String,
    val installed: Boolean,
    val spanX: Int,
    val spanY: Int,
    val page: Int,
    val cellX: Int,
    val cellY: Int,
)

data class NotFoundItem(val label: String, val detail: String?)

data class ImportedFolder(val label: String, val appKeys: List<String>)

data class LawnchairImportPlan(
    val pages: List<HomePage>,
    val dock: List<String>,
    val hiddenApps: Set<String>,
    val gridColumns: Int,
    val gridRows: Int,
    val gridChanged: Boolean,
    val iconPackPackage: String?,
    val appsPlaced: Int,
    val folders: List<ImportedFolder>,
    val widgetsSkipped: List<SkippedWidget>,
    val notFound: List<NotFoundItem>,
    val settingsApplied: List<String>,
    val settingsSkipped: List<String>,
)

/**
 * Turns Lawnchair database rows and preferences into an OpenHome layout plan. Pure Kotlin, so it
 * can be unit-tested. It never touches the repository: the caller applies the plan only after the
 * whole backup has been read and checked.
 */
object LawnchairPlanner {
    const val CONTAINER_WORKSPACE = -100L
    const val CONTAINER_HOTSEAT = -101L
    const val CONTAINER_HOTSEAT_OLD = -1L

    const val TYPE_APPLICATION = 0
    const val TYPE_SHORTCUT = 1
    const val TYPE_FOLDER = 2
    const val TYPE_WIDGET = 4
    const val TYPE_DEEP_SHORTCUT = 6

    private const val OLD_WIDGET_TYPE = 3

    fun plan(
        backup: LawnchairBackup,
        favorites: List<LawnchairFavorite>,
        installed: Map<String, String>,
        widgetLabels: Map<String, String>,
        iconPackAvailable: Boolean,
        iconPackLabel: String?,
        currentHidden: Set<String>,
    ): LawnchairImportPlan {
        val requestedColumns = backup.gridColumns ?: 5
        val requestedRows = backup.gridRows ?: 5
        val columns = requestedColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        val rows = requestedRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
        val gridClamped = columns != requestedColumns || rows != requestedRows

        val applied = ArrayList<String>()
        val skipped = ArrayList<String>()
        val notFound = ArrayList<NotFoundItem>()
        val widgets = ArrayList<SkippedWidget>()
        val folders = ArrayList<ImportedFolder>()

        if (backup.gridColumns == null || backup.gridRows == null) {
            applied += "Grid ${columns} × $rows (backup has no grid size; used the default)"
        } else if (gridClamped) {
            applied += "Grid $columns × $rows (backup had ${requestedColumns} × $requestedRows; " +
                "adjusted to fit OpenHome's 4–6 range)"
        } else {
            applied += "Grid $columns × $rows"
        }

        val workspaceRows = favorites.filter { it.container == CONTAINER_WORKSPACE }
        val hotseatRows = favorites.filter {
            it.container == CONTAINER_HOTSEAT || it.container == CONTAINER_HOTSEAT_OLD
        }
        val folderRows = favorites.filter { it.itemType == TYPE_FOLDER && it.container == CONTAINER_WORKSPACE }
        val folderIds = folderRows.map { it.id }.toSet()

        // Page order: workspace_screen_order first, then any extra screens found in the database.
        val presentScreens = LinkedHashSet<Int>()
        for (screen in backup.screenOrder) presentScreens += screen
        for (row in workspaceRows) if (row.screen >= 0) presentScreens += row.screen
        if (presentScreens.isEmpty()) presentScreens += 0
        val orderedScreens = presentScreens.toList()
        val pageItems = orderedScreens.mapTo(ArrayList<ArrayList<HomeItem>>()) { ArrayList() }
        var nextId = 1

        fun newItemId(prefix: String): String = "import-$prefix-${nextId++}"

        fun placeOnPage(pageIndex: Int, item: HomeItem): Int {
            val list = pageItems[pageIndex]
            val occupied = GridLayoutHelper.occupiedRects(list)
            val preferred = GridRect(item.x, item.y, 1, 1)
            val rect = if (GridLayoutHelper.isPlacementValid(preferred, occupied, columns, rows)) {
                preferred
            } else {
                GridLayoutHelper.findFreeRect(occupied, 1, 1, columns, rows)
            }
            if (rect != null) {
                list += item.copy(x = rect.x, y = rect.y, spanX = 1, spanY = 1)
                return pageIndex
            }
            // Page is full: append a new page at the end so nothing is lost.
            pageItems += arrayListOf(item.copy(x = 0, y = 0, spanX = 1, spanY = 1))
            return pageItems.lastIndex
        }

        var appsPlaced = 0

        for ((pageIndex, screen) in orderedScreens.withIndex()) {
            val itemRows = workspaceRows.filter { it.screen == screen && it.itemType != TYPE_FOLDER }
            val folderRowsOnPage = folderRows.filter { it.screen == screen }
            val rowsOnPage = (itemRows + folderRowsOnPage)
                .sortedWith(compareBy({ it.cellY }, { it.cellX }, { it.rank }, { it.id }))
            for (row in rowsOnPage) {
                when (row.itemType) {
                    TYPE_APPLICATION, TYPE_SHORTCUT, TYPE_DEEP_SHORTCUT -> {
                        val key = resolveIntentComponent(row.intent, installed)
                        if (key == null) {
                            notFound += NotFoundItem(
                                label = cleanLabel(row.title) ?: "Shortcut",
                                detail = if (row.itemType == TYPE_DEEP_SHORTCUT) {
                                    "deep shortcut on page ${pageIndex + 1}"
                                } else {
                                    "on page ${pageIndex + 1}"
                                },
                            )
                        } else {
                            val item = HomeItem(
                                id = newItemId("app"),
                                type = ItemType.APP,
                                x = row.cellX.coerceAtLeast(0),
                                y = row.cellY.coerceAtLeast(0),
                                componentKey = key,
                                label = if (row.title != null) cleanLabel(row.title) else null,
                            )
                            placeOnPage(pageIndex, item)
                            appsPlaced++
                        }
                    }
                    TYPE_FOLDER -> {
                        val children = favorites
                            .filter { it.container == row.id }
                            .sortedWith(compareBy({ it.rank }, { it.cellY }, { it.cellX }, { it.id }))
                        val keys = LinkedHashSet<String>()
                        for (child in children) {
                            when (child.itemType) {
                                TYPE_APPLICATION, TYPE_SHORTCUT, TYPE_DEEP_SHORTCUT -> {
                                    val key = resolveIntentComponent(child.intent, installed)
                                    if (key == null) {
                                        notFound += NotFoundItem(
                                            label = cleanLabel(child.title) ?: "Shortcut",
                                            detail = "in folder ${cleanLabel(row.title) ?: "Folder"}",
                                        )
                                    } else {
                                        keys += key
                                    }
                                }
                                TYPE_WIDGET -> widgets += skippedWidget(child, pageIndex, widgetLabels)
                                else -> Unit
                            }
                        }
                        val label = cleanLabel(row.title) ?: "Folder"
                        if (keys.isEmpty()) {
                            notFound += NotFoundItem(label = label, detail = "folder on page ${pageIndex + 1} is empty")
                        } else {
                            val folder = ImportedFolder(label, keys.toList())
                            folders += folder
                            placeOnPage(
                                pageIndex,
                                HomeItem(
                                    id = newItemId("folder"),
                                    type = ItemType.FOLDER,
                                    x = row.cellX.coerceAtLeast(0),
                                    y = row.cellY.coerceAtLeast(0),
                                    label = label,
                                    folderApps = folder.appKeys,
                                ),
                            )
                        }
                    }
                    TYPE_WIDGET, OLD_WIDGET_TYPE -> widgets += skippedWidget(row, pageIndex, widgetLabels)
                    else -> Unit
                }
            }
        }

        // Dock (hotseat): keep the on-screen left-to-right order and the 4-app capacity.
        val dockRows = hotseatRows
            .filter { it.itemType != TYPE_WIDGET && it.itemType != OLD_WIDGET_TYPE && it.itemType != TYPE_FOLDER }
            .sortedWith(compareBy({ it.cellX }, { it.rank }, { it.id }))
        val dock = ArrayList<String>()
        var dockExtras = 0
        for (row in dockRows) {
            val key = resolveIntentComponent(row.intent, installed)
            if (key == null) {
                notFound += NotFoundItem(cleanLabel(row.title) ?: "Dock shortcut", "in the dock")
            } else if (key in dock) {
                continue
            } else if (dock.size < DOCK_CAPACITY) {
                dock += key
            } else {
                dockExtras++
            }
        }
        for (row in hotseatRows.filter { it.itemType == TYPE_WIDGET || it.itemType == OLD_WIDGET_TYPE }) {
            widgets += skippedWidget(row, 0, widgetLabels)
        }
        for (row in hotseatRows.filter { it.itemType == TYPE_FOLDER }) {
            notFound += NotFoundItem(cleanLabel(row.title) ?: "Folder", "in the dock (folders are not supported in the dock)")
        }
        if (dock.isNotEmpty()) applied += "Dock: ${dock.size} app${if (dock.size == 1) "" else "s"}"
        if (dockExtras > 0) {
            skipped += "Dock: $dockExtras extra item${if (dockExtras == 1) "" else "s"} (OpenHome's dock holds $DOCK_CAPACITY)"
        }

        // Hidden apps: strip the Lawnchair profile suffix ("#0") and keep only installed apps.
        val addedHidden = LinkedHashSet<String>()
        for (raw in backup.hiddenApps) {
            val key = resolveComponentKey(stripProfileSuffix(raw), null, installed) ?: continue
            if (key !in currentHidden) addedHidden += key
        }
        if (backup.hiddenApps.isNotEmpty()) {
            applied += if (addedHidden.isEmpty()) {
                "Hidden apps: none added (${backup.hiddenApps.size} in backup, not installed or already hidden)"
            } else {
                "Hidden apps: ${addedHidden.size} added"
            }
        }

        // Icon pack.
        var iconPackPackage: String? = null
        val pack = backup.iconPackPackage
        if (pack != null) {
            if (iconPackAvailable) {
                iconPackPackage = pack
                applied += "Icon pack: ${iconPackLabel ?: pack}"
            } else {
                skipped += "Icon pack: ${iconPackLabel ?: pack} ($pack) is not installed as an " +
                    "exported icon pack APK"
            }
        }

        // Lawnchair settings OpenHome cannot apply.
        if (backup.themedIcons == true) skipped += "Themed icons (Material You): not supported yet"
        backup.feedProvider?.let {
            skipped += "Feed provider (Lawnchair: $it): not copied. Choose one in Settings > News feed."
        }
        backup.smartspaceMode?.let {
            skipped += "At a Glance / smartspace: not supported"
        }
        val doubleTap = backup.doubleTapHandler
        if (doubleTap != null && !doubleTap.equals("{\"type\":\"noOp\"}", ignoreCase = true)) {
            skipped += "Double-tap gesture: not supported"
        }
        backup.searchAlgorithm?.let {
            skipped += "Search algorithm ($it): OpenHome searches app names only"
        }
        val dockSearch = backup.dockSearchProvider
        if (dockSearch != null) {
            if (dockSearch.equals("duckduckgo", ignoreCase = true)) {
                applied += "Search bar: DuckDuckGo (already used)"
            } else {
                skipped += "Search bar provider ($dockSearch): OpenHome uses DuckDuckGo"
            }
        }
        backup.hotseatMode?.let {
            if (!it.equals("lawnchair", ignoreCase = true)) skipped += "Hotseat mode ($it): not supported"
        }

        val pages = pageItems.map { HomePage(it.toList()) }.ifEmpty { listOf(HomePage()) }
        return LawnchairImportPlan(
            pages = pages,
            dock = dock,
            hiddenApps = addedHidden,
            gridColumns = columns,
            gridRows = rows,
            gridChanged = backup.gridColumns != null && backup.gridRows != null,
            iconPackPackage = iconPackPackage,
            appsPlaced = appsPlaced,
            folders = folders,
            widgetsSkipped = widgets,
            notFound = notFound,
            settingsApplied = applied,
            settingsSkipped = skipped,
        )
    }

    private fun skippedWidget(
        row: LawnchairFavorite,
        pageIndex: Int,
        widgetLabels: Map<String, String>,
    ): SkippedWidget {
        val provider = row.provider?.trim().orEmpty()
        val key = normalizeComponentKey(provider)
        val label = widgetLabels[key]
        val fallback = if (provider.isEmpty()) {
            "Widget"
        } else {
            val pkg = provider.substringBefore('/')
            val simple = provider.substringAfter('/').substringAfterLast('.')
            "$simple ($pkg)"
        }
        return SkippedWidget(
            label = label ?: fallback,
            provider = provider,
            installed = label != null,
            spanX = row.spanX.coerceAtLeast(1),
            spanY = row.spanY.coerceAtLeast(1),
            page = pageIndex + 1,
            cellX = row.cellX.coerceAtLeast(0),
            cellY = row.cellY.coerceAtLeast(0),
        )
    }

    /** Resolves a Launcher3 intent URI to an installed "package/activity" key, or null. */
    fun resolveIntentComponent(intent: String?, installed: Map<String, String>): String? {
        if (intent.isNullOrBlank()) return null
        val component = extractIntentPart(intent, "component")
        val pkg = extractIntentPart(intent, "package")
        return resolveComponentKey(component, pkg, installed)
    }

    private fun extractIntentPart(intent: String, name: String): String? {
        val marker = "$name="
        val start = intent.indexOf(marker)
        if (start < 0) return null
        val from = start + marker.length
        val end = intent.indexOf(';', from).let { if (it < 0) intent.length else it }
        return intent.substring(from, end).trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Tries the exact component first, then falls back to the only launcher activity of the
     * package. That keeps apps that renamed their launcher activity in an update.
     */
    fun resolveComponentKey(
        rawComponent: String?,
        packageName: String?,
        installed: Map<String, String>,
    ): String? {
        val component = rawComponent?.trim()?.takeIf { it.isNotEmpty() }
        if (component != null) {
            val normalized = normalizeComponentKey(component)
            if (normalized in installed) return normalized
            val pkg = normalized.substringBefore('/')
            val candidates = installed.keys.filter { it.substringBefore('/') == pkg }
            if (candidates.size == 1) return candidates.first()
        }
        val pkg = packageName?.trim()?.takeIf { it.isNotEmpty() }
            ?: component?.substringBefore('/')?.takeIf { it.isNotEmpty() }
        if (pkg != null) {
            val candidates = installed.keys.filter { it.substringBefore('/') == pkg }
            if (candidates.size == 1) return candidates.first()
        }
        return null
    }

    /** "pkg/.Main" becomes "pkg/pkg.Main"; "pkg/Main" becomes "pkg/pkg.Main". */
    fun normalizeComponentKey(raw: String): String {
        val slash = raw.indexOf('/')
        if (slash <= 0 || slash == raw.lastIndex) return raw
        val pkg = raw.substring(0, slash)
        val activity = raw.substring(slash + 1)
        val full = when {
            activity.startsWith(".") -> pkg + activity
            activity.contains('.') -> activity
            else -> "$pkg.$activity"
        }
        return "$pkg/$full"
    }

    private fun stripProfileSuffix(raw: String): String {
        val value = raw.trim()
        val hash = value.lastIndexOf('#')
        if (hash <= 0) return value
        val suffix = value.substring(hash + 1)
        return if (suffix.isNotEmpty() && suffix.all { it.isDigit() }) value.substring(0, hash) else value
    }

    private fun cleanLabel(raw: String?): String? =
        raw?.replace('\u00A0', ' ')?.trim()?.takeIf { it.isNotEmpty() }
}
