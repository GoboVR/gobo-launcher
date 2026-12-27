package org.gobovr.openhome.data

import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryOrder
import org.gobovr.openhome.core.DefaultDockPicker
import org.gobovr.openhome.core.DockCandidate
import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.core.GridRect
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Owns the launcher state (pages, items, dock, categories, settings), persists every change as
 * JSON, and notifies UI listeners. All methods are expected to be called on the main thread.
 */
class LauncherRepository(
    private val storage: KeyValueStorage,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private var _state: LauncherState = load()
    private val listeners = CopyOnWriteArraySet<(LauncherState) -> Unit>()

    /** In-memory current home page index (not persisted; a fresh start opens the first page). */
    var currentPage: Int = 0
        private set

    val state: LauncherState get() = _state

    fun setCurrentPage(index: Int) {
        currentPage = index.coerceIn(0, _state.pages.lastIndex)
    }

    fun addListener(listener: (LauncherState) -> Unit): () -> Unit {
        listeners += listener
        listener(_state)
        return { listeners -= listener }
    }

    private fun notifyListeners() {
        for (listener in listeners) listener(_state)
    }

    private fun load(): LauncherState {
        val raw = runCatching { storage.getString(STORAGE_KEY) }.getOrNull()
        val decoded = LauncherJson.decode(raw) ?: LauncherState()
        return sanitize(decoded)
    }

    private fun persist() {
        storage.putString(STORAGE_KEY, LauncherJson.encode(_state))
    }

    private fun update(transform: (LauncherState) -> LauncherState) {
        val next = sanitize(transform(_state))
        if (next == _state) return
        _state = next
        persist()
        currentPage = currentPage.coerceIn(0, next.pages.lastIndex)
        notifyListeners()
    }

    private fun sanitize(input: LauncherState): LauncherState {
        val s = input.settings
        val settings = s.copy(
            gridColumns = s.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS),
            gridRows = s.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS),
            iconSizeDp = s.iconSizeDp.coerceIn(MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP),
            hiddenApps = s.hiddenApps.filter { it.isNotBlank() }.toSet(),
            iconPackPackage = s.iconPackPackage?.trim()?.takeIf { it.isNotEmpty() },
            feedProvider = s.feedProvider?.trim()?.takeIf { it.isNotEmpty() },
            autoCategoryNames = s.autoCategoryNames.entries.mapNotNull { (key, value) ->
                val category = runCatching { AutoCategory.valueOf(key) }.getOrNull() ?: return@mapNotNull null
                val clean = value.trim()
                if (clean.isEmpty() || clean.length > MAX_CATEGORY_NAME_LENGTH) null else category.name to clean
            }.toMap(),
            autoCategoryOverrides = s.autoCategoryOverrides.filter { (key, _) -> key.isNotBlank() },
        )

        var pages = input.pages.ifEmpty { listOf(HomePage()) }
        // Make item ids unique; corrupted or hand-edited JSON must not create ambiguous drag ids.
        val seenIds = HashSet<String>()
        var idsChanged = false
        pages = pages.map { page ->
            val items = page.items.map { item ->
                val clean = if (item.isFolder) {
                    item.copy(
                        componentKey = null,
                        appWidgetId = null,
                        folderApps = item.folderApps.filter { it.isNotBlank() }.distinct(),
                    )
                } else {
                    item.copy(folderApps = emptyList())
                }
                if (seenIds.add(clean.id)) {
                    clean
                } else {
                    idsChanged = true
                    clean.copy(id = "item-" + idGenerator())
                }
            }
            HomePage(items)
        }

        if (idsChanged || !GridLayoutHelper.isValidLayout(pages, settings.gridColumns, settings.gridRows)) {
            pages = GridLayoutHelper.reflowPages(pages, settings.gridColumns, settings.gridRows).pages
            if (pages.isEmpty()) pages = listOf(HomePage())
        }

        val seenManualIds = HashSet<String>()
        val categories = input.manualCategories.filter { it.id.isNotBlank() && seenManualIds.add(it.id) }
        val seenOrder = HashSet<String>()
        val order = input.categoryOrder.filter { it.isNotBlank() && seenOrder.add(it) }
        val dock = input.dock.filter { it.isNotBlank() }.distinct().take(DOCK_CAPACITY)

        return LauncherState(
            settings = settings,
            pages = pages,
            dock = dock,
            manualCategories = categories,
            categoryOrder = order,
            dockSeeded = input.dockSeeded,
        )
    }

    // ---------------------------------------------------------------- pages and items

    /** Adds a page with no items and switches to it. It stays empty until the user adds things. */
    fun addEmptyPage(): Int {
        // Switch to the new page before notifying listeners, so the UI renders the new page at once.
        currentPage = _state.pages.size
        update { it.copy(pages = it.pages + HomePage()) }
        return currentPage
    }

    /**
     * Deletes a page unless it is the only page. Returns the widget ids that were on it so the
     * caller can release them from the AppWidgetHost.
     */
    fun removePage(index: Int): List<Int> {
        if (index !in _state.pages.indices || _state.pages.size <= 1) return emptyList()
        val removedWidgetIds = _state.pages[index].items.mapNotNull { it.appWidgetId }
        // Adjust the page index before listeners run; update() clamps it to the new last page.
        if (index < currentPage) currentPage -= 1
        update { s -> s.copy(pages = s.pages.filterIndexed { i, _ -> i != index }) }
        return removedWidgetIds
    }

    /**
     * Adds an app shortcut at the first free cell of [pageIndex] (the current page by default).
     * Returns null when the page is full or the key is blank. It never creates a page silently.
     */
    fun addAppToPage(componentKey: String, label: String? = null, pageIndex: Int = currentPage): HomeItem? {
        if (componentKey.isBlank()) return null
        val index = pageIndex.coerceIn(0, _state.pages.lastIndex)
        val page = _state.pages[index]
        val rect = GridLayoutHelper.findFreeRect(
            GridLayoutHelper.occupiedRects(page.items),
            1,
            1,
            _state.settings.gridColumns,
            _state.settings.gridRows,
        ) ?: return null
        val item = HomeItem(
            id = "item-" + idGenerator(),
            type = ItemType.APP,
            x = rect.x,
            y = rect.y,
            spanX = 1,
            spanY = 1,
            componentKey = componentKey,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
        )
        update { s ->
            val newPages = s.pages.toMutableList()
            newPages[index] = HomePage(newPages[index].items + item)
            s.copy(pages = newPages)
        }
        return item
    }

    /** Adds a widget with an allocated and bound AppWidgetHost id. Returns false if it cannot fit. */
    fun addWidget(
        pageIndex: Int,
        appWidgetId: Int,
        label: String?,
        x: Int,
        y: Int,
        spanX: Int,
        spanY: Int,
    ): Boolean {
        if (pageIndex !in _state.pages.indices) return false
        if (appWidgetId in _state.allWidgetIds()) return false
        val itemId = "widget-$appWidgetId"
        if (_state.pages.any { page -> page.items.any { it.id == itemId } }) return false
        val page = _state.pages[pageIndex]
        val rect = GridRect(x, y, spanX, spanY)
        if (!GridLayoutHelper.isPlacementValid(
                rect,
                GridLayoutHelper.occupiedRects(page.items),
                _state.settings.gridColumns,
                _state.settings.gridRows,
            )
        ) {
            return false
        }
        val item = HomeItem(
            id = itemId,
            type = ItemType.WIDGET,
            x = x,
            y = y,
            spanX = spanX,
            spanY = spanY,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            appWidgetId = appWidgetId,
        )
        update { s ->
            val newPages = s.pages.toMutableList()
            newPages[pageIndex] = HomePage(newPages[pageIndex].items + item)
            s.copy(pages = newPages)
        }
        return true
    }

    fun findItem(itemId: String): Pair<Int, HomeItem>? {
        _state.pages.forEachIndexed { pageIndex, page ->
            val item = page.items.firstOrNull { it.id == itemId }
            if (item != null) return pageIndex to item
        }
        return null
    }

    fun removeItem(itemId: String): HomeItem? {
        val found = findItem(itemId) ?: return null
        update { s ->
            val newPages = s.pages.toMutableList()
            newPages[found.first] = HomePage(newPages[found.first].items.filter { it.id != itemId })
            s.copy(pages = newPages)
        }
        return found.second
    }

    /** Moves or resizes an item. Rejects moves outside the grid or onto another item. */
    fun updateItemPlacement(itemId: String, x: Int, y: Int, spanX: Int, spanY: Int): Boolean {
        val found = findItem(itemId) ?: return false
        val (pageIndex, item) = found
        if (item.x == x && item.y == y && item.spanX == spanX && item.spanY == spanY) return true
        val page = _state.pages[pageIndex]
        val rect = GridRect(x, y, spanX, spanY)
        if (!GridLayoutHelper.isPlacementValid(
                rect,
                GridLayoutHelper.occupiedRects(page.items, excludeItemId = itemId),
                _state.settings.gridColumns,
                _state.settings.gridRows,
            )
        ) {
            return false
        }
        update { s ->
            val newPages = s.pages.toMutableList()
            newPages[pageIndex] = HomePage(
                newPages[pageIndex].items.map {
                    if (it.id == itemId) it.copy(x = x, y = y, spanX = spanX, spanY = spanY) else it
                },
            )
            s.copy(pages = newPages)
        }
        return true
    }

    /** Moves an item to the first free spot on another page. Returns false if that page has no room. */
    fun moveItemToPage(itemId: String, targetPageIndex: Int): Boolean {
        val found = findItem(itemId) ?: return false
        val (sourceIndex, item) = found
        if (targetPageIndex !in _state.pages.indices) return false
        if (sourceIndex == targetPageIndex) return true
        val target = _state.pages[targetPageIndex]
        val rect = GridLayoutHelper.findFreeRect(
            GridLayoutHelper.occupiedRects(target.items),
            item.spanX,
            item.spanY,
            _state.settings.gridColumns,
            _state.settings.gridRows,
        ) ?: return false
        val moved = item.copy(x = rect.x, y = rect.y)
        update { s ->
            val newPages = s.pages.toMutableList()
            newPages[sourceIndex] = HomePage(newPages[sourceIndex].items.filter { it.id != itemId })
            newPages[targetPageIndex] = HomePage(newPages[targetPageIndex].items + moved)
            s.copy(pages = newPages)
        }
        return true
    }

    // ---------------------------------------------------------------- import

    /**
     * Applies an imported layout in one step. The home pages, dock, grid and optional icon pack
     * are replaced together; hidden apps are merged with the ones already hidden. Callers must
     * validate the import plan first, because this method does not roll back on bad input.
     */
    fun importLayout(
        pages: List<HomePage>,
        dock: List<String>,
        gridColumns: Int,
        gridRows: Int,
        iconPackPackage: String?,
        applyIconPack: Boolean,
        hiddenApps: Set<String>,
    ): Boolean {
        if (pages.isEmpty()) return false
        if (gridColumns !in MIN_GRID_COLUMNS..MAX_GRID_COLUMNS) return false
        if (gridRows !in MIN_GRID_ROWS..MAX_GRID_ROWS) return false
        currentPage = 0
        update { s ->
            s.copy(
                settings = s.settings.copy(
                    gridColumns = gridColumns,
                    gridRows = gridRows,
                    iconPackPackage = if (applyIconPack) iconPackPackage else s.settings.iconPackPackage,
                    hiddenApps = s.settings.hiddenApps + hiddenApps,
                ),
                pages = pages,
                dock = dock.distinct().take(DOCK_CAPACITY),
                dockSeeded = true,
            )
        }
        currentPage = 0
        return true
    }

    // ---------------------------------------------------------------- dock

    fun addDockApp(componentKey: String): Boolean {
        if (componentKey.isBlank()) return false
        if (componentKey in _state.dock || _state.dock.size >= DOCK_CAPACITY) return false
        update { it.copy(dock = it.dock + componentKey) }
        return true
    }

    fun removeDockApp(componentKey: String): Boolean {
        if (componentKey !in _state.dock) return false
        update { it.copy(dock = it.dock.filter { key -> key != componentKey }) }
        return true
    }

    fun isInDock(componentKey: String): Boolean = componentKey in _state.dock

    /** Fills the dock once on first run. Returns true when this call performed the first-run seed. */
    fun seedDockIfNeeded(candidates: List<DockCandidate>): Boolean {
        if (_state.dockSeeded) return false
        val picks = DefaultDockPicker.pick(candidates, DOCK_CAPACITY)
        update { s ->
            s.copy(
                dock = (s.dock + picks).distinct().take(DOCK_CAPACITY),
                dockSeeded = true,
            )
        }
        return true
    }

    // ---------------------------------------------------------------- hidden apps and icon pack

    fun setAppHidden(componentKey: String, hidden: Boolean): Boolean {
        if (componentKey.isBlank()) return false
        if ((componentKey in _state.settings.hiddenApps) == hidden) return true
        update { s ->
            val hiddenApps = s.settings.hiddenApps.toMutableSet()
            if (hidden) hiddenApps += componentKey else hiddenApps -= componentKey
            s.copy(settings = s.settings.copy(hiddenApps = hiddenApps))
        }
        return true
    }

    fun setIconPack(packageName: String?): Boolean {
        val value = packageName?.trim()?.takeIf { it.isNotEmpty() }
        if (_state.settings.iconPackPackage == value) return true
        update { it.copy(settings = it.settings.copy(iconPackPackage = value)) }
        return true
    }

    // ---------------------------------------------------------------- settings

    fun setIconSize(sizeDp: Int) {
        update { it.copy(settings = it.settings.copy(iconSizeDp = sizeDp.coerceIn(MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP))) }
    }

    fun setDockVisible(visible: Boolean) = update { it.copy(settings = it.settings.copy(showDock = visible)) }

    fun setSearchBarVisible(visible: Boolean) = update { it.copy(settings = it.settings.copy(showSearchBar = visible)) }

    fun setPageIndicatorVisible(visible: Boolean) =
        update { it.copy(settings = it.settings.copy(showPageIndicator = visible)) }

    fun setFeedEnabled(enabled: Boolean) = update { it.copy(settings = it.settings.copy(showFeed = enabled)) }

    /** Sets the Feed provider package, or null for no selection. Nothing is auto-selected. */
    fun setFeedProvider(packageName: String?) = update {
        it.copy(settings = it.settings.copy(feedProvider = packageName?.trim()?.takeIf { pkg -> pkg.isNotEmpty() }))
    }

    fun setFeedWebFallback(enabled: Boolean) =
        update { it.copy(settings = it.settings.copy(feedWebFallback = enabled)) }

    fun setPromptDefaultHome(enabled: Boolean) =
        update { it.copy(settings = it.settings.copy(promptDefaultHome = enabled)) }

    fun setTheme(theme: ThemeMode) = update { it.copy(settings = it.settings.copy(theme = theme)) }

    /**
     * Changes the grid and re-packs items. Returns true when some items had to move to new pages
     * appended at the end. Empty pages stay empty.
     */
    fun setGridSize(columns: Int, rows: Int): Boolean {
        val cols = columns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        val rowCount = rows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
        if (_state.settings.gridColumns == cols && _state.settings.gridRows == rowCount) return false
        var appended = 0
        update { s ->
            val reflow = GridLayoutHelper.reflowPages(s.pages, cols, rowCount)
            appended = reflow.addedPages
            s.copy(
                settings = s.settings.copy(gridColumns = cols, gridRows = rowCount),
                pages = reflow.pages,
            )
        }
        currentPage = currentPage.coerceIn(0, _state.pages.lastIndex)
        return appended > 0
    }

    // ---------------------------------------------------------------- automatic category names and overrides

    /** Name shown for an automatic category: the user's override, or the built-in default. */
    fun autoCategoryName(category: AutoCategory): String =
        _state.settings.autoCategoryNames[category.name]?.takeIf { it.isNotBlank() } ?: category.displayName

    /** The automatic category an app is shown in, after any user reassignment. */
    fun effectiveAutoCategory(appKey: String, base: AutoCategory): AutoCategory =
        _state.settings.autoCategoryOverrides[appKey] ?: base

    /**
     * Renames an automatic category. Returns false for a blank, too long, or duplicate name.
     * Setting the built-in default name again clears the override.
     */
    fun setAutoCategoryName(category: AutoCategory, name: String): Boolean {
        val clean = cleanCategoryName(name) ?: return false
        if (clean == autoCategoryName(category)) return true
        val usedByManual = _state.manualCategories.any { it.name.equals(clean, ignoreCase = true) }
        val usedByOtherAuto = AutoCategory.entries.any { other ->
            other != category && autoCategoryName(other).equals(clean, ignoreCase = true)
        }
        if (usedByManual || usedByOtherAuto) return false
        update { s ->
            val names = s.settings.autoCategoryNames.toMutableMap()
            if (clean == category.displayName) names.remove(category.name) else names[category.name] = clean
            s.copy(settings = s.settings.copy(autoCategoryNames = names))
        }
        return true
    }

    /** Reassigns an app to another automatic category (use OTHER for uncategorized). */
    fun setAppAutoCategory(appKey: String, category: AutoCategory): Boolean {
        if (appKey.isBlank()) return false
        if (_state.settings.autoCategoryOverrides[appKey] == category) return true
        update { s ->
            s.copy(settings = s.settings.copy(autoCategoryOverrides = s.settings.autoCategoryOverrides + (appKey to category)))
        }
        return true
    }

    /** Removes a manual reassignment so the app returns to its classified automatic category. */
    fun clearAutoCategoryOverride(appKey: String): Boolean {
        if (appKey !in _state.settings.autoCategoryOverrides) return false
        update { s ->
            s.copy(settings = s.settings.copy(autoCategoryOverrides = s.settings.autoCategoryOverrides - appKey))
        }
        return true
    }

    // ---------------------------------------------------------------- manual categories

    /** Creates a manual category. Returns null for a blank, too long, or duplicate name. */
    fun addManualCategory(name: String): ManualCategory? {
        val clean = cleanCategoryName(name) ?: return null
        if (_state.manualCategories.any { it.name.equals(clean, ignoreCase = true) }) return null
        val category = ManualCategory(id = "cat-" + idGenerator(), name = clean)
        update { s ->
            val categories = s.manualCategories + category
            s.copy(
                manualCategories = categories,
                categoryOrder = CategoryOrder.effectiveOrder(s.categoryOrder, categories),
            )
        }
        return category
    }

    fun renameManualCategory(categoryId: String, name: String): Boolean {
        val old = _state.manualCategories.firstOrNull { it.id == categoryId } ?: return false
        val clean = cleanCategoryName(name) ?: return false
        if (_state.manualCategories.any { it.id != categoryId && it.name.equals(clean, ignoreCase = true) }) return false
        if (old.name == clean) return true
        update { s ->
            s.copy(manualCategories = s.manualCategories.map { if (it.id == categoryId) it.copy(name = clean) else it })
        }
        return true
    }

    fun deleteManualCategory(categoryId: String): Boolean {
        if (_state.manualCategories.none { it.id == categoryId }) return false
        update { s ->
            val categories = s.manualCategories.filter { it.id != categoryId }
            s.copy(
                manualCategories = categories,
                categoryOrder = CategoryOrder.effectiveOrder(s.categoryOrder - CategoryOrder.manualId(categoryId), categories),
            )
        }
        return true
    }

    fun setAppInCategory(categoryId: String, appKey: String, member: Boolean): Boolean {
        if (appKey.isBlank()) return false
        val category = _state.manualCategories.firstOrNull { it.id == categoryId } ?: return false
        if ((appKey in category.appKeys) == member) return true
        update { s ->
            s.copy(manualCategories = s.manualCategories.map { c ->
                if (c.id != categoryId) c else c.copy(appKeys = if (member) c.appKeys + appKey else c.appKeys - appKey)
            })
        }
        return true
    }

    /** Sets all manual category memberships for an app in one change. */
    fun setAppCategories(appKey: String, categoryIds: Set<String>): Boolean {
        if (appKey.isBlank()) return false
        update { s ->
            s.copy(manualCategories = s.manualCategories.map { c ->
                val wanted = c.id in categoryIds
                if ((appKey in c.appKeys) == wanted) c
                else c.copy(appKeys = if (wanted) c.appKeys + appKey else c.appKeys - appKey)
            })
        }
        return true
    }

    /** Moves a category one or more places earlier (negative delta) or later (positive delta). */
    fun moveCategory(categoryId: String, delta: Int): Boolean {
        if (delta == 0) return false
        val order = CategoryOrder.effectiveOrder(_state.categoryOrder, _state.manualCategories).toMutableList()
        val from = order.indexOf(categoryId)
        if (from < 0) return false
        val to = (from + delta).coerceIn(0, order.lastIndex)
        if (to == from) return false
        val moved = order.removeAt(from)
        order.add(to, moved)
        update { it.copy(categoryOrder = order) }
        return true
    }

    private fun cleanCategoryName(name: String): String? {
        val clean = name.trim()
        if (clean.isEmpty() || clean.length > MAX_CATEGORY_NAME_LENGTH) return null
        return clean
    }

    companion object {
        const val STORAGE_KEY = "launcher_state_v1"
    }
}
