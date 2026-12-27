package org.gobovr.openhome

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.gobovr.openhome.apps.AppEntry
import org.gobovr.openhome.apps.AppLauncher
import org.gobovr.openhome.core.DockCandidate
import org.gobovr.openhome.core.GridLayoutHelper
import org.gobovr.openhome.core.SearchUrls
import org.gobovr.openhome.core.WidgetSizing
import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage
import org.gobovr.openhome.data.LauncherState
import org.gobovr.openhome.feed.DiscoverOverlayClient
import org.gobovr.openhome.feed.DiscoverPhase
import org.gobovr.openhome.feed.DiscoverProtocol
import org.gobovr.openhome.feed.FeedProviders
import org.gobovr.openhome.feed.FeedViewState
import org.gobovr.openhome.feed.buildFeedViewState
import org.gobovr.openhome.ui.FolderView
import org.gobovr.openhome.ui.HomePageView
import org.gobovr.openhome.ui.HomePagerAdapter
import org.gobovr.openhome.ui.ShortcutView
import org.gobovr.openhome.ui.Ui

class MainActivity : BaseActivity(), HomePageView.Listener, HomePagerAdapter.Callbacks {
    private lateinit var root: FrameLayout
    private lateinit var pager: ViewPager2
    private lateinit var bottomControls: LinearLayout
    private lateinit var pageIndicator: LinearLayout
    private lateinit var dock: LinearLayout
    private lateinit var searchPill: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var editToolbar: MaterialCardView
    private lateinit var editTitle: TextView
    private lateinit var editCustomizeButton: MaterialButton
    private lateinit var editMovePageButton: MaterialButton
    private lateinit var editRemoveButton: MaterialButton
    private lateinit var editDoneButton: MaterialButton

    private lateinit var adapter: HomePagerAdapter
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost

    private var apps: List<AppEntry> = emptyList()
    private var appsByKey: Map<String, AppEntry> = emptyMap()
    private val widgetViews = HashMap<Int, AppWidgetHostView>()

    private var selectedItem: HomeItem? = null
    private var selectedMinSpanX = 1
    private var selectedMinSpanY = 1
    private var currentHomePage = 0
    private var isRendering = false
    private var hasRendered = false
    private var defaultPromptShown = false
    private var pendingWidget: PendingWidget? = null
    private var pendingConfigureWidgetId: Int? = null
    private var iconPackRequested = false
    private var requestedIconPack: String? = null
    private var removeRepoListener: (() -> Unit)? = null
    private var receiverRegistered = false
    private val indicatorDots = ArrayList<View>()

    private lateinit var discoverClient: DiscoverOverlayClient
    private var discoverPhase: DiscoverPhase = DiscoverPhase.IDLE
    private var discoverDetail: String = ""
    private var discoverProgress = 0f
    private var discoverOverlayVisible = false
    private var discoverOverlayOpen = false
    private var activityStarted = false
    private var activeDiscoverProvider: String? = null
    private var activeProviderInstalled = false
    private var feedScrollActive = false
    private var feedSwipeAttempted = false
    private var ignoreFeedSwipeUntil = 0L
    private var pagerScrollState = ViewPager2.SCROLL_STATE_IDLE

    private data class PendingWidget(
        val widgetId: Int,
        val info: AppWidgetProviderInfo,
        val pageIndex: Int,
        val x: Int,
        val y: Int,
        val spanX: Int,
        val spanY: Int,
    )

    private val defaultHomeLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (isDefaultHome()) {
            Toast.makeText(this, "Now your default home app", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Home app not changed", Toast.LENGTH_SHORT).show()
        }
    }

