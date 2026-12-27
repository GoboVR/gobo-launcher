package org.gobovr.openhome.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import org.gobovr.openhome.R
import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.core.GridRect
import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.ItemType
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One home page. It owns the grid layout and all edit gestures:
 *  - tap an app to open it; tap empty space to leave edit mode
 *  - long press an item to select it (the activity shows a small toolbar)
 *  - drag a selected item to move it; drag a selected widget's corner handle to resize it
 *  - long press empty space to open the home menu
 *
 * Widget views keep normal touch input until an item is selected, so buttons, lists and scrolling
 * inside widgets work as usual.
 */
class HomePageView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
) : ViewGroup(context, attrs) {
    interface Listener {
        fun onItemClick(item: HomeItem)
        fun onItemLongPress(item: HomeItem)
        fun onEmptyLongPress()
        fun onItemPlaced(itemId: String, x: Int, y: Int, spanX: Int, spanY: Int)
        fun onSelectionCleared()
        fun onSwipeUp()
    }

    private enum class Mode { NONE, MOVE, RESIZE, CONSUME }

    var pageIndex: Int = 0
    var columns: Int = 5
        set(value) {
            field = value
            requestLayout()
        }
    var rows: Int = 5
        set(value) {
            field = value
            requestLayout()
        }
    var iconSizePx: Int = Ui.dp(context, 48)
    var bottomInsetPx: Int = 0
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }
    var contentFactory: ((HomeItem) -> View?)? = null
    var listener: Listener? = null

    private var items: List<HomeItem> = emptyList()
    private val frames = LinkedHashMap<String, FrameLayout>()
    private var selectedItemId: String? = null
    private var selectedMinSpanX: Int = 1
    private var selectedMinSpanY: Int = 1

    private val pagePaddingPx = Ui.dp(context, 8)
    private val cellGapPx = Ui.dp(context, 4).toFloat()
    private val handleRadiusPx = Ui.dp(context, 14).toFloat()
    private val resizeHitRadiusPx = Ui.dp(context, 28).toFloat()
    private val outlineColor = ContextCompat.getColor(context, R.color.selectionOutline)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 2).toFloat()
        color = outlineColor
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = outlineColor
    }
    private val handleGlyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(context, 2).toFloat()
        strokeCap = Paint.Cap.ROUND
        color = 0xFFFFFFFF.toInt()
    }
    private val outlineRect = RectF()

    private var cellWidthPx = 0f
    private var cellHeightPx = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val swipeUpThresholdPx = Ui.dp(context, 56).toFloat()
    private val longPressDelay = ViewConfiguration.getLongPressTimeout().toLong().coerceAtLeast(350L)
    private val handler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private var downItemId: String? = null
    private var longPressFired = false
    private var movedBeyondSlop = false
    private var selfHandling = false
    private var activeMode = Mode.NONE
    private var dragOriginal: HomeItem? = null
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var dragStartItems: List<HomeItem>? = null

    private val itemLongPressRunnable = Runnable { onItemLongPress() }
    private val emptyLongPressRunnable = Runnable { onEmptyLongPress() }

    /**
     * Rebuilds item views for [newItems]. The activity keeps widget host views cached and hands
     * them back through [contentFactory], so moving or re-adding a widget does not recreate it.
     */
    fun bindItems(
        newItems: List<HomeItem>,
        selectedId: String?,
        minSpanX: Int = 1,
        minSpanY: Int = 1,
    ) {
        cancelCallbacks()
        removeAllViews()
        frames.clear()
        items = newItems
        selectedItemId = selectedId?.takeIf { id -> newItems.any { it.id == id } }
        selectedMinSpanX = minSpanX.coerceAtLeast(1)
        selectedMinSpanY = minSpanY.coerceAtLeast(1)
        activeMode = Mode.NONE

        for (item in newItems) {
            val frame = FrameLayout(context)
            frame.clipChildren = false
            frame.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val content = contentFactory?.invoke(item)
            if (content != null) {
                (content.parent as? ViewGroup)?.removeView(content)
                frame.addView(content, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
            frames[item.id] = frame
            addView(frame)
        }
        requestLayout()
        invalidate()
    }

    /** Updates the minimum resize span after the long-press listener has looked up the provider. */
    fun updateSelectedMinSpans(minSpanX: Int, minSpanY: Int) {
        selectedMinSpanX = minSpanX.coerceAtLeast(1)
        selectedMinSpanY = minSpanY.coerceAtLeast(1)
    }

    /** Clears selection. Pass false when the activity is already dismissing its toolbar. */
    fun clearSelection(notify: Boolean = false) {
        if (selectedItemId == null) return
        selectedItemId = null
        activeMode = Mode.NONE
        dragOriginal = null
        dragStartItems = null
        invalidate()
        if (notify) listener?.onSelectionCleared()
    }

    /** Drops edit gestures and callbacks; safe to call when a page is recycled or activity dies. */
    fun release() {
        cancelCallbacks()
        activeMode = Mode.NONE
        listener = null
        contentFactory = null
    }

    // ---------------------------------------------------------------- layout

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)

        val contentHeight = max(1, height - bottomInsetPx)
        cellWidthPx = max(1, width - 2 * pagePaddingPx).toFloat() / columns.coerceAtLeast(1)
        cellHeightPx = max(1, contentHeight - 2 * pagePaddingPx).toFloat() / rows.coerceAtLeast(1)

        for (item in items) {
            val frame = frames[item.id] ?: continue
            val rect = frameRect(item) ?: continue
            val childWidth = max(0, rect.width().roundToInt())
            val childHeight = max(0, rect.height().roundToInt())
            frame.measure(
                MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (item in items) {
            val frame = frames[item.id] ?: continue
            val rect = frameRect(item) ?: continue
            frame.layout(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
        }
    }

    private fun frameRect(item: HomeItem): RectF? {
        if (cellWidthPx <= 0f || cellHeightPx <= 0f) return null
        val left = pagePaddingPx + item.x * cellWidthPx + cellGapPx / 2f
        val top = pagePaddingPx + item.y * cellHeightPx + cellGapPx / 2f
        val right = pagePaddingPx + (item.x + item.spanX) * cellWidthPx - cellGapPx / 2f
        val bottom = pagePaddingPx + (item.y + item.spanY) * cellHeightPx - cellGapPx / 2f
        return RectF(left, top, max(left, right), max(top, bottom))
    }

    private fun findItemAt(x: Float, y: Float): HomeItem? {
        for (item in items) {
            val rect = frameRect(item) ?: continue
            if (rect.contains(x, y)) return item
        }
        return null
    }

    private fun handleCenter(rect: RectF): Pair<Float, Float> =
        (rect.right - handleRadiusPx) to (rect.bottom - handleRadiusPx)

    private fun isOnResizeHandle(x: Float, y: Float, rect: RectF): Boolean {
        val (cx, cy) = handleCenter(rect)
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= resizeHitRadiusPx * resizeHitRadiusPx
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val selected = selectedItemId?.let { id -> items.firstOrNull { it.id == id } } ?: return
        val rect = frameRect(selected) ?: return
        val inset = Ui.dp(context, 2).toFloat()
        outlineRect.set(rect.left - inset, rect.top - inset, rect.right + inset, rect.bottom + inset)
        val radius = Ui.dp(context, 18).toFloat()
        canvas.drawRoundRect(outlineRect, radius, radius, outlinePaint)

        if (selected.isWidget) {
            val (cx, cy) = handleCenter(rect)
            canvas.drawCircle(cx, cy, handleRadiusPx, handlePaint)
            val s = Ui.dp(context, 5).toFloat()
            val t = Ui.dp(context, 4).toFloat()
            // Diagonal double arrow: main line plus two small arrow heads.
            canvas.drawLine(cx - s, cy + s, cx + s, cy - s, handleGlyphPaint)
            canvas.drawLine(cx + s, cy - s, cx + s - t, cy - s, handleGlyphPaint)
            canvas.drawLine(cx + s, cy - s, cx + s, cy - s + t, handleGlyphPaint)
            canvas.drawLine(cx - s, cy + s, cx - s + t, cy + s, handleGlyphPaint)
            canvas.drawLine(cx - s, cy + s, cx - s, cy + s - t, handleGlyphPaint)
        }
    }

    // ---------------------------------------------------------------- touch and gestures

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelCallbacks()
                longPressFired = false
                movedBeyondSlop = false
                selfHandling = false
                downX = ev.x
                downY = ev.y

                val selectedId = selectedItemId
                if (selectedId != null) {
                    val selected = items.firstOrNull { it.id == selectedId }
                    val rect = selected?.let { frameRect(it) }
                    dragOriginal = selected
                    dragStartItems = items
                    if (selected == null || rect == null) {
                        activeMode = Mode.CONSUME
                    } else if (rect.contains(ev.x, ev.y)) {
                        dragOffsetX = ev.x - rect.left
                        dragOffsetY = ev.y - rect.top
                        activeMode = if (selected.isWidget && isOnResizeHandle(ev.x, ev.y, rect)) Mode.RESIZE else Mode.MOVE
                    } else {
                        activeMode = Mode.CONSUME
                    }
                    return true
                }

                downItemId = findItemAt(ev.x, ev.y)?.id
                if (downItemId != null) {
                    handler.postDelayed(itemLongPressRunnable, longPressDelay)
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (selectedItemId != null) return true
                if (isBeyondSlop(ev.x, ev.y)) {
                    movedBeyondSlop = true
                    cancelCallbacks()
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (selectedItemId != null && activeMode != Mode.NONE) return true
                cancelCallbacks()
                if (!selfHandling) {
                    // A child (for example a widget) consumed the gesture, so onTouchEvent will not run.
                    downItemId = null
                    longPressFired = false
                }
                return false
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selfHandling = true
                if (activeMode == Mode.NONE && selectedItemId == null && downItemId == null) {
                    handler.postDelayed(emptyLongPressRunnable, longPressDelay)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (selectedItemId != null) {
                    if (activeMode == Mode.MOVE || activeMode == Mode.RESIZE) {
                        applyDrag(event.x, event.y)
                    }
                } else if (isBeyondSlop(event.x, event.y)) {
                    movedBeyondSlop = true
                    cancelCallbacks()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelCallbacks()
                val selectedId = selectedItemId
                if (selectedId != null) {
                    when (activeMode) {
                        Mode.MOVE, Mode.RESIZE -> finishDrag(commit = true)
                        Mode.CONSUME -> {
                            activeMode = Mode.NONE
                            selectedItemId = null
                            dragOriginal = null
                            dragStartItems = null
                            invalidate()
                            listener?.onSelectionCleared()
                        }
                        Mode.NONE -> Unit
                    }
                } else if (!longPressFired && !movedBeyondSlop) {
                    val item = downItemId?.let { id -> items.firstOrNull { it.id == id } }
                    if (item != null && (item.type == ItemType.APP || item.type == ItemType.FOLDER)) {
                        listener?.onItemClick(item)
                    }
                } else if (!longPressFired && isSwipeUp(event)) {
                    listener?.onSwipeUp()
                }
                resetGesture()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelCallbacks()
                if (activeMode == Mode.MOVE || activeMode == Mode.RESIZE) {
                    finishDrag(commit = false)
                }
                resetGesture()
                return true
            }
        }
        return true
    }

    private fun isBeyondSlop(x: Float, y: Float): Boolean {
        val dx = x - downX
        val dy = y - downY
        return dx * dx + dy * dy > touchSlop * touchSlop
    }

    /** A clear upward drag on the page body: mostly vertical and longer than [swipeUpThresholdPx]. */
    private fun isSwipeUp(event: MotionEvent): Boolean {
        val dx = event.x - downX
        val dy = event.y - downY
        return dy <= -swipeUpThresholdPx && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.2f
    }

    private fun onItemLongPress() {
        val id = downItemId ?: return
        val item = items.firstOrNull { it.id == id } ?: return
        val rect = frameRect(item) ?: return
        longPressFired = true
        selectedItemId = id
        activeMode = Mode.MOVE
        dragOriginal = item
        dragStartItems = items
        dragOffsetX = downX - rect.left
        dragOffsetY = downY - rect.top
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        invalidate()
        listener?.onItemLongPress(item)
    }

    private fun onEmptyLongPress() {
        if (downItemId != null || selectedItemId != null) return
        longPressFired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        listener?.onEmptyLongPress()
    }

    private fun applyDrag(x: Float, y: Float) {
        val original = dragOriginal ?: return
        val current = items.firstOrNull { it.id == original.id } ?: return
        if (cellWidthPx <= 0f || cellHeightPx <= 0f) return
        val occupied = GridLayoutHelper.occupiedRects(items, excludeItemId = original.id)

        val candidate: HomeItem = if (activeMode == Mode.MOVE) {
            val rawX = (x - dragOffsetX - pagePaddingPx - cellGapPx / 2f) / cellWidthPx
            val rawY = (y - dragOffsetY - pagePaddingPx - cellGapPx / 2f) / cellHeightPx
            val newX = rawX.roundToInt().coerceIn(0, (columns - current.spanX).coerceAtLeast(0))
            val newY = rawY.roundToInt().coerceIn(0, (rows - current.spanY).coerceAtLeast(0))
            current.copy(x = newX, y = newY)
        } else if (activeMode == Mode.RESIZE) {
            val endCellX = floor((x - pagePaddingPx) / cellWidthPx).toInt()
            val endCellY = floor((y - pagePaddingPx) / cellHeightPx).toInt()
            val maxSpanX = (columns - current.x).coerceAtLeast(1)
            val maxSpanY = (rows - current.y).coerceAtLeast(1)
            val minSpanX = selectedMinSpanX.coerceIn(1, maxSpanX)
            val minSpanY = selectedMinSpanY.coerceIn(1, maxSpanY)
            val spanX = (endCellX - current.x + 1).coerceIn(minSpanX, maxSpanX)
            val spanY = (endCellY - current.y + 1).coerceIn(minSpanY, maxSpanY)
            current.copy(spanX = spanX, spanY = spanY)
        } else {
            return
        }

        if (candidate == current) return
        val rect = GridRect(candidate.x, candidate.y, candidate.spanX, candidate.spanY)
        if (!GridLayoutHelper.isPlacementValid(rect, occupied, columns, rows)) return

        items = items.map { if (it.id == current.id) candidate else it }
        requestLayout()
        invalidate()
    }

    private fun finishDrag(commit: Boolean) {
        val current = selectedItemId?.let { id -> items.firstOrNull { it.id == id } }
        val original = dragOriginal
        val start = dragStartItems
        activeMode = Mode.NONE
        if (commit && current != null && original != null && current != original) {
            dragOriginal = null
            dragStartItems = null
            listener?.onItemPlaced(original.id, current.x, current.y, current.spanX, current.spanY)
        } else {
            if (start != null) items = start
            dragOriginal = null
            dragStartItems = null
            requestLayout()
            invalidate()
        }
    }

    private fun resetGesture() {
        selfHandling = false
        downItemId = null
        longPressFired = false
        dragOriginal = null
        dragStartItems = null
        activeMode = Mode.NONE
    }

    private fun cancelCallbacks() {
        handler.removeCallbacks(itemLongPressRunnable)
        handler.removeCallbacks(emptyLongPressRunnable)
    }

    override fun onDetachedFromWindow() {
        cancelCallbacks()
        super.onDetachedFromWindow()
    }
}
