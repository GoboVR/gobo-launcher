package org.gobovr.openhome

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.gobovr.openhome.apps.AppEntry
import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryOrder
import org.gobovr.openhome.core.DrawerApp
import org.gobovr.openhome.core.DrawerModel
import org.gobovr.openhome.core.DrawerTab
import org.gobovr.openhome.core.DrawerTabKind
import org.gobovr.openhome.data.DOCK_CAPACITY
import org.gobovr.openhome.ui.Dialogs
import org.gobovr.openhome.ui.Ui

/** App drawer: search, automatic and manual category chips, and a grid of apps. */
class DrawerActivity : BaseActivity() {
    private lateinit var drawerRoot: LinearLayout
    private lateinit var drawerSearchPill: LinearLayout
    private lateinit var drawerSearch: EditText
    private lateinit var drawerSettings: ImageButton
    private lateinit var chipRow: LinearLayout
    private lateinit var drawerGrid: RecyclerView
    private lateinit var drawerEmpty: TextView

    private lateinit var gridAdapter: AppGridAdapter
    private var apps: List<AppEntry> = emptyList()
    private var appsByKey: Map<String, AppEntry> = emptyMap()
    private var tabs: List<DrawerTab> = emptyList()
    private var selectedTabId = DrawerModel.ALL_TAB_ID
    private var query = ""
    private var removeRepoListener: (() -> Unit)? = null
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchTracking = false
    private var touchStartedAtTop = false
    private val swipeCloseThreshold by lazy { Ui.dp(this, 72) + android.view.ViewConfiguration.get(this).scaledTouchSlop }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_drawer)
        drawerRoot = findViewById(R.id.drawerRoot)
        drawerSearchPill = findViewById(R.id.drawerSearchPill)
        drawerSearch = findViewById(R.id.drawerSearch)
        drawerSettings = findViewById(R.id.drawerSettings)
        chipRow = findViewById(R.id.chipRow)
        drawerGrid = findViewById(R.id.drawerGrid)
        drawerEmpty = findViewById(R.id.drawerEmpty)
        applyInsets(drawerRoot, handleIme = true)

        apps = catalog.cached
        appsByKey = apps.associateBy { it.key }

        drawerSettings.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        drawerSearchPill.setOnClickListener { Ui.showKeyboard(drawerSearch) }
        drawerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                refreshApps()
            }
        })
        drawerSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                Ui.hideKeyboard(drawerSearch)
                true
            } else {
                false
            }
        }

        gridAdapter = AppGridAdapter(
            onClick = { entry -> launchApp(entry) },
            onLongClick = { entry -> showAppMenu(entry) },
        )
        drawerGrid.layoutManager = GridLayoutManager(this, drawerColumns())
        drawerGrid.adapter = gridAdapter
        drawerGrid.itemAnimator = null

        removeRepoListener = repo.addListener { renderAll() }
    }

    override fun onStart() {
        super.onStart()
        loadApps()
    }

    override fun onDestroy() {
        removeRepoListener?.invoke()
        removeRepoListener = null
        super.onDestroy()
    }

    /** Swipe down on the drawer (starting with the grid at the top) closes it. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.x
                touchDownY = ev.y
                touchTracking = true
                touchStartedAtTop = !drawerGrid.canScrollVertically(-1)
            }

            MotionEvent.ACTION_UP -> {
                if (touchTracking) {
                    touchTracking = false
                    val dx = ev.x - touchDownX
                    val dy = ev.y - touchDownY
                    if (touchStartedAtTop && dy > swipeCloseThreshold && dy > kotlin.math.abs(dx) * 1.4f &&
                        !drawerGrid.canScrollVertically(-1)
                    ) {
                        closeDrawer()
                        return true
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> touchTracking = false
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun closeDrawer() {
        Ui.hideKeyboard(drawerSearch)
        finish()
    }

    private fun drawerColumns(): Int {
        val widthDp = resources.configuration.screenWidthDp
        return when {
            widthDp >= 720 -> 6
            widthDp >= 400 -> 5
            else -> 4
        }
    }

    private fun loadApps() {
        catalog.load(repo.state.settings.iconPackPackage) { loaded ->
            if (isFinishing || isDestroyed) return@load
            apps = loaded
            appsByKey = loaded.associateBy { it.key }
            renderAll()
        }
    }

    private fun buildDrawerApps(): List<DrawerApp> {
        val overrides = repo.state.settings.autoCategoryOverrides
        return apps.map { DrawerApp(it.key, it.label, overrides[it.key] ?: it.autoCategory) }
    }

    private fun renderAll() {
        val state = repo.state
        val drawerApps = buildDrawerApps()
        val hidden = state.settings.hiddenApps
        val visibleApps = drawerApps.filter { it.key !in hidden }
        tabs = DrawerModel.buildTabs(visibleApps, state.manualCategories, state.categoryOrder, state.settings.autoCategoryNames)

        val valid = HashSet<String>()
        valid += DrawerModel.ALL_TAB_ID
        valid += tabs.map { it.id }
        if (selectedTabId !in valid) selectedTabId = DrawerModel.ALL_TAB_ID

        renderChips()
        refreshApps()
    }

    private fun renderChips() {
        chipRow.removeAllViews()
        val state = repo.state
        val allCount = apps.count { it.key !in state.settings.hiddenApps }
        chipRow.addView(makeChip("All", DrawerModel.ALL_TAB_ID, allCount))
        for (tab in tabs) {
            chipRow.addView(makeChip(tab.name, tab.id, tab.count))
        }
    }

    private fun makeChip(label: String, id: String, count: Int): TextView {
        return TextView(this).apply {
            text = label
            contentDescription = "$label, $count apps"
            textSize = 14f
            setTextColor(ContextCompat.getColorStateList(this@DrawerActivity, R.color.chip_text))
            setBackgroundResource(R.drawable.bg_chip)
            isSelected = id == selectedTabId
            isClickable = true
            isFocusable = true
            gravity = Gravity.CENTER
            setPadding(Ui.dp(this@DrawerActivity, 14), Ui.dp(this@DrawerActivity, 8), Ui.dp(this@DrawerActivity, 14), Ui.dp(this@DrawerActivity, 8))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = Ui.dp(this@DrawerActivity, 8)
            }
            setOnClickListener {
                if (selectedTabId != id) {
                    selectedTabId = id
                    renderChips()
                    refreshApps()
                    drawerGrid.scrollToPosition(0)
                }
            }
        }
    }

    private fun refreshApps() {
        val state = repo.state
        val filtered = DrawerModel.filterApps(buildDrawerApps(), state.settings.hiddenApps, selectedTabId, query, state.manualCategories)
        val visible = filtered.mapNotNull { appsByKey[it.key] }
        gridAdapter.submit(visible)

        if (visible.isEmpty()) {
            drawerEmpty.visibility = View.VISIBLE
            val tab = tabs.firstOrNull { it.id == selectedTabId }
            drawerEmpty.text = when {
                query.isNotBlank() -> "No apps match \"${query.trim()}\""
                tab?.kind == DrawerTabKind.MANUAL -> "No apps in this category yet.\nLong-press an app in All and choose Edit categories."
                else -> "No apps found"
            }
        } else {
            drawerEmpty.visibility = View.GONE
        }
    }

    private fun launchApp(entry: AppEntry) {
        if (!org.gobovr.openhome.apps.AppLauncher.launch(this, entry.key)) {
            Toast.makeText(this, "${entry.label} is not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppMenu(entry: AppEntry) {
        val items = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        items += "Add to home"
        actions += { addToHome(entry) }
        val inDock = repo.isInDock(entry.key)
        items += if (inDock) "Remove from dock" else "Pin to dock"
        actions += { toggleDock(entry) }
        items += "Edit manual categories…"
        actions += { editCategoriesFor(entry) }
        items += "Automatic category…"
        actions += { pickAutoCategory(entry) }
        items += "New category and add…"
        actions += { newCategoryFor(entry) }
        items += "App info"
        actions += { Ui.openAppInfo(this, entry.packageName) }
        items += "Hide app"
        actions += {
            repo.setAppHidden(entry.key, true)
            Toast.makeText(this, "${entry.label} hidden from the drawer", Toast.LENGTH_SHORT).show()
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(entry.label)
            .setItems(items.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private fun addToHome(entry: AppEntry) {
        val pageIndex = repo.currentPage.coerceIn(0, repo.state.pages.lastIndex)
        val item = repo.addAppToPage(entry.key, entry.label, pageIndex)
        if (item == null) {
            Toast.makeText(this, "Page ${pageIndex + 1} is full. Long-press the home screen to add an empty page.", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Added to page ${pageIndex + 1}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleDock(entry: AppEntry) {
        if (repo.isInDock(entry.key)) {
            repo.removeDockApp(entry.key)
            Toast.makeText(this, "Removed from dock", Toast.LENGTH_SHORT).show()
        } else if (repo.addDockApp(entry.key)) {
            Toast.makeText(this, "Pinned to dock", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "The dock has $DOCK_CAPACITY places. Remove one first.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickAutoCategory(entry: AppEntry) {
        val current = repo.effectiveAutoCategory(entry.key, entry.autoCategory)
        val categories = AutoCategory.entries
        val labels = categories.map { repo.autoCategoryName(it) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Automatic category for ${entry.label}")
            .setSingleChoiceItems(labels, categories.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                val chosen = categories[which]
                repo.setAppAutoCategory(entry.key, chosen)
                Toast.makeText(this, "${entry.label} moved to ${repo.autoCategoryName(chosen)}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editCategoriesFor(entry: AppEntry) {
        val categories = repo.state.manualCategories
        if (categories.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("No manual categories")
                .setMessage("Create one first with \"New category and add…\".")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val checked = BooleanArray(categories.size) { entry.key in categories[it].appKeys }
        MaterialAlertDialogBuilder(this)
            .setTitle("Categories for ${entry.label}")
            .setMultiChoiceItems(categories.map { it.name }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Save") { _, _ ->
                val chosen = categories.filterIndexed { index, _ -> checked[index] }.map { it.id }.toSet()
                repo.setAppCategories(entry.key, chosen)
                Toast.makeText(this, "Categories updated", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun newCategoryFor(entry: AppEntry) {
        Dialogs.promptCategoryName(
            context = this,
            title = "New category",
            existingNames = repo.state.manualCategories.map { it.name },
        ) { name ->
            val category = repo.addManualCategory(name)
            if (category != null) {
                repo.setAppInCategory(category.id, entry.key, true)
                selectedTabId = CategoryOrder.manualId(category.id)
                Toast.makeText(this, "${entry.label} added to $name", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "That category could not be created", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private class AppGridAdapter(
        private val onClick: (AppEntry) -> Unit,
        private val onLongClick: (AppEntry) -> Unit,
    ) : RecyclerView.Adapter<AppGridAdapter.ViewHolder>() {
        private var items: List<AppEntry> = emptyList()

        fun submit(newItems: List<AppEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
            val context = parent.context
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(Ui.dp(context, 6), Ui.dp(context, 10), Ui.dp(context, 6), Ui.dp(context, 10))
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                )
                isClickable = true
                isFocusable = true
                foreground = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            }
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 52))
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val label = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(context, 6)
                }
                gravity = Gravity.CENTER_HORIZONTAL
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                textSize = 12f
                setTextColor(Ui.colorOnSurface(context))
            }
            root.addView(icon)
            root.addView(label)
            return ViewHolder(root, icon, label)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = items[position]
            holder.label.text = entry.label
            holder.icon.setImageDrawable(entry.icon)
            holder.root.contentDescription = entry.label
            holder.root.setOnClickListener { onClick(entry) }
            holder.root.setOnLongClickListener {
                onLongClick(entry)
                true
            }
        }

        class ViewHolder(val root: LinearLayout, val icon: ImageView, val label: TextView) : RecyclerView.ViewHolder(root)
    }
}
