package org.gobovr.openhome.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.net.Uri
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.R as MaterialR

/** Small view and intent helpers shared by the activities. */
object Ui {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun themeColor(context: Context, attr: Int): Int {
        val typed = TypedValue()
        val found = context.theme.resolveAttribute(attr, typed, true)
        if (!found) return 0xFF171C24.toInt()
        return if (typed.resourceId != 0) ContextCompat.getColor(context, typed.resourceId) else typed.data
    }

    fun colorOnSurface(context: Context): Int = themeColor(context, MaterialR.attr.colorOnSurface)

    fun colorOnSurfaceVariant(context: Context): Int = themeColor(context, MaterialR.attr.colorOnSurfaceVariant)

    fun colorPrimary(context: Context): Int = themeColor(context, androidx.appcompat.R.attr.colorPrimary)

    fun openUrl(context: Context, url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show()
            false
        } catch (_: SecurityException) {
            Toast.makeText(context, "Could not open the browser", Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openAppInfo(context: Context, packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun hideKeyboard(view: View) {
        val manager = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
    }

    fun showKeyboard(view: View) {
        view.requestFocus()
        val manager = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    fun iconButton(context: Context, iconRes: Int, description: String, sizeDp: Int = 40, tint: Int? = null): ImageButton {
        val size = dp(context, sizeDp)
        return ImageButton(context).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            setBackgroundResource(android.R.drawable.list_selector_background)
            background = rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
            setImageResource(iconRes)
            contentDescription = description
            setColorFilter(tint ?: colorOnSurfaceVariant(context), PorterDuff.Mode.SRC_IN)
        }
    }

    fun rippleDrawable(context: Context, attr: Int = android.R.attr.selectableItemBackground): android.graphics.drawable.Drawable? {
        val typed = TypedValue()
        if (!context.theme.resolveAttribute(attr, typed, true)) return null
        return runCatching { ContextCompat.getDrawable(context, typed.resourceId) }.getOrNull()
    }

    fun selectableBackground(context: Context): android.graphics.drawable.Drawable? =
        rippleDrawable(context, android.R.attr.selectableItemBackground)

    class Row(
        val root: LinearLayout,
        val title: TextView,
        val summary: TextView,
        val trailing: LinearLayout,
    )

    /**
     * Builds a settings/list row: title + optional summary on the left, an optional trailing view
     * on the right. Clicking anywhere on the row runs [onClick].
     */
    fun row(
        context: Context,
        title: String,
        summary: String = "",
        onClick: (() -> Unit)? = null,
        trailing: View? = null,
    ): Row {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 4), dp(context, 10), dp(context, 4), dp(context, 10))
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                background = selectableBackground(context)
                setOnClickListener { onClick() }
            }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, 0, dp(context, 8), 0)
        }
        val titleView = TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(colorOnSurface(context))
        }
        val summaryView = TextView(context).apply {
            text = summary
            textSize = 13f
            setTextColor(colorOnSurfaceVariant(context))
            setLineSpacing(0f, 1.05f)
            visibility = if (summary.isBlank()) View.GONE else View.VISIBLE
        }
        texts.addView(titleView)
        texts.addView(summaryView)
        root.addView(texts)

        val trailingContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        if (trailing != null) {
            (trailing.parent as? android.view.ViewGroup)?.removeView(trailing)
            trailingContainer.addView(trailing)
        }
        root.addView(trailingContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        return Row(root, titleView, summaryView, trailingContainer)
    }

    fun sectionHeader(context: Context, title: String): TextView = TextView(context).apply {
        text = title.uppercase(java.util.Locale.ROOT)
        textSize = 12f
        letterSpacing = 0.08f
        setTextColor(colorPrimary(context))
        setPadding(dp(context, 4), dp(context, 20), dp(context, 4), dp(context, 6))
    }

    fun divider(context: Context): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1))
        setBackgroundColor(0x1F7A8494)
    }
}
