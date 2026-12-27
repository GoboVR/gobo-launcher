package org.gobovr.openhome

import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryOrder
import org.gobovr.openhome.core.DrawerApp
import org.gobovr.openhome.core.DrawerModel
import org.gobovr.openhome.core.DrawerTabKind
import org.gobovr.openhome.data.ManualCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerModelTest {
    private val apps = listOf(
        DrawerApp("a", "Alpha", AutoCategory.GAMES),
        DrawerApp("b", "Browser", AutoCategory.TOOLS),
        DrawerApp("c", "Chat", AutoCategory.COMMUNICATION),
        DrawerApp("d", "Zed", AutoCategory.OTHER),
    )
    private val work = ManualCategory("work", "Work", setOf("a", "b"))
    private val empty = ManualCategory("empty", "Empty", emptySet())

    @Test
    fun tabsShowAutomaticCategoriesWithAppsAndAllManualCategories() {
        val tabs = DrawerModel.buildTabs(apps, listOf(work, empty), emptyList())
        assertEquals(listOf("auto:games", "auto:communication", "auto:tools", "auto:other", "manual:work", "manual:empty"), tabs.map { it.id })
        assertEquals(listOf("Games", "Communication", "Tools", "Other", "Work", "Empty"), tabs.map { it.name })
        assertEquals(DrawerTabKind.MANUAL, tabs.last().kind)
        assertEquals(0, tabs.last().count)
        assertEquals(2, tabs.first { it.id == "manual:work" }.count)
        // Categories with no automatic apps (Shopping, Social, ...) are not shown as empty tabs.
        assertFalse(tabs.any { it.id == "auto:shopping" })
    }

    @Test
    fun automaticCategoryNamesCanBeRenamed() {
        val tabs = DrawerModel.buildTabs(apps, listOf(work, empty), emptyList(), mapOf("GAMES" to "Play", "TOOLS" to "  "))
        assertEquals("Play", tabs.first { it.id == "auto:games" }.name)
        assertEquals("Tools", tabs.first { it.id == "auto:tools" }.name)
    }

    @Test
    fun savedOrderIsRespectedAndMissingCategoriesAreAppended() {
        val order = listOf(CategoryOrder.manualId("work"), CategoryOrder.autoId(AutoCategory.TOOLS), CategoryOrder.autoId(AutoCategory.GAMES))
        val tabs = DrawerModel.buildTabs(apps, listOf(work, empty), order)
        assertEquals(
            listOf("manual:work", "auto:tools", "auto:games", "auto:communication", "auto:other", "manual:empty"),
            tabs.map { it.id },
        )
    }

    @Test
    fun allTabContainsHiddenFilteredAppsSortedByLabel() {
        val result = DrawerModel.filterApps(apps, hiddenKeys = setOf("b"), tabId = DrawerModel.ALL_TAB_ID, query = "", manualCategories = listOf(work, empty))
        assertEquals(listOf("Alpha", "Chat", "Zed"), result.map { it.label })
    }

    @Test
    fun automaticTabFiltersByCategoryAndOtherStillShowsUncategorized() {
        val games = DrawerModel.filterApps(apps, emptySet(), "auto:games", "", listOf(work, empty))
        assertEquals(listOf("Alpha"), games.map { it.label })
        val other = DrawerModel.filterApps(apps, emptySet(), "auto:other", "", listOf(work, empty))
        assertEquals(listOf("Zed"), other.map { it.label })
    }

    @Test
    fun manualTabFiltersByMembershipAndIncludesEmptyCategory() {
        val workApps = DrawerModel.filterApps(apps, emptySet(), "manual:work", "", listOf(work, empty))
        assertEquals(listOf("Alpha", "Browser"), workApps.map { it.label })
        val emptyApps = DrawerModel.filterApps(apps, emptySet(), "manual:empty", "", listOf(work, empty))
        assertTrue(emptyApps.isEmpty())
    }

    @Test
    fun searchIsCaseInsensitiveAndCombinesWithTabAndHiddenState() {
        val chat = DrawerModel.filterApps(apps, emptySet(), DrawerModel.ALL_TAB_ID, "CHAT", listOf(work, empty))
        assertEquals(listOf("Chat"), chat.map { it.label })
        val workSearch = DrawerModel.filterApps(apps, emptySet(), "manual:work", "a", listOf(work, empty))
        assertEquals(listOf("Alpha"), workSearch.map { it.label })
        val hidden = DrawerModel.filterApps(apps, setOf("a"), "manual:work", "a", listOf(work, empty))
        assertTrue(hidden.isEmpty())
    }

    @Test
    fun unknownTabFallsBackToAllVisibleApps() {
        val result = DrawerModel.filterApps(apps, emptySet(), "manual:gone", "b", listOf(work, empty))
        assertEquals(listOf("Browser"), result.map { it.label })
    }
}
