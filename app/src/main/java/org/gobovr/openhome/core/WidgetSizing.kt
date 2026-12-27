package org.gobovr.openhome.core

import kotlin.math.ceil
import kotlin.math.max

/** Converts an AppWidgetProviderInfo's dp sizes into grid cells. */
object WidgetSizing {
    fun spanFor(
        widthDp: Int,
        heightDp: Int,
        cellWidthDp: Float,
        cellHeightDp: Float,
        columns: Int,
        rows: Int,
    ): Pair<Int, Int> {
        if (cellWidthDp <= 0f || cellHeightDp <= 0f || columns <= 0 || rows <= 0) return 1 to 1
        val spanX = ceil(max(0, widthDp) / cellWidthDp).toInt().coerceIn(1, columns)
        val spanY = ceil(max(0, heightDp) / cellHeightDp).toInt().coerceIn(1, rows)
        return spanX to spanY
    }

    fun initialSpan(
        minWidthDp: Int,
        minHeightDp: Int,
        cellWidthDp: Float,
        cellHeightDp: Float,
        columns: Int,
        rows: Int,
    ): Pair<Int, Int> = spanFor(minWidthDp, minHeightDp, cellWidthDp, cellHeightDp, columns, rows)

    /** A widget may not be resized below the provider's minimum resize size (or 1x1). */
    fun minimumSpan(
        minResizeWidthDp: Int,
        minResizeHeightDp: Int,
        cellWidthDp: Float,
        cellHeightDp: Float,
        columns: Int,
        rows: Int,
    ): Pair<Int, Int> {
        val width = if (minResizeWidthDp > 0) minResizeWidthDp else 1
        val height = if (minResizeHeightDp > 0) minResizeHeightDp else 1
        return spanFor(width, height, cellWidthDp, cellHeightDp, columns, rows)
    }
}
