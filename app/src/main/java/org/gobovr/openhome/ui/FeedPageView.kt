package org.gobovr.openhome.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import org.gobovr.openhome.R
import org.gobovr.openhome.core.SearchUrls
import org.gobovr.openhome.feed.FeedPageMode
import org.gobovr.openhome.feed.FeedViewState
import java.util.Locale

/**
 * Page left of Home. When a Discover provider is selected and connected, the provider draws the
 * Google Discover overlay in its own window above the launcher and this page shows only a small
 * loading card until the overlay covers it. Otherwise this page shows setup/error instructions or,
 * if the user turned it on, the optional Google News WebView fallback (off by default).
 */
class FeedPageView(context: Context, private val listener: Listener) : FrameLayout(context) {
    interface Listener {
        fun onOpenFeedSettings()
        fun onOpenDiscoverRelay()
        fun onRetryFeed()
    }

    private val statusScroll: ScrollView
    private val statusTitle: TextView
    private val statusMessage: TextView
    private val progressBar: ProgressBar
    private val settingsButton: MaterialButton
    private val relayButton: MaterialButton
    private val retryButton: MaterialButton

    private var webRoot: LinearLayout? = null
    private var webContainer: FrameLayout? = null
    private var webErrorView: TextView? = null
    private var webView: WebView? = null
    private var webLoaded = false
    private var destroyed = false
    private var currentState: FeedViewState? = null

