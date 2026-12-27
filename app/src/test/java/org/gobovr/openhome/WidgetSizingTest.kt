package org.gobovr.openhome

import org.gobovr.openhome.core.WidgetSizing
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSizingTest {
    @Test
    fun spanRoundsUpAndClampsToGrid() {
        assertEquals(2 to 2, WidgetSizing.spanFor(100, 100, 60f, 60f, 5, 5))
        assertEquals(1 to 1, WidgetSizing.spanFor(1, 1, 60f, 60f, 5, 5))
        assertEquals(5 to 5, WidgetSizing.spanFor(1000, 1000, 60f, 60f, 5, 5))
        assertEquals(4 to 4, WidgetSizing.spanFor(240, 240, 60f, 60f, 4, 4))
    }

    @Test
    fun initialSpanUsesMinimumSize() {
        assertEquals(3 to 2, WidgetSizing.initialSpan(150, 80, 60f, 50f, 5, 5))
    }

    @Test
    fun minimumSpanFallsBackToOneCellWhenResizeSizeIsUnset() {
        assertEquals(1 to 1, WidgetSizing.minimumSpan(0, 0, 60f, 60f, 5, 5))
        assertEquals(2 to 1, WidgetSizing.minimumSpan(80, 0, 60f, 60f, 5, 5))
        assertEquals(4 to 4, WidgetSizing.minimumSpan(500, 500, 60f, 60f, 4, 4))
    }

    @Test
    fun invalidCellSizeFallsBackToSingleCell() {
        assertEquals(1 to 1, WidgetSizing.spanFor(100, 100, 0f, 60f, 5, 5))
        assertEquals(1 to 1, WidgetSizing.spanFor(100, 100, 60f, 60f, 0, 5))
    }
}
