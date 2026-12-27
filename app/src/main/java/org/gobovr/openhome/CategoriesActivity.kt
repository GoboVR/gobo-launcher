package org.gobovr.openhome

import android.os.Bundle
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.gobovr.openhome.apps.AppEntry
import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryOrder
import org.gobovr.openhome.data.ManualCategory
import org.gobovr.openhome.ui.Dialogs
import org.gobovr.openhome.ui.Ui

/** Lists automatic and manual categories in drawer order. All can be reordered and renamed; manual ones can also be deleted and filled with apps. */
class CategoriesActivity : BaseActivity() {
    private lateinit var listRoot: LinearLayout
    private lateinit var toolbar: MaterialToolbar
    private lateinit var list: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var adapter: CategoryAdapter

    private var apps: List<AppEntry> = emptyList()
    private var removeRepoListener: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_list)
        listRoot = findViewById(R.id.listRoot)
        toolbar = findViewById(R.id.toolbar)
        list = findViewById(R.id.list)
        emptyText = findViewById(R.id.emptyText)
        applyInsets(listRoot)
        toolbar.title = "Categories"
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.menu.add(0, MENU_ADD, 0, "New category").apply {
            setIcon(R.drawable.ic_add)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        }
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == MENU_ADD) {
                promptNewCategory()
                true
            } else {
                false
            }
        }

        adapter = CategoryAdapter(
            onMove = { id, delta -> repo.moveCategory(id, delta) },
            onRename = { category -> promptRenameCategory(category) },
            onRenameAuto = { category -> promptRenameAutoCategory(category) },
            onDelete = { category -> confirmDelete(category) },
            onOpen = { category -> startActivity(CategoryAppsActivity.intent(this, category.id)) },
        )
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.itemAnimator = null
        emptyText.visibility = android.view.View.GONE
        apps = catalog.cached
    }

    override fun onStart() {
        super.onStart()
        removeRepoListener = repo.addListener { render() }
        catalog.load(repo.state.settings.iconPackPackage) { loaded ->
            if (isFinishing || isDestroyed) return@load
            apps = loaded
            render()
        }
    }

    override fun onStop() {
        removeRepoListener?.invoke()
        removeRepoListener = null
        super.onStop()
    }

    private fun render() {
        val state = repo.state
        val order = CategoryOrder.effectiveOrder(state.categoryOrder, state.manualCategories)
        val visibleKeys = apps.filter { it.key !in state.settings.hiddenApps }.mapTo(HashSet()) { it.key }
        val overrides = state.settings.autoCategoryOverrides
        val autoCounts = apps.filter { it.key in visibleKeys }.groupingBy { overrides[it.key] ?: it.autoCategory }.eachCount()
        val manualById = state.manualCategories.associateBy { it.id }

        val rows = ArrayList<CategoryRow>()
        for (id in order) {
            val auto = CategoryOrder.autoCategoryOf(id)
            if (auto != null) {
                val count = autoCounts[auto] ?: 0
                val name = state.settings.autoCategoryNames[auto.name]?.takeIf { it.isNotBlank() } ?: auto.displayName
                rows += CategoryRow(
                    id = id,
                    name = name,
                    summary = "Automatic · $count app${if (count == 1) "" else "s"} · pencil renames; move apps from the drawer's app menu",
                    manual = null,
                    auto = auto,
                )
                continue
            }
            val manualId = CategoryOrder.manualIdOf(id) ?: continue
            val manual = manualById[manualId] ?: continue
            val count = manual.appKeys.count { it in visibleKeys }
            rows += CategoryRow(
                id = id,
                name = manual.name,
                summary = "Custom · $count app${if (count == 1) "" else "s"} · tap to pick apps",
                manual = manual,
            )
        }
        adapter.submit(rows)
    }

    private fun promptNewCategory() {
        Dialogs.promptCategoryName(
            context = this,
            title = "New category",
            existingNames = repo.state.manualCategories.map { it.name },
            positiveLabel = "Create",
        ) { name ->
            if (repo.addManualCategory(name) == null) {
                Toast.makeText(this, "That category could not be created", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun promptRenameCategory(category: ManualCategory) {
        Dialogs.promptCategoryName(
            context = this,
            title = "Rename category",
            initial = category.name,
            existingNames = repo.state.manualCategories.map { it.name },
            excludeName = category.name,
        ) { name ->
            if (!repo.renameManualCategory(category.id, name)) {
                Toast.makeText(this, "That name is already used", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun promptRenameAutoCategory(category: AutoCategory) {
        val current = repo.autoCategoryName(category)
        // Offer every other category's current name as reserved so names stay unique.
        val otherNames = repo.state.manualCategories.map { it.name } +
            AutoCategory.entries.filter { it != category }.map { repo.autoCategoryName(it) }
        Dialogs.promptCategoryName(
            context = this,
            title = "Rename category",
            initial = current,
            existingNames = otherNames,
        ) { name ->
            if (!repo.setAutoCategoryName(category, name)) {
                Toast.makeText(this, "That name is already used", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun confirmDelete(category: ManualCategory) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete \"${category.name}\"?")
            .setMessage("The apps stay in the drawer. Only this manual category is removed.")
            .setPositiveButton("Delete") { _, _ -> repo.deleteManualCategory(category.id) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private data class CategoryRow(
        val id: String,
        val name: String,
        val summary: String,
        val manual: ManualCategory?,
        val auto: AutoCategory? = null,
    )

    private class CategoryAdapter(
        private val onMove: (String, Int) -> Unit,
        private val onRename: (ManualCategory) -> Unit,
        private val onRenameAuto: (AutoCategory) -> Unit,
        private val onDelete: (ManualCategory) -> Unit,
        private val onOpen: (ManualCategory) -> Unit,
    ) : RecyclerView.Adapter<CategoryAdapter.ViewHolder>() {
        private var rows: List<CategoryRow> = emptyList()

        fun submit(newRows: List<CategoryRow>) {
            rows = newRows
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = rows.size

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
            val row = rows[position]
            val context = container.context
            val manual = row.manual
            val uiRow = Ui.row(
                context = context,
                title = row.name,
                summary = row.summary,
                onClick = manual?.let { category -> { onOpen(category) } },
            )

            val up = Ui.iconButton(context, R.drawable.ic_arrow_up, "Move ${row.name} up", sizeDp = 34).apply {
                isEnabled = position > 0
                alpha = if (position > 0) 1f else 0.3f
                setOnClickListener { onMove(row.id, -1) }
            }
            val down = Ui.iconButton(context, R.drawable.ic_arrow_down, "Move ${row.name} down", sizeDp = 34).apply {
                isEnabled = position < rows.lastIndex
                alpha = if (position < rows.lastIndex) 1f else 0.3f
                setOnClickListener { onMove(row.id, 1) }
            }
            uiRow.trailing.addView(up)
            uiRow.trailing.addView(down)

            if (manual != null || row.auto != null) {
                val edit = Ui.iconButton(context, R.drawable.ic_edit, "Rename ${row.name}", sizeDp = 34).apply {
                    setOnClickListener {
                        if (manual != null) onRename(manual) else row.auto?.let(onRenameAuto)
                    }
                }
                uiRow.trailing.addView(edit)
            }
            if (manual != null) {
                val delete = Ui.iconButton(context, R.drawable.ic_delete, "Delete ${row.name}", sizeDp = 34).apply {
                    setOnClickListener { onDelete(manual) }
                }
                uiRow.trailing.addView(delete)
            }
            container.addView(uiRow.root)
        }

        class ViewHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
    }

    companion object {
        private const val MENU_ADD = 1001
    }
}
