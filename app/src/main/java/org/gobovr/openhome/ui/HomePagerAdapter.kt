package org.gobovr.openhome.ui

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.gobovr.openhome.data.HomePage

/**
 * Pages for the main ViewPager2: optional feed page at index 0, then home pages. The feed
 * WebView is created lazily by its view and only loads when the feed page is actually shown.
 */
class HomePagerAdapter(private val callbacks: Callbacks) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    interface Callbacks {
        fun bindHomePage(
            view: HomePageView,
            pageIndex: Int,
            page: HomePage,
            selectedItemId: String?,
            selectedMinSpanX: Int,
            selectedMinSpanY: Int,
        )
    }

    private var pages: List<HomePage> = listOf(HomePage())
    private var showFeed = true
    private var boundSelectedId: String? = null
    private var boundMinSpanX = 1
    private var boundMinSpanY = 1
    private var feedVisible = false
    private var bottomInsetPx = 0

    private var feedView: FeedPageView? = null
    private val homeViews = ArrayList<HomePageView>()

    val feedOffset: Int get() = if (showFeed) 1 else 0
    val feedEnabled: Boolean get() = showFeed
    val selectedItemId: String? get() = boundSelectedId

    fun submit(
        newPages: List<HomePage>,
        newShowFeed: Boolean,
        newSelectedItemId: String?,
        newMinSpanX: Int,
        newMinSpanY: Int,
        isFeedVisible: Boolean,
    ) {
        pages = newPages
        showFeed = newShowFeed
        boundSelectedId = newSelectedItemId
        boundMinSpanX = newMinSpanX
        boundMinSpanY = newMinSpanY
        feedVisible = isFeedVisible
        if (!showFeed) releaseFeed()
        notifyDataSetChanged()
        if (feedVisible) feedView?.loadIfNeeded()
    }

    /** Updates selection state without rebinding pages (used when a long-press starts). */
    fun updateSelection(itemId: String?, minSpanX: Int, minSpanY: Int) {
        boundSelectedId = itemId
        boundMinSpanX = minSpanX.coerceAtLeast(1)
        boundMinSpanY = minSpanY.coerceAtLeast(1)
    }

    /** Applies the provider's minimum resize span to the selected widget on every bound page. */
    fun updateSelectedMinSpans(minSpanX: Int, minSpanY: Int) {
        boundMinSpanX = minSpanX.coerceAtLeast(1)
        boundMinSpanY = minSpanY.coerceAtLeast(1)
        for (view in homeViews) view.updateSelectedMinSpans(boundMinSpanX, boundMinSpanY)
    }

    /** Clears any visual selection on bound pages without calling back into the activity. */
    fun clearSelectionOnPages() {
        for (view in homeViews) view.clearSelection(false)
    }

    fun setBottomInset(px: Int) {
        if (bottomInsetPx == px) return
        bottomInsetPx = px
        for (view in homeViews) view.bottomInsetPx = px
    }

    fun setFeedVisible(visible: Boolean) {
        feedVisible = visible
        if (visible) feedView?.loadIfNeeded()
    }

    fun releaseFeed() {
        feedView?.release()
        feedView = null
    }

    fun destroy() {
        releaseFeed()
        homeViews.clear()
    }

    override fun getItemCount(): Int = pages.size + feedOffset

    override fun getItemViewType(position: Int): Int =
        if (showFeed && position == 0) TYPE_FEED else TYPE_HOME

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        return if (viewType == TYPE_FEED) {
            val view = FeedPageView(parent.context).apply { this.layoutParams = layoutParams }
            FeedViewHolder(view)
        } else {
            val view = HomePageView(parent.context).apply {
                this.layoutParams = layoutParams
                bottomInsetPx = this@HomePagerAdapter.bottomInsetPx
            }
            homeViews += view
            HomeViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is FeedViewHolder -> {
                feedView = holder.view
                if (feedVisible) holder.view.loadIfNeeded()
            }
            is HomeViewHolder -> {
                val pageIndex = position - feedOffset
                if (pageIndex !in pages.indices) return
                val view = holder.view
                view.bottomInsetPx = bottomInsetPx
                callbacks.bindHomePage(
                    view = view,
                    pageIndex = pageIndex,
                    page = pages[pageIndex],
                    selectedItemId = boundSelectedId,
                    selectedMinSpanX = boundMinSpanX,
                    selectedMinSpanY = boundMinSpanY,
                )
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        when (holder) {
            is FeedViewHolder -> {
                if (feedView === holder.view) feedView = null
                holder.view.release()
            }
            is HomeViewHolder -> {
                homeViews.remove(holder.view)
                holder.view.release()
            }
        }
    }

    private class FeedViewHolder(val view: FeedPageView) : RecyclerView.ViewHolder(view)

    private class HomeViewHolder(val view: HomePageView) : RecyclerView.ViewHolder(view)

    companion object {
        private const val TYPE_FEED = 0
        private const val TYPE_HOME = 1
    }
}
