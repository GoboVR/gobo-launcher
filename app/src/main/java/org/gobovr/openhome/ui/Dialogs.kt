package org.gobovr.openhome.ui

import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.gobovr.openhome.data.MAX_CATEGORY_NAME_LENGTH

/** Shared small dialogs. */
object Dialogs {
    /**
     * Asks for a category name. [onValid] runs only for a non-blank, short, unique name; the
     * dialog stays open with an error otherwise. [excludeName] is ignored in the duplicate check
     * so renaming a category to its own name is allowed.
     */
    fun promptCategoryName(
        context: Context,
        title: String,
        initial: String = "",
        existingNames: Collection<String>,
        excludeName: String? = null,
        positiveLabel: String = "Save",
        onValid: (String) -> Unit,
    ) {
        val input = EditText(context).apply {
            hint = "Category name"
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            setText(initial)
            setSelection(text.length)
            setTextColor(Ui.colorOnSurface(context))
            setHintTextColor(Ui.colorOnSurfaceVariant(context))
        }
        val container = FrameLayout(context).apply {
            setPadding(Ui.dp(context, 24), Ui.dp(context, 8), Ui.dp(context, 24), 0)
            addView(input, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(container)
            .setPositiveButton(positiveLabel, null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            input.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text?.toString()?.trim().orEmpty()
                val error = when {
                    name.isEmpty() -> "Type a name"
                    name.length > MAX_CATEGORY_NAME_LENGTH -> "Use $MAX_CATEGORY_NAME_LENGTH characters or fewer"
                    existingNames.any { it.equals(name, ignoreCase = true) && !it.equals(excludeName.orEmpty(), ignoreCase = true) } ->
                        "That name is already used"
                    else -> null
                }
                if (error != null) {
                    input.error = error
                    return@setOnClickListener
                }
                onValid(name)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
