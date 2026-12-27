package org.gobovr.openhome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.checkbox.MaterialCheckBox
import org.gobovr.openhome.apps.AppEntry
import org.gobovr.openhome.ui.Ui
import java.util.Locale

/** Pick which apps belong to one manual category. Apps can be in more than one manual category. */
class CategoryAppsActivity : BaseActivity() {
    private lateinit var toolbar: MaterialToolbar
    private lateinit var categorySearch: EditText
    private lateinit var categoryAppsList: RecyclerView
    private lateinit var categoryAppsEmpty: TextView
    private lateinit var adapter: CategoryAppsAdapter

    private val categoryId: String by lazy { intent.getStringExtra(EXTRA_CATEGORY_ID).orEmpty() }
    private var apps: List<AppEntry> = emptyList()
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (repo.state.manualCategories.none { it.id == categoryId }) {
            finish()
            return
        }
        setContentView(R.layout.activity_category_apps)
        applyInsets(findViewById(R.id.categoryAppsRoot), handleIme = true)
        toolbar = findViewById(R.id.toolbar)
        categorySearch = findViewById(R.id.categorySearch)
        categoryAppsList = findViewById(R.id.categoryAppsList)
        categoryAppsEmpty = findViewById(R.id.categoryAppsEmpty)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.subtitle = "Pick apps"

        categorySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                refresh()
            }
        })
        categorySearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                Ui.hideKeyboard(categorySearch)
                true
            } else {
                false
            }
        }

        adapter = CategoryAppsAdapter { entry, checked ->
            if (!repo.setAppInCategory(categoryId, entry.key, checked)) {
                // Category disappeared; close instead of leaving a screen that cannot save.
                finish()
            } else {
                adapter.setChecked(entry.key, checked)
            }
        }
        categoryAppsList.layoutManager = LinearLayoutManager(this)
        categoryAppsList.adapter = adapter
        categoryAppsList.itemAnimator = null
    }

    override fun onStart() {
        super.onStart()
        val category = repo.state.manualCategories.firstOrNull { it.id == categoryId }
        if (category == null) {
            finish()
            return
        }
        toolbar.title = category.name
        apps = catalog.cached
        refresh()
        catalog.load(repo.state.settings.iconPackPackage) { loaded ->
            if (isFinishing || isDestroyed) return@load
            apps = loaded
            refresh()
        }
    }

    private fun refresh() {
        val category = repo.state.manualCategories.firstOrNull { it.id == categoryId } ?: return
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = apps.filter { q.isEmpty() || it.label.lowercase(Locale.ROOT).contains(q) }
            .sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.key }))
        adapter.submit(filtered, category.appKeys)
        if (filtered.isEmpty()) {
            categoryAppsEmpty.visibility = View.VISIBLE
            categoryAppsEmpty.text = if (q.isEmpty()) "No apps found" else "No apps match \"${query.trim()}\""
        } else {
            categoryAppsEmpty.visibility = View.GONE
        }
    }

    private class CategoryAppsAdapter(
        private val onToggle: (AppEntry, Boolean) -> Unit,
    ) : RecyclerView.Adapter<CategoryAppsAdapter.ViewHolder>() {
        private var items: List<AppEntry> = emptyList()
        private var checkedKeys: Set<String> = emptySet()

        fun submit(newItems: List<AppEntry>, newCheckedKeys: Set<String>) {
            items = newItems
            checkedKeys = newCheckedKeys.toSet()
            notifyDataSetChanged()
        }

        fun setChecked(key: String, checked: Boolean) {
            checkedKeys = if (checked) checkedKeys + key else checkedKeys - key
            val index = items.indexOfFirst { it.key == key }
            if (index >= 0) notifyItemChanged(index)
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val container = FrameLayout(parent.context)
            container.layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT,
            )
            return ViewHolder(container)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val container = holder.container
            container.removeAllViews()
            val entry = items[position]
            val checked = entry.key in checkedKeys
            val context = container.context
            val checkBox = MaterialCheckBox(context).apply {
                isChecked = checked
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val uiRow = Ui.row(
                context = context,
                title = entry.label,
                summary = "",
                onClick = { onToggle(entry, !(entry.key in checkedKeys)) },
                trailing = checkBox,
            )
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 38), Ui.dp(context, 38)).apply {
                    marginEnd = Ui.dp(context, 12)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(entry.icon)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            uiRow.root.addView(icon, 0)
            uiRow.root.contentDescription = "${entry.label}: ${if (checked) "in category" else "not in category"}"
            container.addView(uiRow.root)
        }

        class ViewHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
    }

    companion object {
        private const val EXTRA_CATEGORY_ID = "category_id"

        fun intent(context: Context, categoryId: String): Intent =
            Intent(context, CategoryAppsActivity::class.java).putExtra(EXTRA_CATEGORY_ID, categoryId)
    }
}
