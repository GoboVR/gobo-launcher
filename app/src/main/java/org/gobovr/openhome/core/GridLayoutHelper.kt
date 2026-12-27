package org.gobovr.openhome.core

import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage

data class GridRect(val x: Int, val y: Int, val spanX: Int, val spanY: Int)

data class ReflowResult(
    val pages: List<HomePage>,
    /** Number of pages appended at the end because items did not fit on the old pages. */
    val addedPages: Int,
)

/** Pure grid rules for home items and widgets. Coordinates are zero-based cells. */
object GridLayoutHelper {
    fun overlaps(a: GridRect, b: GridRect): Boolean =
        a.x < b.x + b.spanX && b.x < a.x + a.spanX &&
            a.y < b.y + b.spanY && b.y < a.y + a.spanY

    fun isWithin(rect: GridRect, columns: Int, rows: Int): Boolean =
        rect.spanX >= 1 && rect.spanY >= 1 &&
            rect.x >= 0 && rect.y >= 0 &&
            rect.x + rect.spanX <= columns && rect.y + rect.spanY <= rows

    fun isPlacementValid(rect: GridRect, occupied: List<GridRect>, columns: Int, rows: Int): Boolean {
        if (!isWithin(rect, columns, rows)) return false
        return occupied.none { overlaps(rect, it) }
    }

    fun occupiedRects(items: List<HomeItem>, excludeItemId: String? = null): List<GridRect> =
        items.filter { it.id != excludeItemId }.map { GridRect(it.x, it.y, it.spanX, it.spanY) }

    fun findFreeRect(
        occupied: List<GridRect>,
        spanX: Int,
        spanY: Int,
        columns: Int,
        rows: Int,
    ): GridRect? {
        if (spanX < 1 || spanY < 1 || spanX > columns || spanY > rows) return null
        for (y in 0..(rows - spanY)) {
            for (x in 0..(columns - spanX)) {
                val candidate = GridRect(x, y, spanX, spanY)
                if (occupied.none { overlaps(candidate, it) }) return candidate
            }
        }
        return null
    }

    fun clampSpan(spanX: Int, spanY: Int, columns: Int, rows: Int): Pair<Int, Int> =
        spanX.coerceIn(1, columns) to spanY.coerceIn(1, rows)

    /** True when every page is inside the grid, has no overlaps, and item ids/widget ids are unique. */
    fun isValidLayout(pages: List<HomePage>, columns: Int, rows: Int): Boolean {
        val ids = HashSet<String>()
        val widgetIds = HashSet<Int>()
        for (page in pages) {
            for (item in page.items) {
                if (!ids.add(item.id)) return false
                val widgetId = item.appWidgetId
                if (widgetId != null && !widgetIds.add(widgetId)) return false
            }
            val items = page.items
            for (i in items.indices) {
                val a = items[i]
                val rectA = GridRect(a.x, a.y, a.spanX, a.spanY)
                if (!isWithin(rectA, columns, rows)) return false
                for (j in i + 1 until items.size) {
                    val b = items[j]
                    if (overlaps(rectA, GridRect(b.x, b.y, b.spanX, b.spanY))) return false
                }
            }
        }
        return true
    }

    /**
     * Re-packs every page for a new grid. Existing empty pages stay empty. Items keep their
     * reading order and ids; spans are clamped to the new grid. If a page is full, the remaining
     * items go to new pages appended at the end, so nothing is deleted when the grid gets smaller.
     */
    fun reflowPages(pages: List<HomePage>, columns: Int, rows: Int): ReflowResult {
        val packed = ArrayList<HomePage>(pages.size)
        val overflow = ArrayList<HomeItem>()

        for (page in pages) {
            val placed = ArrayList<HomeItem>(page.items.size)
            val occupied = ArrayList<GridRect>(page.items.size)
            val sorted = page.items.sortedWith(compareBy({ it.y }, { it.x }, { it.id }))
            for (item in sorted) {
                val (spanX, spanY) = clampSpan(item.spanX, item.spanY, columns, rows)
                val rect = findFreeRect(occupied, spanX, spanY, columns, rows)
                if (rect == null) {
                    overflow += item.copy(spanX = spanX, spanY = spanY)
                } else {
                    placed += item.copy(x = rect.x, y = rect.y, spanX = spanX, spanY = spanY)
                    occupied += rect
                }
            }
            packed += HomePage(placed)
        }

        var addedPages = 0
        var remaining = overflow
        while (remaining.isNotEmpty()) {
            val placed = ArrayList<HomeItem>(remaining.size)
            val occupied = ArrayList<GridRect>(remaining.size)
            val stillOverflow = ArrayList<HomeItem>()
            for (item in remaining) {
                val (spanX, spanY) = clampSpan(item.spanX, item.spanY, columns, rows)
                val rect = findFreeRect(occupied, spanX, spanY, columns, rows)
                if (rect == null) {
                    stillOverflow += item
                } else {
                    placed += item.copy(x = rect.x, y = rect.y, spanX = spanX, spanY = spanY)
                    occupied += rect
                }
            }
            if (placed.isEmpty()) break // Cannot happen for valid positive spans, but avoid a loop.
            packed += HomePage(placed)
            addedPages++
            remaining = stillOverflow
        }

        return ReflowResult(packed, addedPages)
    }
}
