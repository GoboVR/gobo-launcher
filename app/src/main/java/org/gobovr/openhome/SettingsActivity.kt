package org.gobovr.openhome

import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.data.GRID_CHOICES
import org.gobovr.openhome.data.ICON_SIZE_CHOICES_DP
import org.gobovr.openhome.data.ThemeMode
import org.gobovr.openhome.feed.DiscoverProtocol
import org.gobovr.openhome.feed.FeedProviders
import org.gobovr.openhome.icons.IconPackManager
import org.gobovr.openhome.imports.LawnchairArchive
import org.gobovr.openhome.imports.LawnchairDb
import org.gobovr.openhome.imports.LawnchairImportException
import org.gobovr.openhome.imports.LawnchairImportPlan
import org.gobovr.openhome.imports.LawnchairPlanner
import org.gobovr.openhome.imports.LawnchairPrefsParser
import org.gobovr.openhome.ui.Ui
import java.io.File

/** Basic launcher settings: grid, icon size, dock/search/page dots, feed, theme, hidden, categories, icon pack. */
class SettingsActivity : BaseActivity() {
    private lateinit var scrollRoot: LinearLayout
    private lateinit var toolbar: MaterialToolbar
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var importRunning = false

    private val lawnchairImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) startLawnchairImport(uri)
    }

    private val defaultHomeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (isDefaultHome()) {
            Toast.makeText(this, "Now your default home app", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Home app not changed", Toast.LENGTH_SHORT).show()
        }
        renderSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scroll)
        scrollRoot = findViewById(R.id.scrollRoot)
        toolbar = findViewById(R.id.toolbar)
        scroll = findViewById(R.id.scroll)
        content = findViewById(R.id.content)
        applyInsets(scrollRoot)
        toolbar.title = "Settings"
        toolbar.setNavigationOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        renderSettings()
    }

    private fun refreshSettings() {
        val y = scroll.scrollY
        renderSettings()
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun renderSettings() {
        val state = repo.state
        val s = state.settings
        content.removeAllViews()

        content.addView(Ui.sectionHeader(this, "Home screen"))
        content.addView(valueRow("Grid size", "${s.gridColumns} × ${s.gridRows}") { showGridDialog(s.gridColumns, s.gridRows) })
        content.addView(valueRow("Icon size", "${s.iconSizeDp} dp") { showIconSizeDialog(s.iconSizeDp) })
        content.addView(toggleRow("Show dock", "App shortcuts and the Apps button at the bottom", s.showDock) { repo.setDockVisible(it) })
        content.addView(toggleRow("Show search bar", "DuckDuckGo search bar at the bottom", s.showSearchBar) { repo.setSearchBarVisible(it) })
        content.addView(toggleRow("Show page indicator", "Dots for your home pages", s.showPageIndicator) { repo.setPageIndicatorVisible(it) })

        content.addView(Ui.sectionHeader(this, "App drawer"))
        val autoCount = AutoCategory.entries.size
        content.addView(valueRow(
            title = "Manage categories",
            summary = "${state.manualCategories.size} manual · $autoCount automatic · reorder, rename, pick apps",
        ) { startActivity(Intent(this, CategoriesActivity::class.java)) })
        content.addView(valueRow(
            title = "Hide apps",
            summary = if (s.hiddenApps.isEmpty()) "No hidden apps" else "${s.hiddenApps.size} hidden from the drawer",
        ) { startActivity(Intent(this, HiddenAppsActivity::class.java)) })

        content.addView(Ui.sectionHeader(this, "Icons"))
        val packSummary = s.iconPackPackage?.let { "Applied: ${IconPackManager.labelFor(this, it)}" } ?: "System icons"
        content.addView(valueRow("Icon pack", "$packSummary · standard packs and Icon Pack Studio APK exports") {
            startActivity(Intent(this, IconPackActivity::class.java))
        })

        content.addView(Ui.sectionHeader(this, "News feed"))
        content.addView(toggleRow(
            "Show feed page",
            "Swipe to the page left of Home for Google Discover (or the optional web page fallback).",
            s.showFeed,
        ) { repo.setFeedEnabled(it) })
        val providerPkg = s.feedProvider?.takeIf { it.isNotBlank() }
        val providerSummary = if (providerPkg == null) {
            "None (not selected)"
        } else {
            val label = FeedProviders.labelFor(this, providerPkg)
            if (FeedProviders.isInstalled(this, providerPkg)) "$label selected" else "$label (not installed)"
        }
        content.addView(valueRow(
            title = "Feed provider",
            summary = "$providerSummary · choose Google app, Lawnfeed 4, AIDL Bridge, Discover Relay, or another installed bridge.",
        ) { showFeedProviderDialog() })
        content.addView(toggleRow(
            "Use web page fallback",
            "Off by default. If no Discover provider connects, show news.google.com in a web view instead. Links open in your browser.",
            s.feedWebFallback,
        ) { repo.setFeedWebFallback(it) })
        content.addView(valueRow(
            title = "Feed not connecting?",
            summary = "On Google app 17.82 and later, the installed Google app may refuse the connection. " +
                "Discover Relay may work instead; it needs Shizuku. Tap for Discover Relay on GitHub:\n" +
                DiscoverProtocol.DISCOVER_RELAY_URL,
        ) { Ui.openUrl(this, DiscoverProtocol.DISCOVER_RELAY_URL) })

        content.addView(Ui.sectionHeader(this, "Appearance"))
        val themeSummary = when (s.theme) {
            ThemeMode.SYSTEM -> "System (${if (LauncherApp.ThemeManager.isNight(this)) "dark" else "light"} now)"
            ThemeMode.LIGHT -> "Light"
            ThemeMode.DARK -> "Dark"
        }
        content.addView(valueRow("Theme", themeSummary) { showThemeDialog(s.theme) })

        content.addView(Ui.sectionHeader(this, "Backup and import"))
        content.addView(valueRow(
            title = "Import Lawnchair home screen",
            summary = "Pick a Lawnchair backup (.lawnchairbackup or .zip). The file is checked first; your current home screen stays if the file is bad.",
        ) {
            if (importRunning) {
                Toast.makeText(this, "An import is already running", Toast.LENGTH_SHORT).show()
            } else {
                // Any file type, because phones often do not know .lawnchairbackup and .zip names.
                lawnchairImportLauncher.launch(arrayOf("*/*"))
            }
        })

        content.addView(Ui.sectionHeader(this, "Home app"))
        content.addView(toggleRow(
            "Ask to set as default home",
            "Show a prompt when this launcher is not your default home app",
            s.promptDefaultHome,
        ) { repo.setPromptDefaultHome(it) })
        content.addView(valueRow(
            title = "Set as default home now",
            summary = if (isDefaultHome()) "This launcher is your default home app" else "Open Android's prompt to choose the default home app",
        ) { requestDefaultHome() })

        content.addView(Ui.sectionHeader(this, "About"))
        content.addView(Ui.row(
            this,
            BuildConfig.APP_LABEL,
            "Version ${BuildConfig.VERSION_NAME} · GPL-3.0 · no ads, no analytics, no tracking",
        ).root)

        val spacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, Ui.dp(this@SettingsActivity, 20)) }
        content.addView(spacer)
    }

    // ---------------------------------------------------------------- Lawnchair import

    private fun startLawnchairImport(uri: Uri) {
        if (importRunning) return
        importRunning = true
        Toast.makeText(this, "Checking the Lawnchair backup…", Toast.LENGTH_SHORT).show()
        val appContext = applicationContext
        val existingHidden = repo.state.settings.hiddenApps
        Thread {
            val result = runCatching { buildLawnchairPlan(appContext, uri, existingHidden) }
            runOnUiThread {
                importRunning = false
                result.fold(
                    onSuccess = { plan -> applyLawnchairPlan(plan) },
                    onFailure = { error ->
                        val message = when (error) {
                            is LawnchairImportException -> error.message ?: "Could not read this backup."
                            else -> "Could not read this backup: ${error.message ?: "unknown error"}"
                        }
                        MaterialAlertDialogBuilder(this)
                            .setTitle("Import failed")
                            .setMessage("$message\n\nYour current home screen was not changed.")
                            .setPositiveButton("OK", null)
                            .show()
                    },
                )
            }
        }.start()
    }

    /** Runs off the main thread. Reads and checks the whole backup before anything changes. */
    private fun buildLawnchairPlan(
        context: android.content.Context,
        uri: Uri,
        existingHidden: Set<String>,
    ): LawnchairImportPlan {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw LawnchairImportException("Could not open the file from storage.")
        val archive = input.use { LawnchairArchive.read(it) }
        val backup = LawnchairPrefsParser.parse(archive)
        val dbFile = File(context.cacheDir, "lawnchair-import-${System.nanoTime()}.db")
        try {
            dbFile.outputStream().use { it.write(archive.launcherDb) }
            val favorites = LawnchairDb.read(dbFile)
            val installed = LawnchairDb.installedLauncherApps(context)
            val widgetLabels = LawnchairDb.installedWidgetLabels(context)
            val packStatus = backup.iconPackPackage?.let { LawnchairDb.iconPackStatus(context, it) }
            return LawnchairPlanner.plan(
                backup = backup,
                favorites = favorites,
                installed = installed,
                widgetLabels = widgetLabels,
                iconPackAvailable = packStatus?.first == true,
                iconPackLabel = packStatus?.second,
                currentHidden = existingHidden,
            )
        } finally {
            dbFile.delete()
        }
    }

    private fun applyLawnchairPlan(plan: LawnchairImportPlan) {
        val applied = repo.importLayout(
            pages = plan.pages,
            dock = plan.dock,
            gridColumns = plan.gridColumns,
            gridRows = plan.gridRows,
            iconPackPackage = plan.iconPackPackage,
            applyIconPack = plan.iconPackPackage != null,
            hiddenApps = plan.hiddenApps,
        )
        if (!applied) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Import failed")
                .setMessage("The backup layout could not be applied. Your current home screen was not changed.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        refreshSettings()
        showLawnchairSummary(plan)
    }

    private fun showLawnchairSummary(plan: LawnchairImportPlan) {
        val text = buildString {
            append("Imported from Lawnchair.\n\n")
            append(plural(plan.appsPlaced, "app", "apps") + " placed on " + plural(plan.pages.size, "page", "pages"))
            if (plan.folders.isNotEmpty()) {
                append(", " + plural(plan.folders.size, "folder", "folders") + " (")
                append(plan.folders.joinToString(", ") { "${it.label}: ${it.appKeys.size} apps" })
                append(")")
            }
            append(".\n")
            append("Dock: " + plural(plan.dock.size, "app", "apps") + ".")

            val emptyPages = plan.pages.withIndex().filter { it.value.items.isEmpty() }.map { it.index + 1 }
            if (emptyPages.isNotEmpty()) {
                append("\nEmpty page" + (if (emptyPages.size == 1) " " else "s ") + emptyPages.joinToString(", ") +
                    " (their items were widgets that were skipped).")
            }

            if (plan.widgetsSkipped.isNotEmpty()) {
                append("\n\nWidgets skipped (" + plan.widgetsSkipped.size + "). Android widget ids cannot be copied. ")
                append("Add them again: long-press an empty part of the home screen > Add widget.\n")
                for (widget in plan.widgetsSkipped) {
                    append("• ${widget.label} — ${widget.spanX} × ${widget.spanY}")
                    if (widget.page > 0) append(", page ${widget.page}, row ${widget.cellY + 1}, column ${widget.cellX + 1}")
                    if (!widget.installed) append(" (widget provider not installed)")
                    append("\n")
                }
            }

            if (plan.notFound.isNotEmpty()) {
                append("\nItems not found on this phone (" + plan.notFound.size + "):\n")
                for (item in plan.notFound) {
                    append("• ${item.label}")
                    if (!item.detail.isNullOrBlank()) append(" — ${item.detail}")
                    append("\n")
                }
            }

            if (plan.settingsApplied.isNotEmpty()) {
                append("\nSettings applied:\n")
                for (line in plan.settingsApplied) append("• $line\n")
            }
            if (plan.settingsSkipped.isNotEmpty()) {
                append("\nSettings skipped:\n")
                for (line in plan.settingsSkipped) append("• $line\n")
            }
        }.trim()
        MaterialAlertDialogBuilder(this)
            .setTitle("Import complete")
            .setMessage(text)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun plural(count: Int, one: String, many: String): String =
        "$count ${if (count == 1) one else many}"

    private fun valueRow(title: String, summary: String, onClick: () -> Unit): View = Ui.row(this, title, summary, onClick).root

    private fun toggleRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val switch = MaterialSwitch(this).apply {
            isChecked = checked
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val row = Ui.row(this, title, summary, onClick = {
            val newValue = !switch.isChecked
            switch.isChecked = newValue
            onChange(newValue)
        }, trailing = switch)
        row.root.contentDescription = "$title: ${if (checked) "on" else "off"}"
        return row.root
    }

    private fun showSingleChoiceDialog(title: String, labels: List<String>, selectedIndex: Int, onPick: (Int) -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), selectedIndex.coerceAtLeast(0)) { dialog, which ->
                dialog.dismiss()
                onPick(which)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showGridDialog(currentColumns: Int, currentRows: Int) {
        val labels = GRID_CHOICES.map { "${it.first} × ${it.second}" }
        val current = GRID_CHOICES.indexOf(currentColumns to currentRows).coerceAtLeast(0)
        showSingleChoiceDialog("Grid size", labels, current) { which ->
            val (columns, rows) = GRID_CHOICES[which]
            val appended = repo.setGridSize(columns, rows)
            if (appended) {
                Toast.makeText(this, "Some items did not fit and moved to new pages at the end", Toast.LENGTH_LONG).show()
            }
            refreshSettings()
        }
    }

    private fun showIconSizeDialog(currentDp: Int) {
        val labels = ICON_SIZE_CHOICES_DP.map { "$it dp" }
        val current = ICON_SIZE_CHOICES_DP.indexOf(currentDp).coerceAtLeast(0)
        showSingleChoiceDialog("Icon size", labels, current) { which ->
            repo.setIconSize(ICON_SIZE_CHOICES_DP[which])
            refreshSettings()
        }
    }

    private fun showFeedProviderDialog() {
        val selected = repo.state.settings.feedProvider
        val choices = FeedProviders.choices(this)
        val labels = choices.map { choice ->
            if (choice.installed) choice.label else "${choice.label} (not installed)"
        }.toTypedArray()
        val checked = choices.indexOfFirst { it.packageName == selected }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("Feed provider")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val choice = choices[which]
                if (choice.packageName != null && !choice.installed) {
                    Toast.makeText(this, "${choice.label} is not installed", Toast.LENGTH_SHORT).show()
                } else {
                    repo.setFeedProvider(choice.packageName)
                }
                dialog.dismiss()
                refreshSettings()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showThemeDialog(current: ThemeMode) {
        val modes = ThemeMode.entries
        val labels = listOf("System default", "Light", "Dark")
        showSingleChoiceDialog("Theme", labels, modes.indexOf(current)) { which ->
            val mode = modes[which]
            repo.setTheme(mode)
            LauncherApp.ThemeManager.apply(mode)
            refreshSettings()
        }
    }

    private fun isDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            return roleManager?.isRoleHeld(RoleManager.ROLE_HOME) == true
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val resolved = packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    private fun requestDefaultHome() {
        if (isDefaultHome()) {
            Toast.makeText(this, "Already your default home app", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            val intent = roleManager?.createRequestRoleIntent(RoleManager.ROLE_HOME)
            if (intent == null) {
                Toast.makeText(this, "Could not ask Android for the home role", Toast.LENGTH_SHORT).show()
                return
            }
            try {
                defaultHomeLauncher.launch(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Could not open the default home prompt", Toast.LENGTH_SHORT).show()
            }
        } else {
            try {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Could not open Home settings", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
