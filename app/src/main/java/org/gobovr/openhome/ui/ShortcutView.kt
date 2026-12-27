package org.gobovr.openhome.ui

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Icon + label view used for home shortcuts and dock shortcuts. */
class ShortcutView(context: Context) : LinearLayout(context) {
    private val iconView = ImageView(context)
    private val labelView = TextView(context)
    private val iconSizePx: Int

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        // Keep the shortcut itself accessible (callers set contentDescription on it);
        // only the decorative icon is hidden from TalkBack.
        clipChildren = false
        setPadding(Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2), Ui.dp(context, 2))
        iconSizePx = Ui.dp(context, 48)
        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        iconView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(iconView, LayoutParams(iconSizePx, iconSizePx))
        labelView.gravity = Gravity.CENTER_HORIZONTAL
        labelView.maxLines = 1
        labelView.ellipsize = android.text.TextUtils.TruncateAt.END
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        labelView.setPadding(Ui.dp(context, 2), Ui.dp(context, 3), Ui.dp(context, 2), 0)
        addView(labelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        foreground = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
    }

    fun bind(
        icon: Drawable?,
        label: String,
        iconSizePx: Int,
        labelColor: Int,
        shadow: Boolean,
        iconTint: Int? = null,
    ) {
        iconView.layoutParams = LayoutParams(iconSizePx, iconSizePx)
        iconView.setImageDrawable(icon ?: ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon))
        iconView.colorFilter = if (iconTint != null) PorterDuffColorFilter(iconTint, PorterDuff.Mode.SRC_IN) else null
        labelView.text = label
        labelView.setTextColor(labelColor)
        if (shadow) {
            labelView.setShadowLayer(Ui.dp(context, 3).coerceAtLeast(3).toFloat(), 0f, Ui.dp(context, 1).toFloat(), 0xCC000000.toInt())
        } else {
            labelView.setShadowLayer(0f, 0f, 0f, 0)
        }
    }
}