    init {
        setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))

        val statusContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 28), Ui.dp(context, 32), Ui.dp(context, 28), Ui.dp(context, 32))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        statusTitle = TextView(context).apply {
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Ui.colorOnSurface(context))
        }
        statusMessage = TextView(context).apply {
            textSize = 15f
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.15f)
            setTextColor(Ui.colorOnSurfaceVariant(context))
            setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 8))
        }
        progressBar = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)).apply {
                gravity = Gravity.CENTER
                topMargin = Ui.dp(context, 8)
                bottomMargin = Ui.dp(context, 8)
            }
        }
        settingsButton = statusButton("Feed settings") { listener.onOpenFeedSettings() }
        relayButton = statusButton("Discover Relay on GitHub") { listener.onOpenDiscoverRelay() }
        retryButton = statusButton("Try again") { listener.onRetryFeed() }

        statusContent.addView(statusTitle)
        statusContent.addView(statusMessage)
        statusContent.addView(progressBar)
        statusContent.addView(settingsButton)
        statusContent.addView(relayButton)
        statusContent.addView(retryButton)

        statusScroll = ScrollView(context).apply {
            isFillViewport = true
            visibility = View.GONE
            addView(statusContent)
        }
        addView(statusScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun statusButton(label: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = Ui.dp(context, 8) }
        }

    fun render(state: FeedViewState) {
        if (destroyed) return
        currentState = state
        visibility = if (state.mode == FeedPageMode.NONE) View.GONE else View.VISIBLE
        if (state.mode == FeedPageMode.WEB) {
            statusScroll.visibility = View.GONE
            val root = ensureWebRoot()
            root.visibility = View.VISIBLE
            if (state.visible) loadWebIfNeeded()
            return
        }
        destroyWebView()
        showStatus(state)
    }

    private fun showStatus(state: FeedViewState) {
        setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
        if (state.mode == FeedPageMode.DISCOVER) {
            // The Discover overlay is drawn by the provider above this page; show only the
            // background so no loading text flickers during a swipe.
            statusScroll.visibility = View.GONE
            return
        }
        statusScroll.visibility = View.VISIBLE
        statusTitle.text = state.title
        statusMessage.text = state.message
        progressBar.visibility = if (state.mode == FeedPageMode.WAITING) View.VISIBLE else View.GONE
        settingsButton.visibility = if (state.showSettings) View.VISIBLE else View.GONE
        relayButton.visibility = if (state.showRelayLink) View.VISIBLE else View.GONE
        retryButton.visibility = if (state.showRetry) View.VISIBLE else View.GONE
    }

    private fun ensureWebRoot(): LinearLayout {
        webRoot?.let { return it }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
        }

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(context, 48)
            setPadding(Ui.dp(context, 16), 0, Ui.dp(context, 4), 0)
        }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 6))
        }
        titles.addView(TextView(context).apply {
            text = "Google News"
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Ui.colorOnSurface(context))
        })
        titles.addView(TextView(context).apply {
            text = "Optional web fallback: news.google.com"
            textSize = 11f
            setTextColor(Ui.colorOnSurfaceVariant(context))
        })
        bar.addView(titles)

        bar.addView(ImageButton(context).apply {
            background = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            setImageResource(R.drawable.ic_open_in_new)
            setColorFilter(Ui.colorOnSurface(context))
            contentDescription = "Open Google News in the browser"
            setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10))
            setOnClickListener { Ui.openUrl(context, SearchUrls.GOOGLE_NEWS_URL) }
        }, LinearLayout.LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)))

        bar.addView(ImageButton(context).apply {
            background = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            setImageResource(R.drawable.ic_refresh)
            setColorFilter(Ui.colorOnSurface(context))
            contentDescription = "Reload Google News"
            setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10))
            setOnClickListener { reloadWeb() }
        }, LinearLayout.LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)))
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val container = FrameLayout(context)
        val error = TextView(context).apply {
            text = "Could not load Google News.\nCheck your internet connection and try again."
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32))
            textSize = 15f
            setTextColor(Ui.colorOnSurfaceVariant(context))
            setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
            visibility = View.GONE
        }
        container.addView(error, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        webContainer = container
        webErrorView = error
        webRoot = root
        addView(root, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        return root
    }

    private fun ensureWebView(): WebView {
        webView?.let { return it }
        val container = webContainer ?: ensureWebRoot().let { webContainer!! }
        val view = WebView(context)
        configureWebView(view)
        container.addView(view, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        webView = view
        return view
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(view: WebView) {
        view.setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportMultipleWindows(false)
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        view.webChromeClient = WebChromeClient()
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url ?: return false
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                if (scheme == "about") return false
                if ((scheme == "http" || scheme == "https") && isGoogleHost(uri.host)) return false
                Ui.openUrl(view.context, uri.toString())
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!destroyed) webErrorView?.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!destroyed && request.isForMainFrame) {
                    webErrorView?.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun loadWebIfNeeded() {
        if (destroyed || webLoaded) return
        webLoaded = true
        webErrorView?.visibility = View.GONE
        ensureWebView().loadUrl(SearchUrls.GOOGLE_NEWS_URL)
    }

    private fun reloadWeb() {
        if (destroyed) return
        val view = ensureWebView()
        webLoaded = true
        webErrorView?.visibility = View.GONE
        if (view.url.isNullOrBlank()) view.loadUrl(SearchUrls.GOOGLE_NEWS_URL) else view.reload()
    }

    private fun destroyWebView() {
        webView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            runCatching { view.stopLoading() }
            runCatching { view.loadUrl("about:blank") }
            runCatching { view.destroy() }
        }
        webView = null
        webLoaded = false
        webRoot?.visibility = View.GONE
        webErrorView?.visibility = View.GONE
    }

    /** Stops loading and destroys the WebView. Safe to call more than once. */
    fun release() {
        if (destroyed) return
        destroyed = true
        destroyWebView()
    }

    private fun isGoogleHost(host: String?): Boolean {
        val h = host?.lowercase(Locale.ROOT) ?: return false
        // Strict domain checks: a lookalike such as google.evil.example must open in the browser.
        // The regex allows google.com and country domains such as google.co.uk or google.com.au,
        // with optional subdomains (news.google.com).
        return h == "google.com" ||
            h.endsWith(".google.com") ||
            h.matches(Regex("(^|\\.)google\\.[a-z]{2,3}(\\.[a-z]{2})?$")) ||
            h == "googleusercontent.com" ||
            h.endsWith(".googleusercontent.com") ||
            h == "gstatic.com" ||
            h.endsWith(".gstatic.com") ||
            h == "youtube.com" ||
            h.endsWith(".youtube.com") ||
            h == "youtu.be" ||
            h == "ggpht.com" ||
            h.endsWith(".ggpht.com")
    }
}
