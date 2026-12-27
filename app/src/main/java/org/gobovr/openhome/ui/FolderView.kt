package org.gobovr.openhome.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.gobovr.openhome.apps.AppEntry
import kotlin.math.roundToInt

/** Folder tile on the home screen: up to four small app icons in a rounded square plus a label. */
class FolderView(context: Context) : LinearLayout(context) {
    private val preview = FrameLayout(context)
    private val labelView = TextView(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        clipChildren = false
        setPadding(Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2))
        preview.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(preview)
        labelView.gravity = Gravity.CENTER_HORIZONTAL
        labelView.maxLines = 1
        labelView.ellipsize = android.text.TextUtils.TruncateAt.END
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        labelView.setPadding(Ui.dp(context, 2), Ui.dp(context, 3), Ui.dp(context, 2), 0)
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        foreground = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
    }

    fun bind(apps: List<AppEntry>, label: String, iconSizePx: Int, labelColor: Int, shadow: Boolean) {
        preview.layoutParams = LayoutParams(iconSizePx, iconSizePx)
        preview.setPadding(0, 0, 0, 0)
        preview.background = GradientDrawable().apply {
            cornerRadius = iconSizePx * 0.24f
            setColor(0x59101820)
        }
        preview.removeAllViews()
        val grid = GridLayout(context).apply {
            columnCount = 2
            rowCount = 2
            useDefaultMargins = false
        }
        val inner = (iconSizePx * 0.68f).roundToInt().coerceAtLeast(1)
        val cell = inner / 2
        val pad = (iconSizePx - inner) / 2
        for (i in 0 until 4) {
            val app = apps.getOrNull(i)
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                setPadding(Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2))
                if (app != null) {
                    setImageDrawable(app.icon)
                } else {
                    visibility = android.view.View.INVISIBLE
                }
            }
            val params = GridLayout.LayoutParams(
                GridLayout.spec(i / 2),
                GridLayout.spec(i % 2),
            ).apply {
                width = cell
                height = cell
            }
            grid.addView(image, params)
        }
        preview.addView(
            grid,
            FrameLayout.LayoutParams(inner, inner, Gravity.CENTER).apply {
                leftMargin = 0
                topMargin = 0
            },
        )
        if (pad == 0) {
            preview.setPadding(0, 0, 0, 0)
        }
        labelView.text = label
        labelView.setTextColor(labelColor)
        if (shadow) {
            labelView.setShadowLayer(Ui.dp(context, 3).coerceAtLeast(3).toFloat(), 0f, Ui.dp(context, 1).toFloat(), 0xCC000000.toInt())
        } else {
            labelView.setShadowLayer(0f, 0f, 0f, 0)
        }
    }
}
