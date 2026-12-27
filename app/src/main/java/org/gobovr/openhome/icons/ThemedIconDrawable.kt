package org.gobovr.openhome.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Fallback icon for an app a pack has no appfilter entry for: draws the pack's iconback, the
 * app's own icon at the pack scale, then the pack's iconupon masked by iconmask (if present).
 */
class ThemedIconDrawable(
    private val back: Drawable?,
    private val appIcon: Drawable?,
    private val upon: Drawable?,
    private val mask: Drawable?,
    private val iconScale: Float,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var alphaValue = 255
    private var colorFilterValue: ColorFilter? = null
    private var cachedMask: Bitmap? = null

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return

        back?.let { drawIn(it, canvas, bounds.left, bounds.top, bounds.right, bounds.bottom) }

        val scale = iconScale.coerceIn(0.2f, 1.6f)
        val inset = ((1f - scale) * bounds.width() / 2f).toInt()
        appIcon?.let {
            drawIn(it, canvas, bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        }

        if (upon != null) {
            val layer = canvas.saveLayer(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat(),
                bounds.bottom.toFloat(),
                null,
            )
            drawIn(upon, canvas, bounds.left, bounds.top, bounds.right, bounds.bottom)
            if (mask != null) {
                val maskBitmap = maskBitmap(mask, bounds.width(), bounds.height())
                paint.alpha = alphaValue
                paint.colorFilter = colorFilterValue
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                canvas.drawBitmap(maskBitmap, null, RectF(bounds), paint)
                paint.xfermode = null
            }
            canvas.restoreToCount(layer)
        }
    }

    private fun drawIn(drawable: Drawable, canvas: Canvas, left: Int, top: Int, right: Int, bottom: Int) {
        if (right <= left || bottom <= top) return
        drawable.setBounds(left, top, right, bottom)
        drawable.alpha = alphaValue
        drawable.colorFilter = colorFilterValue
        drawable.draw(canvas)
    }

    private fun maskBitmap(mask: Drawable, width: Int, height: Int): Bitmap {
        val cached = cachedMask
        if (cached != null && !cached.isRecycled && cached.width == width && cached.height == height) return cached
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        mask.setBounds(0, 0, width, height)
        mask.alpha = 255
        mask.colorFilter = null
        mask.draw(canvas)
        cachedMask = bitmap
        return bitmap
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        colorFilterValue = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = -1

    override fun getIntrinsicHeight(): Int = -1

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        // A new size invalidates the cached mask bitmap.
        cachedMask?.recycle()
        cachedMask = null
    }
}
