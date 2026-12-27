package org.gobovr.openhome

import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.core.GridRect
import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage
import org.gobovr.openhome.data.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridLayoutHelperTest {
    private fun item(
        id: String,
        x: Int,
        y: Int,
        spanX: Int = 1,
        spanY: Int = 1,
        type: ItemType = ItemType.APP,
        widgetId: Int? = null,
    ) = HomeItem(id = id, type = type, x = x, y = y, spanX = spanX, spanY = spanY, componentKey = if (type == ItemType.APP) "pkg/$id" else null, appWidgetId = widgetId)

    @Test
    fun overlapDetectionUsesHalfOpenRanges() {
        assertTrue(GridLayoutHelper.overlaps(GridRect(0, 0, 2, 2), GridRect(1, 1, 1, 1)))
        assertFalse(GridLayoutHelper.overlaps(GridRect(0, 0, 2, 2), GridRect(2, 0, 1, 2)))
        assertFalse(GridLayoutHelper.overlaps(GridRect(0, 0, 2, 2), GridRect(0, 2, 2, 1)))
        assertTrue(GridLayoutHelper.overlaps(GridRect(2, 2, 1, 1), GridRect(2, 2, 1, 1)))
    }

    @Test
    fun placementMustFitInsideGridAndAvoidOccupiedCells() {
        val occupied = listOf(GridRect(0, 0, 2, 2))
        assertFalse(GridLayoutHelper.isPlacementValid(GridRect(0, 0, 1, 1), occupied, 5, 5))
        assertTrue(GridLayoutHelper.isPlacementValid(GridRect(2, 0, 1, 1), occupied, 5, 5))
        assertFalse(GridLayoutHelper.isPlacementValid(GridRect(4, 0, 2, 1), occupied, 5, 5))
        assertFalse(GridLayoutHelper.isPlacementValid(GridRect(-1, 0, 1, 1), occupied, 5, 5))
        assertFalse(GridLayoutHelper.isPlacementValid(GridRect(0, 0, 0, 1), emptyList(), 5, 5))
    }

    @Test
    fun findFreeRectScansRowsThenColumnsAndSkipsBlockedAreas() {
        val occupied = listOf(GridRect(0, 0, 1, 1), GridRect(1, 0, 1, 1))
        assertEquals(GridRect(2, 0, 1, 1), GridLayoutHelper.findFreeRect(occupied, 1, 1, 5, 5))
        // Row scanning: a 2x2 block still fits in row 0 at column 2.
        assertEquals(GridRect(2, 0, 2, 2), GridLayoutHelper.findFreeRect(occupied, 2, 2, 5, 5))
        // When row 0 is full, the first 2x2 block starts at row 1, column 0.
        val rowFull = (0 until 5).map { GridRect(it, 0, 1, 1) }
        assertEquals(GridRect(0, 1, 2, 2), GridLayoutHelper.findFreeRect(rowFull, 2, 2, 5, 5))
        assertNull(GridLayoutHelper.findFreeRect(emptyList(), 6, 1, 5, 5))
    }

    @Test
    fun findFreeRectReturnsNullWhenPageIsFull() {
        val occupied = (0 until 4).flatMap { y -> (0 until 4).map { x -> GridRect(x, y, 1, 1) } }
        assertNull(GridLayoutHelper.findFreeRect(occupied, 1, 1, 4, 4))
        assertNotNull(GridLayoutHelper.findFreeRect(occupied.dropLast(1), 1, 1, 4, 4))
    }

    @Test
    fun layoutValidationCatchesOverlapBoundsAndDuplicateIds() {
        assertTrue(GridLayoutHelper.isValidLayout(listOf(HomePage(listOf(item("a", 0, 0), item("b", 1, 0)))), 5, 5))
        assertFalse(GridLayoutHelper.isValidLayout(listOf(HomePage(listOf(item("a", 0, 0, 2, 2), item("b", 1, 1)))), 5, 5))
        assertFalse(GridLayoutHelper.isValidLayout(listOf(HomePage(listOf(item("a", 4, 4, 2, 1)))), 5, 5))
        assertFalse(GridLayoutHelper.isValidLayout(listOf(HomePage(listOf(item("a", 0, 0))), HomePage(listOf(item("a", 1, 0)))), 5, 5))
        val w1 = item("w1", 0, 0, 2, 2, ItemType.WIDGET, 7)
        val w2 = item("w2", 2, 0, 2, 2, ItemType.WIDGET, 7)
        assertFalse(GridLayoutHelper.isValidLayout(listOf(HomePage(listOf(w1, w2))), 5, 5))
    }

    @Test
    fun reflowKeepsEmptyPagesAndMovesOverflowToTheEnd() {
        val full = HomePage((0 until 5).flatMap { y -> (0 until 5).map { x -> item("i-$x-$y", x, y) } })
        val empty = HomePage()
        val result = GridLayoutHelper.reflowPages(listOf(full, empty), 4, 4)
        assertEquals(3, result.pages.size)
        assertEquals(1, result.addedPages)
        assertEquals(16, result.pages[0].items.size)
        assertTrue(result.pages[1].items.isEmpty())
        assertEquals(9, result.pages[2].items.size)
        assertEquals(25, result.pages.sumOf { it.items.size })
        assertEquals(25, result.pages.flatMap { it.items }.map { it.id }.toSet().size)
        assertTrue(GridLayoutHelper.isValidLayout(result.pages, 4, 4))
    }

    @Test
    fun reflowClampsWidgetSpansAndKeepsIdOrderDeterministic() {
        val widget = item("w", 2, 2, 4, 3, ItemType.WIDGET, 5)
        val icon = item("a", 0, 0)
        val result = GridLayoutHelper.reflowPages(listOf(HomePage(listOf(widget, icon))), 4, 4)
        assertEquals(1, result.pages.size)
        val movedWidget = result.pages[0].items.first { it.id == "w" }
        assertEquals(4, movedWidget.spanX)
        assertEquals(3, movedWidget.spanY)
        assertEquals(0, movedWidget.x)
        assertEquals(1, movedWidget.y)
        assertEquals(0, result.pages[0].items.first { it.id == "a" }.x)
        assertTrue(GridLayoutHelper.isValidLayout(result.pages, 4, 4))
    }
}