    private val widgetBindLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = pendingWidget
        pendingWidget = null
        if (pending == null) return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            finishAddingWidget(pending)
        } else {
            runCatching { appWidgetHost.deleteAppWidgetId(pending.widgetId) }
        }
    }

    private val widgetConfigureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val widgetId = pendingConfigureWidgetId
        pendingConfigureWidgetId = null
        if (widgetId != null) {
            detachWidgetView(widgetId)
            renderAll()
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED,
                Intent.ACTION_PACKAGE_CHANGED,
                -> loadApps()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        applyInsets(root, handleIme = true)

        appWidgetManager = getSystemService(AppWidgetManager::class.java)
        appWidgetHost = createWidgetHost()
        runCatching { appWidgetHost.startListening() }
        cleanupOrphanWidgets()

        apps = catalog.cached
        appsByKey = apps.associateBy { it.key }

        adapter = HomePagerAdapter(this)
        pager.adapter = adapter
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (isRendering) return
                handlePageSelected(position)
            }

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                if (isRendering) return
                handlePageScrolled(position, positionOffset)
            }

            override fun onPageScrollStateChanged(state: Int) {
                if (isRendering) return
                handlePageScrollStateChanged(state)
            }
        })

        setupBottomControls()
        setupEditToolbar()
        setupSearchBar()

        discoverClient = DiscoverOverlayClient(this, object : DiscoverOverlayClient.Listener {
            override fun onPhaseChanged(phase: DiscoverPhase, detail: String) {
                handleDiscoverPhaseChange(phase, detail)
            }

            override fun onOverlayScrollChanged(progress: Float) {
                handleDiscoverScrollChanged(progress)
            }
        })

        currentHomePage = repo.currentPage.coerceIn(0, repo.state.pages.lastIndex)
        removeRepoListener = repo.addListener { renderAll() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (searchInput.hasFocus()) {
                    Ui.hideKeyboard(searchInput)
                    return
                }
                if (selectedItem != null) {
                    clearEditSelection()
                    return
                }
                if (discoverOverlayVisible && discoverPhase == DiscoverPhase.READY) {
                    discoverClient.closeOverlay()
                    return
                }
                val feedOffset = adapter.feedOffset
                if (adapter.feedEnabled && pager.currentItem == 0) {
                    pager.setCurrentItem(feedOffset, true)
                    return
                }
                if (pager.currentItem != feedOffset) {
                    pager.setCurrentItem(feedOffset, true)
                }
                // On the first home page with nothing selected, Back stays on the home screen.
            }
        })

        window.decorView.post { maybePromptDefaultHome() }
    }

    override fun onStart() {
        super.onStart()
        registerPackageReceiver()
        activityStarted = true
        syncDiscoverBinding()
        renderFeedUi()
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        if (::discoverClient.isInitialized) discoverClient.onResume()
    }

    override fun onPause() {
        if (::discoverClient.isInitialized) discoverClient.onPause()
        super.onPause()
    }

    override fun onStop() {
        activityStarted = false
        activeDiscoverProvider = null
        feedScrollActive = false
        feedSwipeAttempted = false
        ignoreFeedSwipeUntil = 0L
        discoverOverlayVisible = false
        discoverOverlayOpen = false
        discoverProgress = 0f
        discoverPhase = DiscoverPhase.IDLE
        discoverDetail = ""
        if (::discoverClient.isInitialized) discoverClient.onStop()
        unregisterPackageReceiver()
        super.onStop()
    }

    override fun onDestroy() {
        removeRepoListener?.invoke()
        removeRepoListener = null
        if (::discoverClient.isInitialized) discoverClient.destroy()
        adapter.destroy()
        runCatching { appWidgetHost.stopListening() }
        detachAllWidgetViews()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Pressing Home (or opening the launcher again) returns to the first home page.
        clearEditSelection()
        Ui.hideKeyboard(searchInput)
        repo.setCurrentPage(0)
        currentHomePage = 0
        if (discoverOverlayVisible && ::discoverClient.isInitialized) discoverClient.closeOverlay()
        discoverOverlayVisible = false
        discoverOverlayOpen = false
        discoverProgress = 0f
        feedScrollActive = false
        feedSwipeAttempted = false
        ignoreFeedSwipeUntil = 0L
        val target = adapter.feedOffset
        isRendering = true
        if (pager.currentItem != target) pager.setCurrentItem(target, false)
        pagerScrollState = ViewPager2.SCROLL_STATE_IDLE
        isRendering = false
        adapter.setFeedVisible(false)
        updateBottomChrome()
        updateIndicatorActive(0)
    }

    // ---------------------------------------------------------------- setup

    private fun bindViews() {
        root = findViewById(R.id.root)
        pager = findViewById(R.id.pager)
        bottomControls = findViewById(R.id.bottomControls)
        pageIndicator = findViewById(R.id.pageIndicator)
        dock = findViewById(R.id.dock)
        searchPill = findViewById(R.id.searchPill)
        searchInput = findViewById(R.id.searchInput)
        editToolbar = findViewById(R.id.editToolbar)
        editTitle = findViewById(R.id.editTitle)
        editCustomizeButton = findViewById(R.id.editCustomizeButton)
        editMovePageButton = findViewById(R.id.editMovePageButton)
        editRemoveButton = findViewById(R.id.editRemoveButton)
        editDoneButton = findViewById(R.id.editDoneButton)
    }

    private fun createWidgetHost(): AppWidgetHost = object : AppWidgetHost(this@MainActivity, APP_WIDGET_HOST_ID) {
        override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo) {
            super.onProviderChanged(appWidgetId, appWidget)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                detachWidgetView(appWidgetId)
                renderAll()
            }
        }

        override fun onProvidersChanged() {
            super.onProvidersChanged()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                detachAllWidgetViews()
                renderAll()
            }
        }
    }

    private fun setupBottomControls() {
        bottomControls.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val height = bottom - top
            if (height != oldBottom - oldTop) {
                adapter.setBottomInset(if (height > 0) height + Ui.dp(this, 4) else Ui.dp(this, 4))
            }
        }
    }

    private fun setupEditToolbar() {
        editCustomizeButton.setOnClickListener {
            val item = selectedItem ?: return@setOnClickListener
            val widgetId = item.appWidgetId ?: return@setOnClickListener
            launchWidgetConfigure(widgetId)
        }
        editMovePageButton.setOnClickListener { showMovePageDialog() }
        editRemoveButton.setOnClickListener { removeSelectedItem() }
        editDoneButton.setOnClickListener { clearEditSelection() }
    }

    private fun setupSearchBar() {
        searchPill.setOnClickListener {
            searchInput.requestFocus()
            Ui.showKeyboard(searchInput)
        }
        searchInput.setOnClickListener {
            searchInput.requestFocus()
            Ui.showKeyboard(searchInput)
        }
        searchInput.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                performSearch()
                true
            } else {
                false
            }
        }
    }

    private fun registerPackageReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private fun unregisterPackageReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(packageReceiver) }
        receiverRegistered = false
    }

    // ---------------------------------------------------------------- state rendering

    private fun renderAll() {
        if (!::adapter.isInitialized) return
        val state = repo.state
        val settings = state.settings
        currentHomePage = repo.currentPage.coerceIn(0, state.pages.lastIndex)
        if (activityStarted) syncDiscoverBinding()

        if (selectedItem != null && repo.findItem(selectedItem!!.id) == null) {
            selectedItem = null
            editToolbar.visibility = View.GONE
            adapter.updateSelection(null, 1, 1)
        }

        // On the very first render the pager has no pages yet, so index 0 is not the feed.
        // It must land on the first home page. Later index 0 means the feed only while the
        // feed adapter page is enabled and actually showing.
        val onFeed = hasRendered && settings.showFeed && adapter.feedEnabled && pager.currentItem == 0
        pageIndicator.visibility = if (settings.showPageIndicator) View.VISIBLE else View.GONE
        dock.visibility = if (settings.showDock) View.VISIBLE else View.GONE
        searchPill.visibility = if (settings.showSearchBar) View.VISIBLE else View.GONE

        renderDock(state)
        buildPageIndicator(state.pages.size, currentHomePage)

        val feedOffset = if (settings.showFeed) 1 else 0
        val target = if (onFeed) 0 else currentHomePage + feedOffset
        val feedState = buildCurrentFeedState(visible = onFeed)
        isRendering = true
        adapter.setBottomInset(bottomInsetPx())
        adapter.setFeedState(feedState)
        adapter.submit(
            newPages = state.pages,
            newShowFeed = settings.showFeed,
            newSelectedItemId = selectedItem?.id,
            newMinSpanX = selectedMinSpanX,
            newMinSpanY = selectedMinSpanY,
            isFeedVisible = onFeed,
        )
        if (pager.currentItem != target) pager.setCurrentItem(target, false)
        pagerScrollState = ViewPager2.SCROLL_STATE_IDLE
        hasRendered = true
        isRendering = false
        adapter.setFeedVisible(onFeed)
        updateBottomChrome()

        if (iconPackRequested && requestedIconPack != settings.iconPackPackage) {
            loadApps()
        }
    }

    private fun bottomInsetPx(): Int = Ui.dp(this, 4) + (if (bottomControls.height > 0) bottomControls.height else 0)

    private fun renderDock(state: LauncherState) {
        dock.removeAllViews()
        val labelColor = ContextCompat.getColor(this, R.color.dockLabel)
        val iconTint = Ui.colorOnSurface(this)
        val dockIconSize = Ui.dp(this, (state.settings.iconSizeDp - 4).coerceAtLeast(36))

        val drawerShortcut = ShortcutView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            bind(
                icon = ContextCompat.getDrawable(this@MainActivity, R.drawable.ic_grid),
                label = "Apps",
                iconSizePx = Ui.dp(this@MainActivity, 44),
                labelColor = labelColor,
                shadow = false,
                iconTint = iconTint,
            )
            isClickable = true
            isFocusable = true
            contentDescription = "Open the app drawer"
            setOnClickListener { openDrawer() }
        }
        dock.addView(drawerShortcut)

        for (key in state.dock) {
            val app = appsByKey[key]
            val shortcut = ShortcutView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                bind(
                    icon = app?.icon,
                    label = app?.label ?: "Not installed",
                    iconSizePx = dockIconSize,
                    labelColor = labelColor,
                    shadow = false,
                )
                isClickable = true
                isFocusable = true
                contentDescription = app?.label ?: "Not installed"
                setOnClickListener {
                    if (app != null) {
                        if (!AppLauncher.launch(this@MainActivity, key)) {
                            Toast.makeText(this@MainActivity, "${app.label} is not available", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(this@MainActivity, "This app is not installed", Toast.LENGTH_SHORT).show()
                    }
                }
                setOnLongClickListener {
                    showDockAppMenu(key, app)
                    true
                }
            }
            dock.addView(shortcut)
        }
    }

    private fun buildPageIndicator(pageCount: Int, activeIndex: Int) {
        indicatorDots.clear()
        pageIndicator.removeAllViews()
        for (i in 0 until pageCount) {
            val dot = View(this)
            dot.layoutParams = dotLayoutParams(i == activeIndex)
            dot.background = dotDrawable(i == activeIndex)
            dot.elevation = Ui.dp(this, 2).toFloat()
            pageIndicator.addView(dot)
            indicatorDots += dot
        }
    }

    private fun updateIndicatorActive(activeIndex: Int) {
        indicatorDots.forEachIndexed { index, dot ->
            dot.layoutParams = dotLayoutParams(index == activeIndex)
            dot.background = dotDrawable(index == activeIndex)
        }
    }

    private fun dotLayoutParams(active: Boolean): LinearLayout.LayoutParams {
        val size = Ui.dp(this, if (active) 8 else 6)
        return LinearLayout.LayoutParams(size, size).apply {
            gravity = Gravity.CENTER
            marginStart = Ui.dp(this@MainActivity, 3)
            marginEnd = Ui.dp(this@MainActivity, 3)
        }
    }

    private fun dotDrawable(active: Boolean): Drawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(if (active) Color.WHITE else 0x80FFFFFF.toInt())
        if (!active) setStroke(Ui.dp(this@MainActivity, 1).coerceAtLeast(1), 0x33000000)
    }

    private fun handlePageSelected(position: Int) {
        clearEditSelection()
        val feedOffset = adapter.feedOffset
        val isFeed = adapter.feedEnabled && position == 0
        adapter.setFeedVisible(isFeed)
        updateBottomChrome()
        if (isFeed) {
            Ui.hideKeyboard(searchInput)
        } else {
            val homeIndex = (position - feedOffset).coerceIn(0, repo.state.pages.lastIndex)
            currentHomePage = homeIndex
            repo.setCurrentPage(homeIndex)
            updateIndicatorActive(homeIndex)
        }
    }

    // ---------------------------------------------------------------- Discover overlay

    /** Drives the Discover overlay while the user swipes from the first home page to the feed. */
    private fun handlePageScrolled(position: Int, positionOffset: Float) {
        if (!adapter.feedEnabled || adapter.feedOffset != 1) return
        if (discoverPhase != DiscoverPhase.READY) return
        if (pager.currentItem != 1 || position != 0) return
        if (discoverOverlayOpen) return
        // After the overlay closes, a leftover swipe must not bounce the pager back to the feed.
        if (SystemClock.uptimeMillis() < ignoreFeedSwipeUntil) return
        val progress = (1f - positionOffset).coerceIn(0f, 1f)
        if (!feedScrollActive) {
            if (progress <= 0.001f) return
            feedScrollActive = true
            feedSwipeAttempted = true
            discoverClient.startScroll()
        }
        discoverClient.scrollTo(progress)
    }

    private fun handlePageScrollStateChanged(state: Int) {
        pagerScrollState = state
        if (state != ViewPager2.SCROLL_STATE_IDLE) return
        if (feedScrollActive) {
            feedScrollActive = false
            discoverClient.endScroll()
        }
        val atFeedPage = adapter.feedEnabled && pager.currentItem == 0
        if (atFeedPage) {
            // Settled on the feed page: open Discover when connected, otherwise keep the card.
            if (discoverPhase == DiscoverPhase.READY) {
                openDiscoverOverlayOnFeedPage()
            }
        } else {
            val wasAttempting = feedSwipeAttempted || discoverOverlayVisible
            feedSwipeAttempted = false
            if (wasAttempting && discoverPhase == DiscoverPhase.READY && !discoverOverlayOpen) {
                // The user dragged towards the feed and let go back on the home screen.
                discoverClient.closeOverlay()
                ignoreFeedSwipeUntil = SystemClock.uptimeMillis() + SWIPE_SETTLE_MS
            }
        }
        if (hasRendered) {
            val feedVisibleNow = adapter.feedEnabled && pager.currentItem == 0
            adapter.setFeedState(buildCurrentFeedState(visible = feedVisibleNow))
            updateBottomChrome()
        }
    }

    /**
     * Opens the overlay when the pager sits on the feed page and the provider is connected, then
     * parks the pager on the first home page underneath. Runs when the provider becomes READY and
     * when a swipe settles on the feed page, so the host page never stays visible on its own.
     */
    private fun openDiscoverOverlayOnFeedPage() {
        if (!hasRendered || discoverPhase != DiscoverPhase.READY) return
        if (!adapter.feedEnabled || pager.currentItem != 0 || pagerScrollState != ViewPager2.SCROLL_STATE_IDLE) return
        if (SystemClock.uptimeMillis() < ignoreFeedSwipeUntil) {
            // A closed overlay's swipe leaked onto the pager: return home without reopening.
            snapHomeUnderOverlay()
            return
        }
        feedSwipeAttempted = true
        if (!discoverOverlayOpen) {
            discoverClient.startScroll()
            discoverClient.scrollTo(1f)
            discoverClient.endScroll()
        }
        snapHomeUnderOverlay()
    }

    /**
     * Park the pager on the first home page under the provider's overlay window. Closing the
     * overlay then reveals the home screen instead of the feed host page. No repository notify
     * here: a page rebuild would rebind the whole pager during the swipe.
     */
    private fun snapHomeUnderOverlay() {
        val target = adapter.feedOffset
        if (pager.currentItem == target) return
        isRendering = true
        pager.setCurrentItem(target, false)
        isRendering = false
        currentHomePage = 0
        if (indicatorDots.isNotEmpty()) updateIndicatorActive(0)
        adapter.setFeedVisible(false)
        updateBottomChrome()
    }

    private fun syncDiscoverBinding() {
        if (!::discoverClient.isInitialized) return
        val settings = repo.state.settings
        val candidate = settings.feedProvider?.takeIf { it.isNotBlank() }
        activeProviderInstalled = candidate != null && FeedProviders.isInstalled(this, candidate)
        val desired = candidate?.takeIf { activityStarted && settings.showFeed && activeProviderInstalled }
        if (desired != activeDiscoverProvider) {
            activeDiscoverProvider = desired
            discoverProgress = 0f
            discoverOverlayVisible = false
            discoverOverlayOpen = false
            feedScrollActive = false
            feedSwipeAttempted = false
            discoverClient.onStart(desired)
            if (desired == null) {
                discoverPhase = DiscoverPhase.IDLE
                discoverDetail = ""
            }
        }
    }

    private fun handleDiscoverPhaseChange(phase: DiscoverPhase, detail: String) {
        discoverPhase = phase
        discoverDetail = detail
        if (phase == DiscoverPhase.FAILED) {
            discoverProgress = 0f
            discoverOverlayVisible = false
            discoverOverlayOpen = false
            feedScrollActive = false
            feedSwipeAttempted = false
            ignoreFeedSwipeUntil = 0L
        }
        if (phase == DiscoverPhase.READY) openDiscoverOverlayOnFeedPage()
        renderFeedUi()
    }

    /** Progress reported by the provider while it opens or closes its own overlay window. */
    private fun handleDiscoverScrollChanged(progress: Float) {
        if (discoverPhase != DiscoverPhase.READY) return
        val value = progress.coerceIn(0f, 1f)
        val wasVisible = discoverOverlayVisible
        discoverProgress = value
        val visible = value > 0.01f
        discoverOverlayVisible = visible
        discoverOverlayOpen = value >= 0.99f
        if (visible) {
            feedSwipeAttempted = true
            if (pagerScrollState == ViewPager2.SCROLL_STATE_IDLE && adapter.feedEnabled && pager.currentItem == 0) {
                snapHomeUnderOverlay()
            }
        } else if (wasVisible) {
            // The provider closed its overlay window. Clear the swipe state and return home so
            // the host feed page is never left visible on its own.
            discoverOverlayOpen = false
            feedSwipeAttempted = false
            ignoreFeedSwipeUntil = SystemClock.uptimeMillis() + SWIPE_SETTLE_MS
            if (pagerScrollState == ViewPager2.SCROLL_STATE_IDLE && adapter.feedEnabled && pager.currentItem == 0) {
                snapHomeUnderOverlay()
            }
        }
        if (hasRendered) {
            val feedVisibleNow = adapter.feedEnabled && pager.currentItem == 0
            adapter.setFeedState(buildCurrentFeedState(visible = feedVisibleNow))
            updateBottomChrome()
        }
    }

    private fun renderFeedUi() {
        if (!hasRendered || !::adapter.isInitialized) return
        val visible = adapter.feedEnabled && pager.currentItem == 0
        adapter.setFeedState(buildCurrentFeedState(visible = visible))
        updateBottomChrome()
    }

    private fun buildCurrentFeedState(visible: Boolean): FeedViewState {
        val settings = repo.state.settings
        val providerPackage = settings.feedProvider?.takeIf { it.isNotBlank() }
        val label = providerPackage?.let { FeedProviders.labelFor(this, it) }.orEmpty()
        return buildFeedViewState(
            showFeed = settings.showFeed,
            providerPackage = providerPackage,
            providerLabel = label,
            providerInstalled = providerPackage != null && activeProviderInstalled,
            discoverPhase = discoverPhase,
            discoverDetail = discoverDetail,
            webFallback = settings.feedWebFallback,
            visible = visible,
        )
    }

    private fun updateBottomChrome() {
        val feedPage = hasRendered && adapter.feedEnabled && pager.currentItem == 0
        val hide = feedPage || (discoverOverlayVisible && discoverPhase == DiscoverPhase.READY)
        bottomControls.visibility = if (hide) View.INVISIBLE else View.VISIBLE
    }

    private fun loadApps() {
        val iconPack = repo.state.settings.iconPackPackage
        iconPackRequested = true
        requestedIconPack = iconPack
        catalog.load(iconPack) { loaded ->
            if (isFinishing || isDestroyed) return@load
            apps = loaded
            appsByKey = loaded.associateBy { it.key }
            var seeded = false
            if (loaded.isNotEmpty()) {
                seeded = repo.seedDockIfNeeded(loaded.map { DockCandidate(it.key, it.packageName, it.label) })
            }
            if (seeded) {
                Toast.makeText(this, "Long-press the home screen to add apps and widgets", Toast.LENGTH_LONG).show()
            } else {
                renderAll()
            }
        }
    }

    // ---------------------------------------------------------------- HomePagerAdapter callbacks

    override fun onFeedSettingsRequested() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    override fun onFeedRelayRequested() {
        Ui.openUrl(this, DiscoverProtocol.DISCOVER_RELAY_URL)
    }

    override fun onFeedRetryRequested() {
        val pkg = repo.state.settings.feedProvider?.takeIf { it.isNotBlank() } ?: return
        if (!FeedProviders.isInstalled(this, pkg)) {
            activeProviderInstalled = false
            renderFeedUi()
            return
        }
        activeProviderInstalled = true
        activeDiscoverProvider = pkg
        discoverProgress = 0f
        discoverOverlayVisible = false
        discoverOverlayOpen = false
        feedScrollActive = false
        feedSwipeAttempted = false
        discoverPhase = DiscoverPhase.CONNECTING
        discoverDetail = ""
        discoverClient.reconnect(pkg)
        renderFeedUi()
    }

    override fun bindHomePage(
        view: HomePageView,
        pageIndex: Int,
        page: HomePage,
        selectedItemId: String?,
        selectedMinSpanX: Int,
        selectedMinSpanY: Int,
    ) {
        view.pageIndex = pageIndex
        view.columns = repo.state.settings.gridColumns
        view.rows = repo.state.settings.gridRows
        view.iconSizePx = Ui.dp(this, repo.state.settings.iconSizeDp)
        view.listener = this
        view.contentFactory = { item -> createItemContent(item) }
        view.bindItems(page.items, selectedItemId, selectedMinSpanX, selectedMinSpanY)
    }

    private fun createItemContent(item: HomeItem): View? {
        if (item.type == org.gobovr.openhome.data.ItemType.APP) {
            val app = item.componentKey?.let { appsByKey[it] }
            val label = app?.label ?: item.label ?: "Not installed"
            return ShortcutView(this).apply {
                bind(
                    icon = app?.icon,
                    label = label,
                    iconSizePx = Ui.dp(this@MainActivity, repo.state.settings.iconSizeDp),
                    labelColor = ContextCompat.getColor(this@MainActivity, R.color.homeLabel),
                    shadow = true,
                )
            }
        }
        if (item.isFolder) {
            val folderApps = item.folderApps.mapNotNull { appsByKey[it] }
            return FolderView(this).apply {
                bind(
                    apps = folderApps,
                    label = item.label ?: "Folder",
                    iconSizePx = Ui.dp(this@MainActivity, repo.state.settings.iconSizeDp),
                    labelColor = ContextCompat.getColor(this@MainActivity, R.color.homeLabel),
                    shadow = true,
                )
            }
        }
        return getOrCreateWidgetView(item) ?: TextView(this).apply {
            text = "Widget not available"
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(Ui.colorOnSurfaceVariant(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6), Ui.dp(this@MainActivity, 6))
        }
    }

    // ---------------------------------------------------------------- HomePageView listener

    override fun onItemClick(item: HomeItem) {
        if (item.isFolder) {
            showFolder(item)
            return
        }
        val key = item.componentKey ?: return
        if (!AppLauncher.launch(this, key)) {
            val label = appsByKey[key]?.label ?: item.label ?: "This app"
            Toast.makeText(this, "$label is not installed", Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens the folder contents in a sheet. Missing apps stay listed but do nothing on tap. */
    private fun showFolder(item: HomeItem) {
        val sheet = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 24))
        }
        container.addView(TextView(this).apply {
            text = item.label ?: "Folder"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Ui.colorOnSurface(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 12))
        })
        if (item.folderApps.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "This folder is empty"
                textSize = 15f
                setTextColor(Ui.colorOnSurfaceVariant(this@MainActivity))
                setPadding(Ui.dp(this@MainActivity, 4), 0, 0, Ui.dp(this@MainActivity, 8))
            })
        } else {
            val grid = android.widget.GridLayout(this).apply { columnCount = 4 }
            val cellWidth = ((resources.displayMetrics.widthPixels - Ui.dp(this@MainActivity, 56)) / 4).coerceAtLeast(Ui.dp(this@MainActivity, 64))
            for (key in item.folderApps) {
                val app = appsByKey[key]
                val cell = ShortcutView(this).apply {
                    bind(
                        icon = app?.icon,
                        label = app?.label ?: "Not installed",
                        iconSizePx = Ui.dp(this@MainActivity, 44),
                        labelColor = if (app != null) Ui.colorOnSurface(this@MainActivity) else Ui.colorOnSurfaceVariant(this@MainActivity),
                        shadow = false,
                    )
                    isClickable = true
                    background = Ui.rippleDrawable(this@MainActivity, android.R.attr.selectableItemBackgroundBorderless)
                    contentDescription = app?.label ?: "Not installed"
                    setOnClickListener {
                        if (app == null) {
                            Toast.makeText(this@MainActivity, "This app is not installed", Toast.LENGTH_SHORT).show()
                        } else {
                            if (!AppLauncher.launch(this@MainActivity, key)) {
                                Toast.makeText(this@MainActivity, "${app.label} is not installed", Toast.LENGTH_SHORT).show()
                            }
                            sheet.dismiss()
                        }
                    }
                }
                val params = android.widget.GridLayout.LayoutParams().apply {
                    width = cellWidth
                    height = LinearLayout.LayoutParams.WRAP_CONTENT
                }
                grid.addView(cell, params)
            }
            container.addView(grid)
        }
        sheet.setContentView(container)
        sheet.show()
    }

    override fun onItemLongPress(item: HomeItem) {
        selectedItem = item
        selectedMinSpanX = 1
        selectedMinSpanY = 1
        if (item.isWidget) {
            val spans = widgetMinimumSpans(item)
            selectedMinSpanX = spans.first
            selectedMinSpanY = spans.second
        }
        adapter.updateSelection(item.id, selectedMinSpanX, selectedMinSpanY)
        adapter.updateSelectedMinSpans(selectedMinSpanX, selectedMinSpanY)
        showEditToolbar(item)
    }

    override fun onEmptyLongPress() {
        showHomeMenu()
    }

    override fun onSwipeUp() {
        if (discoverOverlayVisible && discoverPhase == DiscoverPhase.READY) return
        if (selectedItem != null) return
        openDrawer()
    }

    override fun onItemPlaced(itemId: String, x: Int, y: Int, spanX: Int, spanY: Int) {
        if (!repo.updateItemPlacement(itemId, x, y, spanX, spanY)) {
            Toast.makeText(this, "That spot is taken", Toast.LENGTH_SHORT).show()
            // The repository did not change, so put the page back to its saved state.
            renderAll()
            adapter.updateSelection(selectedItem?.id, selectedMinSpanX, selectedMinSpanY)
        }
    }

    override fun onSelectionCleared() {
        selectedItem = null
        editToolbar.visibility = View.GONE
        adapter.updateSelection(null, 1, 1)
        adapter.clearSelectionOnPages()
    }

    private fun showEditToolbar(item: HomeItem) {
        val label = item.label ?: item.componentKey?.let { appsByKey[it]?.label } ?: when {
            item.isWidget -> "Widget"
            item.isFolder -> "Folder"
            else -> "App"
        }
        editTitle.text = label
        val info = item.appWidgetId?.let { id -> runCatching { appWidgetManager.getAppWidgetInfo(id) }.getOrNull() }
        editCustomizeButton.visibility = if (item.isWidget && info?.configure != null) View.VISIBLE else View.GONE
        editMovePageButton.visibility = if (!item.isWidget && repo.state.pages.size > 1) View.VISIBLE else View.GONE
        editRemoveButton.visibility = View.VISIBLE
        editToolbar.visibility = View.VISIBLE
    }

    private fun clearEditSelection() {
        val had = selectedItem != null || adapter.selectedItemId != null
        selectedItem = null
        editToolbar.visibility = View.GONE
        adapter.updateSelection(null, 1, 1)
        adapter.clearSelectionOnPages()
        if (!had) return
    }

    private fun removeSelectedItem() {
        val item = selectedItem ?: return
        val removed = repo.removeItem(item.id)
        if (removed == null) {
            clearEditSelection()
            return
        }
        if (removed.isWidget) removed.appWidgetId?.let { releaseWidget(it) }
        clearEditSelection()
        Toast.makeText(this, if (removed.isWidget) "Widget removed" else "Removed from home", Toast.LENGTH_SHORT).show()
    }

    private fun showMovePageDialog() {
        val item = selectedItem ?: return
        val pages = repo.state.pages
        if (pages.size <= 1) {
            Toast.makeText(this, "Add an empty page first", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = pages.mapIndexed { index, page ->
            val empty = if (page.items.isEmpty()) " (empty)" else ""
            val current = if (index == currentHomePage) " (current)" else ""
            "Page ${index + 1}$empty$current"
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Move to page")
            .setItems(labels) { _, which ->
                if (which == currentHomePage) {
                    clearEditSelection()
                    return@setItems
                }
                if (repo.moveItemToPage(item.id, which)) {
                    val target = which + adapter.feedOffset
                    if (pager.currentItem != target) {
                        pager.setCurrentItem(target, true)
                    } else {
                        currentHomePage = which
                        repo.setCurrentPage(which)
                        clearEditSelection()
                    }
                } else {
                    Toast.makeText(this, "No room on page ${which + 1}", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    // ---------------------------------------------------------------- home menu and pages

    private fun showHomeMenu() {
        val state = repo.state
        val pageIndex = currentHomePage.coerceIn(0, state.pages.lastIndex)
        val actions = ArrayList<Pair<String, () -> Unit>>()
        actions += "Add empty page" to {
            // addEmptyPage() switches the repository's current page before it notifies, so
            // renderAll() moves the pager to the new (empty) page.
            repo.addEmptyPage()
            Toast.makeText(this, "Empty page added", Toast.LENGTH_SHORT).show()
        }
        actions += "Add widget" to { showWidgetPicker() }
        if (state.pages.size > 1) {
            actions += "Remove this page" to { confirmRemovePage(pageIndex) }
        }
        actions += "Wallpaper & style" to { openWallpaperPicker() }
        actions += "Launcher settings" to { startActivity(Intent(this, SettingsActivity::class.java)) }
        MaterialAlertDialogBuilder(this)
            .setTitle("Home screen")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun confirmRemovePage(pageIndex: Int) {
        val page = repo.state.pages.getOrNull(pageIndex) ?: return
        if (page.items.isEmpty()) {
            removePage(pageIndex)
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Remove page ${pageIndex + 1}?")
            .setMessage("This removes the page and its ${page.items.size} item${if (page.items.size == 1) "" else "s"}.")
            .setPositiveButton("Remove") { _, _ -> removePage(pageIndex) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removePage(pageIndex: Int) {
        val removedWidgetIds = repo.removePage(pageIndex)
        if (removedWidgetIds.isEmpty() && repo.state.pages.size <= 1) {
            Toast.makeText(this, "Keep at least one home page", Toast.LENGTH_SHORT).show()
            return
        }
        for (id in removedWidgetIds) releaseWidget(id)
        Toast.makeText(this, "Page removed", Toast.LENGTH_SHORT).show()
    }

    private fun openWallpaperPicker() {
        val intent = Intent(Intent.ACTION_SET_WALLPAPER)
        try {
            startActivity(Intent.createChooser(intent, "Wallpaper & style"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No wallpaper picker found", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------- dock, drawer, search

    private fun openDrawer() {
        Ui.hideKeyboard(searchInput)
        startActivity(Intent(this, DrawerActivity::class.java))
    }

    private fun showDockAppMenu(key: String, app: AppEntry?) {
        val actions = ArrayList<Pair<String, () -> Unit>>()
        if (app != null) {
            actions += "Open" to {
                if (!AppLauncher.launch(this, key)) Toast.makeText(this, "App not available", Toast.LENGTH_SHORT).show()
            }
        }
        actions += "Remove from dock" to {
            repo.removeDockApp(key)
        }
        if (app != null) {
            actions += "App info" to { Ui.openAppInfo(this, app.packageName) }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(app?.label ?: "Dock shortcut")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun performSearch() {
        val url = SearchUrls.duckDuckGoUrl(searchInput.text?.toString().orEmpty())
        if (url == null) {
            Toast.makeText(this, "Type something to search", Toast.LENGTH_SHORT).show()
            return
        }
        if (Ui.openUrl(this, url)) {
            Ui.hideKeyboard(searchInput)
        }
    }

    // ---------------------------------------------------------------- widgets

    private fun getOrCreateWidgetView(item: HomeItem): View? {
        val widgetId = item.appWidgetId ?: return null
        val cached = widgetViews[widgetId]
        if (cached != null) {
            (cached.parent as? ViewGroup)?.removeView(cached)
            return cached
        }
        val info = runCatching { appWidgetManager.getAppWidgetInfo(widgetId) }.getOrNull() ?: return null
        val view = runCatching { appWidgetHost.createView(this, widgetId, info) }.getOrNull() ?: return null
        widgetViews[widgetId] = view
        return view
    }

    private fun detachWidgetView(widgetId: Int) {
        val view = widgetViews.remove(widgetId) ?: return
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun detachAllWidgetViews() {
        for (view in widgetViews.values) {
            (view.parent as? ViewGroup)?.removeView(view)
        }
        widgetViews.clear()
    }

    private fun releaseWidget(widgetId: Int) {
        detachWidgetView(widgetId)
        runCatching { appWidgetHost.deleteAppWidgetId(widgetId) }
    }

    private fun cleanupOrphanWidgets() {
        val known = repo.state.allWidgetIds()
        val hostIds = runCatching { appWidgetHost.appWidgetIds }.getOrNull() ?: return
        for (id in hostIds.toList()) {
            if (id !in known) runCatching { appWidgetHost.deleteAppWidgetId(id) }
        }
    }

    private fun showWidgetPicker() {
        val providers = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
            .sortedBy { runCatching { it.loadLabel(packageManager).toString().lowercase() }.getOrDefault("") }

        val sheet = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 20), Ui.dp(this@MainActivity, 24))
        }
        container.addView(TextView(this).apply {
            text = "Add widget"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Ui.colorOnSurface(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 8), 0, Ui.dp(this@MainActivity, 8))
        })
        val subtitle = TextView(this).apply {
            text = "Pick a widget for page ${currentHomePage + 1}. Long-press a widget on the page to move, resize, customise or remove it."
            textSize = 13f
            setTextColor(Ui.colorOnSurfaceVariant(this@MainActivity))
            setPadding(Ui.dp(this@MainActivity, 4), 0, Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 8))
        }
        container.addView(subtitle)

        if (providers.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "No widgets are available on this device."
                textSize = 15f
                setTextColor(Ui.colorOnSurfaceVariant(this@MainActivity))
                setPadding(Ui.dp(this@MainActivity, 4), Ui.dp(this@MainActivity, 16), 0, Ui.dp(this@MainActivity, 16))
            })
        } else {
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            for (info in providers) {
                val label = runCatching { info.loadLabel(packageManager).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Widget"
                val iconView = AppCompatImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 36), Ui.dp(this@MainActivity, 36))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(runCatching { info.loadIcon(this@MainActivity, resources.displayMetrics.densityDpi) }.getOrNull())
                }
                val row = Ui.row(this, label, info.provider.packageName, onClick = {
                    sheet.dismiss()
                    addWidget(info)
                }, trailing = iconView)
                list.addView(row.root, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            container.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val scroll = ScrollView(this).apply { addView(container) }
        sheet.setContentView(scroll)
        sheet.show()
    }

    private fun currentCellSizeDp(): Pair<Float, Float> {
        val density = resources.displayMetrics.density.coerceAtLeast(0.1f)
        val cols = repo.state.settings.gridColumns
        val rows = repo.state.settings.gridRows
        val pad = Ui.dp(this, 8)
        val pagerWidth = if (pager.width > 0) pager.width else resources.displayMetrics.widthPixels
        val pagerHeight = if (pager.height > 0) pager.height else (resources.displayMetrics.heightPixels * 0.65f).toInt()
        val cellWidthPx = (pagerWidth - 2 * pad).coerceAtLeast(1).toFloat() / cols
        val cellHeightPx = (pagerHeight - bottomInsetPx() - 2 * pad).coerceAtLeast(1).toFloat() / rows
        return (cellWidthPx / density) to (cellHeightPx / density)
    }

    private fun widgetMinimumSpans(item: HomeItem): Pair<Int, Int> {
        val widgetId = item.appWidgetId ?: return 1 to 1
        val info = runCatching { appWidgetManager.getAppWidgetInfo(widgetId) }.getOrNull() ?: return 1 to 1
        val (cw, ch) = currentCellSizeDp()
        return WidgetSizing.minimumSpan(
            info.minResizeWidth,
            info.minResizeHeight,
            cw,
            ch,
            repo.state.settings.gridColumns,
            repo.state.settings.gridRows,
        )
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        val pageIndex = currentHomePage
        val state = repo.state
        val page = state.pages.getOrNull(pageIndex) ?: return
        val cols = state.settings.gridColumns
        val rows = state.settings.gridRows
        val (cellWidthDp, cellHeightDp) = currentCellSizeDp()
        val (spanX, spanY) = WidgetSizing.initialSpan(info.minWidth, info.minHeight, cellWidthDp, cellHeightDp, cols, rows)
        val rect = GridLayoutHelper.findFreeRect(GridLayoutHelper.occupiedRects(page.items), spanX, spanY, cols, rows)
        if (rect == null) {
            Toast.makeText(this, "No room on this page for that widget. Add an empty page first.", Toast.LENGTH_LONG).show()
            return
        }

        val widgetId = try {
            appWidgetHost.allocateAppWidgetId()
        } catch (_: Exception) {
            Toast.makeText(this, "Could not allocate a widget id", Toast.LENGTH_SHORT).show()
            return
        }
        val allowed = runCatching { appWidgetManager.bindAppWidgetIdIfAllowed(widgetId, info.provider) }.getOrDefault(false)
        val pending = PendingWidget(widgetId, info, pageIndex, rect.x, rect.y, spanX, spanY)
        if (allowed) {
            finishAddingWidget(pending)
            return
        }

        pendingWidget = pending
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        }
        try {
            widgetBindLauncher.launch(intent)
        } catch (_: Exception) {
            pendingWidget = null
            runCatching { appWidgetHost.deleteAppWidgetId(widgetId) }
            Toast.makeText(this, "Android could not open the widget permission screen", Toast.LENGTH_SHORT).show()
        }
    }

    private fun finishAddingWidget(pending: PendingWidget) {
        val label = runCatching { pending.info.loadLabel(packageManager).toString() }.getOrNull()
        val added = repo.addWidget(
            pageIndex = pending.pageIndex,
            appWidgetId = pending.widgetId,
            label = label,
            x = pending.x,
            y = pending.y,
            spanX = pending.spanX,
            spanY = pending.spanY,
        )
        if (!added) {
            runCatching { appWidgetHost.deleteAppWidgetId(pending.widgetId) }
            Toast.makeText(this, "No room on this page for that widget", Toast.LENGTH_SHORT).show()
            return
        }
        if (pending.info.configure != null) {
            launchWidgetConfigure(pending.widgetId)
        }
    }

    private fun launchWidgetConfigure(widgetId: Int) {
        val info = runCatching { appWidgetManager.getAppWidgetInfo(widgetId) }.getOrNull()
        val configure = info?.configure
        if (configure == null) {
            Toast.makeText(this, "This widget has no settings", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = configure
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        pendingConfigureWidgetId = widgetId
        try {
            widgetConfigureLauncher.launch(intent)
        } catch (_: Exception) {
            pendingConfigureWidgetId = null
            Toast.makeText(this, "Could not open the widget settings", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------- default home

    private fun isDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            return roleManager?.isRoleHeld(RoleManager.ROLE_HOME) == true
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val resolved = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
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
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "Could not open Home settings", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun maybePromptDefaultHome() {
        if (defaultPromptShown) return
        defaultPromptShown = true
        if (!repo.state.settings.promptDefaultHome || isDefaultHome()) return
        MaterialAlertDialogBuilder(this)
            .setTitle("Set ${BuildConfig.APP_LABEL} as default home?")
            .setMessage("Android will open this launcher when you press Home. You can change this later in Android settings.")
            .setPositiveButton("Set default") { _, _ -> requestDefaultHome() }
            .setNegativeButton("Not now", null)
            .show()
    }

    companion object {
        const val APP_WIDGET_HOST_ID = 1024
        private const val SWIPE_SETTLE_MS = 350L
    }
}
