package org.gobovr.openhome

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch
import org.gobovr.openhome.apps.AppEntry
import org.gobovr.openhome.ui.Ui
import java.util.Locale

/** Hide or unhide apps from the drawer and drawer search. */
class HiddenAppsActivity : BaseActivity() {
    private lateinit var listRoot: LinearLayout
    private lateinit var toolbar: MaterialToolbar
    private lateinit var headerText: TextView
    private lateinit var list: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var adapter: HiddenAppsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_list)
        listRoot = findViewById(R.id.listRoot)
        toolbar = findViewById(R.id.toolbar)
        headerText = findViewById(R.id.headerText)
        list = findViewById(R.id.list)
        emptyText = findViewById(R.id.emptyText)
        applyInsets(listRoot)
        toolbar.title = "Hide apps"
        toolbar.setNavigationOnClickListener { finish() }
        headerText.visibility = View.VISIBLE
        headerText.text = "Apps hidden here are removed from the app drawer and from drawer search. " +
            "Icons already on your home screen or dock stay there."

        adapter = HiddenAppsAdapter { entry, hidden ->
            repo.setAppHidden(entry.key, hidden)
            adapter.updateHidden(entry.key, hidden)
        }
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.itemAnimator = null
    }

    override fun onStart() {
        super.onStart()
        if (catalog.cached.isNotEmpty()) submit(catalog.cached)
        catalog.load(repo.state.settings.iconPackPackage) { loaded ->
            if (isFinishing || isDestroyed) return@load
            submit(loaded)
        }
    }

    private fun submit(apps: List<AppEntry>) {
        val hidden = repo.state.settings.hiddenApps
        val rows = apps.sortedWith(
            compareBy({ it.key in hidden }, { it.label.lowercase(Locale.ROOT) }, { it.key }),
        ).map { HiddenRow(it, it.key in hidden) }
        adapter.submit(rows)
        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        emptyText.text = "No apps found"
    }

    private data class HiddenRow(val entry: AppEntry, val hidden: Boolean)

    private class HiddenAppsAdapter(
        private val onToggle: (AppEntry, Boolean) -> Unit,
    ) : RecyclerView.Adapter<HiddenAppsAdapter.ViewHolder>() {
        private var rows: List<HiddenRow> = emptyList()

        fun submit(newRows: List<HiddenRow>) {
            rows = newRows
            notifyDataSetChanged()
        }

        fun updateHidden(key: String, hidden: Boolean) {
            val index = rows.indexOfFirst { it.entry.key == key }
            if (index < 0) return
            rows = rows.mapIndexed { i, row -> if (i == index) row.copy(hidden = hidden) else row }
            notifyItemChanged(index)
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
            val switch = MaterialSwitch(context).apply {
                isChecked = row.hidden
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val uiRow = Ui.row(
                context = context,
                title = row.entry.label,
                summary = if (row.hidden) "Hidden from the app drawer" else "Shown in the app drawer",
                onClick = { onToggle(row.entry, !row.hidden) },
                trailing = switch,
            )
            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 38), Ui.dp(context, 38)).apply {
                    marginEnd = Ui.dp(context, 12)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(row.entry.icon)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            uiRow.root.addView(icon, 0)
            uiRow.root.contentDescription = "${row.entry.label}: ${if (row.hidden) "hidden" else "shown"}"
            container.addView(uiRow.root)
        }

        class ViewHolder(val container: FrameLayout) : RecyclerView.ViewHolder(container)
    }
}
