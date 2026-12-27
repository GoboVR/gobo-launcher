package org.gobovr.openhome

import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryOrder
import org.gobovr.openhome.core.DockCandidate
import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.data.DOCK_CAPACITY
import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage
import org.gobovr.openhome.data.InMemoryStorage
import org.gobovr.openhome.data.ItemType
import org.gobovr.openhome.data.LauncherJson
import org.gobovr.openhome.data.LauncherRepository
import org.gobovr.openhome.data.LauncherState
import org.gobovr.openhome.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherRepositoryTest {
    private fun ids(): Iterator<String> = generateSequence(1) { it + 1 }.map { "n$it" }.iterator()

    private fun newRepo(storage: InMemoryStorage, iterator: Iterator<String> = ids()): LauncherRepository =
        LauncherRepository(storage) { iterator.next() }

    private fun key(i: Int) = "com.example.app$i/.Main"

    private fun fillPage(repo: LauncherRepository, pageIndex: Int, count: Int, start: Int = 0): Int {
        var added = 0
        for (i in start until start + count) {
            if (repo.addAppToPage(key(i), "App $i", pageIndex) != null) added++
        }
        return added
    }

    @Test
    fun newStateStartsWithOneEmptyPageAndNoDock() {
        val repo = newRepo(InMemoryStorage())
        assertEquals(1, repo.state.pages.size)
        assertTrue(repo.state.pages[0].items.isEmpty())
        assertTrue(repo.state.dock.isEmpty())
        assertEquals(0, repo.currentPage)
        assertTrue(repo.state.settings.showFeed)
        assertNull(repo.state.settings.feedProvider)
        assertFalse(repo.state.settings.feedWebFallback)
        assertTrue(repo.state.settings.showDock)
        assertTrue(repo.state.settings.showSearchBar)
        assertTrue(repo.state.settings.showPageIndicator)
        assertEquals(5, repo.state.settings.gridColumns)
        assertEquals(5, repo.state.settings.gridRows)
        assertEquals(48, repo.state.settings.iconSizeDp)
        assertEquals(ThemeMode.SYSTEM, repo.state.settings.theme)
    }

    @Test
    fun emptyPagesStayEmptyAcrossRestarts() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        assertNotNull(repo.addAppToPage("com.a/.Main", "A", 0))
        assertEquals(1, repo.addEmptyPage())
        assertEquals(1, repo.currentPage)
        assertTrue(repo.state.pages[1].items.isEmpty())
        assertEquals(2, repo.addEmptyPage())
        assertTrue(repo.state.pages[2].items.isEmpty())

        val restored = newRepo(storage)
        assertEquals(3, restored.state.pages.size)
        assertEquals(1, restored.state.pages[0].items.size)
        assertTrue(restored.state.pages[1].items.isEmpty())
        assertTrue(restored.state.pages[2].items.isEmpty())
        assertEquals(0, restored.currentPage)
    }

    @Test
    fun removingPagesReturnsWidgetIdsAndKeepsLastPage() {
        val repo = newRepo(InMemoryStorage())
        repo.addEmptyPage()
        assertTrue(repo.addWidget(1, 77, "Clock", 0, 0, 2, 2))
        assertEquals(listOf(77), repo.removePage(1))
        assertEquals(1, repo.state.pages.size)
        assertTrue(repo.removePage(0).isEmpty())
        assertEquals(1, repo.state.pages.size)
        assertTrue(repo.removePage(9).isEmpty())
    }

    @Test
    fun appsFillFreeCellsAndNeverAutoCreateAPage() {
        val repo = newRepo(InMemoryStorage())
        assertFalse(repo.setGridSize(4, 4))
        assertEquals(16, fillPage(repo, 0, 16))
        assertNull(repo.addAppToPage(key(99), "Extra", 0))
        assertEquals(1, repo.state.pages.size)
        val items = repo.state.pages[0].items
        assertEquals(16, items.size)
        assertEquals(16, items.map { it.x to it.y }.toSet().size)
        assertTrue(GridLayoutHelper.isValidLayout(repo.state.pages, 4, 4))
        assertNull(repo.addAppToPage("", "Blank", 0))
    }

    @Test
    fun widgetsRespectBoundsOverlapAndUniqueIds() {
        val repo = newRepo(InMemoryStorage())
        assertTrue(repo.addWidget(0, 100, "Big", 0, 0, 2, 2))
        assertFalse(repo.addWidget(0, 101, "Overlap", 0, 0, 1, 1))
        assertFalse(repo.addWidget(0, 101, "Overlap", 1, 1, 1, 1))
        assertTrue(repo.addWidget(0, 101, "Small", 2, 0, 1, 1))
        assertFalse(repo.addWidget(0, 102, "Outside", 4, 0, 2, 1))
        assertFalse(repo.addWidget(0, 100, "Duplicate id", 0, 3, 1, 1))
        assertFalse(repo.addWidget(5, 103, "Bad page", 0, 0, 1, 1))

        val big = repo.state.pages[0].items.first { it.id == "widget-100" }
        assertFalse(repo.updateItemPlacement(big.id, 2, 0, 2, 2)) // overlaps widget-101
        assertFalse(repo.updateItemPlacement(big.id, 0, 4, 2, 2)) // outside grid
        assertTrue(repo.updateItemPlacement(big.id, 0, 3, 2, 2)) // rows 3-4, columns 0-1 are free
        val moved = repo.state.pages[0].items.first { it.id == "widget-100" }
        assertEquals(listOf(0, 3, 2, 2), listOf(moved.x, moved.y, moved.spanX, moved.spanY))
        assertFalse(repo.updateItemPlacement("missing", 0, 0, 1, 1))
    }

    @Test
    fun removingAnItemReturnsItAndPersists() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        val item = repo.addAppToPage("com.a/.Main", "A", 0)!!
        assertEquals(item.id, repo.removeItem(item.id)?.id)
        assertNull(repo.findItem(item.id))
        assertNull(repo.removeItem(item.id))
        assertTrue(newRepo(storage).state.pages[0].items.isEmpty())
    }

    @Test
    fun moveItemToPageFindsRoomOrFailsWithoutLosingTheItem() {
        val repo = newRepo(InMemoryStorage())
        repo.setGridSize(4, 4)
        repo.addEmptyPage()
        val homeApp = repo.addAppToPage("com.a/.Main", "A", 0)!!
        assertTrue(repo.moveItemToPage(homeApp.id, 1))
        assertTrue(repo.state.pages[0].items.none { it.id == homeApp.id })
        assertTrue(repo.state.pages[1].items.any { it.id == homeApp.id })
        assertTrue(repo.moveItemToPage(homeApp.id, 1)) // already there is a successful no-op
        assertEquals(15, fillPage(repo, 1, 15)) // page 1 is now full (16 cells)
        val second = repo.addAppToPage("com.b/.Main", "B", 0)!!
        assertFalse(repo.moveItemToPage(second.id, 1)) // page 1 is full
        assertNotNull(repo.findItem(second.id))
        assertFalse(repo.moveItemToPage(second.id, 9))
        assertFalse(repo.moveItemToPage("missing", 0))
    }

    @Test
    fun shrinkingGridReflowsWithoutDroppingItemsAndKeepsEmptyPages() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        assertEquals(25, fillPage(repo, 0, 25))
        repo.addEmptyPage()
        assertTrue(repo.state.pages[1].items.isEmpty())

        val appended = repo.setGridSize(4, 4)
        assertTrue(appended)
        assertEquals(3, repo.state.pages.size)
        assertEquals(16, repo.state.pages[0].items.size)
        assertTrue(repo.state.pages[1].items.isEmpty())
        assertEquals(9, repo.state.pages[2].items.size)
        assertEquals(25, repo.state.pages.sumOf { it.items.size })
        assertEquals(25, repo.state.pages.flatMap { it.items }.map { it.id }.toSet().size)
        assertTrue(GridLayoutHelper.isValidLayout(repo.state.pages, 4, 4))

        val restored = newRepo(storage)
        assertEquals(3, restored.state.pages.size)
        assertTrue(restored.state.pages[1].items.isEmpty())
        assertEquals(25, restored.state.pages.sumOf { it.items.size })
    }

    @Test
    fun widgetsAreClampedWhenTheGridGetsSmaller() {
        val repo = newRepo(InMemoryStorage())
        assertTrue(repo.addWidget(0, 7, "Big", 1, 1, 4, 4))
        repo.setGridSize(4, 4)
        val widget = repo.state.pages[0].items.first { it.id == "widget-7" }
        assertEquals(4, widget.spanX)
        assertEquals(4, widget.spanY)
        assertEquals(0, widget.x)
        assertEquals(0, widget.y)
        assertTrue(GridLayoutHelper.isValidLayout(repo.state.pages, 4, 4))
        assertFalse(repo.setGridSize(4, 4)) // same size is a no-op
    }

    @Test
    fun gridSizeIsClampedToSafeLimits() {
        val repo = newRepo(InMemoryStorage())
        repo.setGridSize(1, 99)
        assertEquals(4, repo.state.settings.gridColumns)
        assertEquals(6, repo.state.settings.gridRows)
        repo.setGridSize(20, 1)
        assertEquals(6, repo.state.settings.gridColumns)
        assertEquals(4, repo.state.settings.gridRows)
    }

    @Test
    fun dockSeedsOnceAndHasFourPlaces() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        val candidates = listOf(
            DockCandidate("phone", "com.samsung.android.dialer", "Phone"),
            DockCandidate("messages", "com.samsung.android.messaging", "Messages"),
            DockCandidate("browser", "com.sec.android.app.sbrowser", "Samsung Internet"),
            DockCandidate("camera", "com.sec.android.app.camera", "Camera"),
            DockCandidate("extra", "com.example.extra", "Extra"),
            DockCandidate("settings", "com.android.settings", "Settings"),
        )
        assertTrue(repo.seedDockIfNeeded(candidates))
        assertEquals(listOf("phone", "messages", "browser", "camera"), repo.state.dock)
        assertFalse(repo.seedDockIfNeeded(candidates))
        assertEquals(listOf("phone", "messages", "browser", "camera"), repo.state.dock)
        assertFalse(repo.addDockApp("extra"))
        assertFalse(repo.addDockApp("phone"))
        assertTrue(repo.isInDock("phone"))
        assertTrue(repo.removeDockApp("phone"))
        assertFalse(repo.removeDockApp("phone"))
        assertTrue(repo.addDockApp("extra"))
        assertEquals(DOCK_CAPACITY, repo.state.dock.size)

        val restored = newRepo(storage)
        assertTrue(restored.state.dockSeeded)
        assertEquals(listOf("messages", "browser", "camera", "extra"), restored.state.dock)
    }

    @Test
    fun settingsHiddenAppsAndIconPackPersist() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        assertTrue(repo.setAppHidden("com.a/.Main", true))
        assertTrue(repo.setAppHidden("com.b/.Main", true))
        assertTrue(repo.setAppHidden("com.a/.Main", false))
        assertFalse(repo.setAppHidden("", true))
        repo.setIconPack(" com.pack.icons ")
        repo.setFeedEnabled(false)
        repo.setTheme(ThemeMode.DARK)
        repo.setIconSize(60)
        repo.setDockVisible(false)
        repo.setSearchBarVisible(false)
        repo.setPageIndicatorVisible(false)
        repo.setPromptDefaultHome(false)

        val restored = newRepo(storage).state.settings
        assertEquals(setOf("com.b/.Main"), restored.hiddenApps)
        assertEquals("com.pack.icons", restored.iconPackPackage)
        assertFalse(restored.showFeed)
        assertEquals(ThemeMode.DARK, restored.theme)
        assertEquals(60, restored.iconSizeDp)
        assertFalse(restored.showDock)
        assertFalse(restored.showSearchBar)
        assertFalse(restored.showPageIndicator)
        assertFalse(restored.promptDefaultHome)

        repo.setIconPack(null)
        assertNull(newRepo(storage).state.settings.iconPackPackage)
        repo.setIconSize(1)
        assertEquals(36, repo.state.settings.iconSizeDp)
        repo.setIconSize(999)
        assertEquals(72, repo.state.settings.iconSizeDp)
    }

    @Test
    fun manualCategoriesCanBeCreatedRenamedReorderedAndDeleted() {
        val repo = newRepo(InMemoryStorage())
        val work = repo.addManualCategory("  Work  ")
        assertNotNull(work)
        work!!
        assertEquals("Work", work.name)
        assertTrue(work.id.startsWith("cat-"))
        assertNull(repo.addManualCategory("work"))
        assertNull(repo.addManualCategory("   "))
        assertNull(repo.addManualCategory("x".repeat(41)))
        val funCat = repo.addManualCategory("Fun")!!

        assertTrue(repo.state.categoryOrder.contains(CategoryOrder.manualId(work.id)))
        assertTrue(repo.state.categoryOrder.contains(CategoryOrder.manualId(funCat.id)))
        for (category in AutoCategory.entries) {
            assertTrue(repo.state.categoryOrder.contains(CategoryOrder.autoId(category)))
        }

        assertTrue(repo.setAppInCategory(work.id, "app1", true))
        assertTrue(repo.setAppInCategory(work.id, "app2", true))
        assertTrue(repo.setAppInCategory(funCat.id, "app2", true))
        assertTrue(repo.setAppInCategory(work.id, "app2", true)) // already a member, still true
        assertEquals(setOf("app1", "app2"), repo.state.manualCategories.first { it.id == work.id }.appKeys)
        assertEquals(setOf("app2"), repo.state.manualCategories.first { it.id == funCat.id }.appKeys)

        // Moving app1 from Work to Fun in one call.
        assertTrue(repo.setAppCategories("app1", setOf(funCat.id)))
        assertEquals(setOf("app2"), repo.state.manualCategories.first { it.id == work.id }.appKeys)
        assertEquals(setOf("app1", "app2"), repo.state.manualCategories.first { it.id == funCat.id }.appKeys)
        assertFalse(repo.setAppInCategory("missing", "app1", true))
        assertFalse(repo.setAppInCategory(work.id, "", true))

        assertTrue(repo.renameManualCategory(funCat.id, "Play"))
        assertFalse(repo.renameManualCategory(funCat.id, "work"))
        assertFalse(repo.renameManualCategory("missing", "Other"))
        assertEquals("Play", repo.state.manualCategories.first { it.id == funCat.id }.name)

        val gamesId = CategoryOrder.autoId(AutoCategory.GAMES)
        val before = repo.state.categoryOrder.indexOf(gamesId)
        assertTrue(repo.moveCategory(gamesId, 1))
        assertEquals(gamesId, repo.state.categoryOrder[before + 1])
        assertFalse(repo.moveCategory(CategoryOrder.autoId(AutoCategory.SHOPPING), -5))
        assertFalse(repo.moveCategory("auto:shopping", 0))
        assertFalse(repo.moveCategory("bogus", 1))

        val workOrderId = CategoryOrder.manualId(work.id)
        val workPos = repo.state.categoryOrder.indexOf(workOrderId)
        assertTrue(workPos > 0)
        assertTrue(repo.moveCategory(workOrderId, -1))
        assertEquals(workOrderId, repo.state.categoryOrder[workPos - 1])

        assertTrue(repo.deleteManualCategory(work.id))
        assertFalse(repo.deleteManualCategory(work.id))
        assertTrue(repo.state.manualCategories.none { it.id == work.id })
        assertFalse(repo.state.categoryOrder.contains(workOrderId))
        // Deleting a category does not delete apps or their other category memberships.
        assertEquals(setOf("app1", "app2"), repo.state.manualCategories.single().appKeys)
    }

    @Test
    fun autoCategoryNamesAndAppOverridesPersistAndValidate() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        assertEquals("Games", repo.autoCategoryName(AutoCategory.GAMES))
        assertTrue(repo.setAutoCategoryName(AutoCategory.GAMES, "Play"))
        assertEquals("Play", repo.autoCategoryName(AutoCategory.GAMES))
        assertFalse(repo.setAutoCategoryName(AutoCategory.TOOLS, "play")) // another automatic category
        assertNotNull(repo.addManualCategory("Work"))
        assertNull(repo.addManualCategory("work"))
        assertFalse(repo.setAutoCategoryName(AutoCategory.GAMES, "work")) // a manual category
        assertFalse(repo.setAutoCategoryName(AutoCategory.TOOLS, "   "))
        assertFalse(repo.setAutoCategoryName(AutoCategory.TOOLS, "x".repeat(41)))
        // Setting the built-in default again removes the override.
        assertTrue(repo.setAutoCategoryName(AutoCategory.GAMES, "Games"))
        assertEquals("Games", repo.autoCategoryName(AutoCategory.GAMES))
        assertTrue(repo.setAutoCategoryName(AutoCategory.GAMES, "Play"))

        val base = AutoCategory.TOOLS
        assertEquals(base, repo.effectiveAutoCategory("com.a/.Main", base))
        assertTrue(repo.setAppAutoCategory("com.a/.Main", AutoCategory.GAMES))
        assertEquals(AutoCategory.GAMES, repo.effectiveAutoCategory("com.a/.Main", base))
        assertEquals(base, repo.effectiveAutoCategory("com.b/.Main", base))
        assertFalse(repo.setAppAutoCategory("", AutoCategory.GAMES))

        val restored = newRepo(storage)
        assertEquals("Play", restored.autoCategoryName(AutoCategory.GAMES))
        assertEquals(AutoCategory.GAMES, restored.effectiveAutoCategory("com.a/.Main", base))
        assertTrue(restored.clearAutoCategoryOverride("com.a/.Main"))
        assertEquals(base, restored.effectiveAutoCategory("com.a/.Main", base))
        assertFalse(restored.clearAutoCategoryOverride("com.a/.Main"))
    }

    @Test
    fun corruptStorageFallsBackToDefaults() {
        val storage = InMemoryStorage(mapOf(LauncherRepository.STORAGE_KEY to "{not valid json"))
        val repo = newRepo(storage)
        assertEquals(LauncherState(), repo.state)
    }

    @Test
    fun overlappingOrDuplicateLoadedItemsAreRepairedWithoutLoss() {
        val bad = LauncherState(
            pages = listOf(
                HomePage(
                    listOf(
                        HomeItem("same", ItemType.APP, 0, 0, componentKey = "com.a/.Main"),
                        HomeItem("same", ItemType.APP, 0, 0, componentKey = "com.b/.Main"),
                    ),
                ),
            ),
            settings = LauncherState().settings.copy(gridColumns = 4, gridRows = 4),
        )
        val storage = InMemoryStorage(mapOf(LauncherRepository.STORAGE_KEY to LauncherJson.encode(bad)))
        val repo = newRepo(storage)
        assertEquals(2, repo.state.pages[0].items.size)
        assertEquals(2, repo.state.pages[0].items.map { it.id }.toSet().size)
        assertEquals(setOf("com.a/.Main", "com.b/.Main"), repo.state.pages[0].items.mapNotNull { it.componentKey }.toSet())
        assertTrue(GridLayoutHelper.isValidLayout(repo.state.pages, 4, 4))
    }

    @Test
    fun feedProviderAndWebFallbackPersistAndNothingIsAutoSelected() {
        val storage = InMemoryStorage()
        val repo = newRepo(storage)
        assertNull(repo.state.settings.feedProvider)
        assertFalse(repo.state.settings.feedWebFallback)

        repo.setFeedWebFallback(true)
        repo.setFeedProvider(" dev.discoverrelay ")
        val restored = newRepo(storage).state.settings
        assertEquals("dev.discoverrelay", restored.feedProvider)
        assertTrue(restored.feedWebFallback)

        repo.setFeedProvider("   ")
        assertNull(newRepo(storage).state.settings.feedProvider)
    }

    @Test
    fun listenersReceiveInitialAndChangedStatesAndCanUnsubscribe() {
        val repo = newRepo(InMemoryStorage())
        val seen = ArrayList<Int>()
        val remove = repo.addListener { seen += it.pages.size }
        assertEquals(listOf(1), seen)
        repo.addEmptyPage()
        assertEquals(listOf(1, 2), seen)
        remove()
        repo.addEmptyPage()
        assertEquals(listOf(1, 2), seen)
    }
}
