package org.gobovr.openhome.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import org.gobovr.openhome.core.SearchUrls
import java.util.Locale

/**
 * Left-swipe news page. Google Discover has no public API for third-party launchers and the
 * unofficial bridge stopped working with Google app 17.82+, so this shows mobile Google News in
 * a WebView. Links to other sites open in the default browser. It loads only when first shown.
 */
class FeedPageView(context: Context) : LinearLayout(context) {
    private val webView: WebView
    private val errorView: TextView
    private var loaded = false
    private var released = false

    init {
        orientation = VERTICAL
        setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))

        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dp(context, 48)
            setPadding(Ui.dp(context, 16), 0, Ui.dp(context, 4), 0)
        }
        val titles = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 6))
        }
        val title = TextView(context).apply {
            text = "Google News"
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Ui.colorOnSurface(context))
        }
        val subtitle = TextView(context).apply {
            text = "news.google.com in a web view"
            textSize = 11f
            setTextColor(Ui.colorOnSurfaceVariant(context))
        }
        titles.addView(title)
        titles.addView(subtitle)
        bar.addView(titles)

        val openButton = ImageButton(context).apply {
            setBackgroundResource(android.R.color.transparent)
            background = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            setImageResource(org.gobovr.openhome.R.drawable.ic_open_in_new)
            setColorFilter(Ui.colorOnSurface(context))
            contentDescription = "Open Google News in the browser"
            setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10))
            setOnClickListener { Ui.openUrl(context, SearchUrls.GOOGLE_NEWS_URL) }
        }
        bar.addView(openButton, LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)))

        val reloadButton = ImageButton(context).apply {
            setBackgroundResource(android.R.color.transparent)
            background = Ui.rippleDrawable(context, android.R.attr.selectableItemBackgroundBorderless)
            setImageResource(org.gobovr.openhome.R.drawable.ic_refresh)
            setColorFilter(Ui.colorOnSurface(context))
            contentDescription = "Reload Google News"
            setPadding(Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10), Ui.dp(context, 10))
            setOnClickListener { reload() }
        }
        bar.addView(reloadButton, LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val webContainer = FrameLayout(context)
        webView = WebView(context)
        webView.setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
        configureWebView(webView)
        webContainer.addView(webView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        errorView = TextView(context).apply {
            text = "Could not load Google News.\nCheck your internet connection and try again."
            gravity = Gravity.CENTER
            setPadding(Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32), Ui.dp(context, 32))
            textSize = 15f
            setTextColor(Ui.colorOnSurfaceVariant(context))
            setBackgroundColor(Ui.themeColor(context, com.google.android.material.R.attr.colorSurface))
            visibility = View.GONE
        }
        webContainer.addView(errorView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(webContainer, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(view: WebView) {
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
                if (!released) errorView.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!released && request.isForMainFrame) {
                    errorView.visibility = View.VISIBLE
                }
            }
        }
        view.setBackgroundColor(Color.TRANSPARENT)
    }

    /** Loads Google News the first time the feed page becomes visible. */
    fun loadIfNeeded() {
        if (released || loaded) return
        loaded = true
        errorView.visibility = View.GONE
        webView.loadUrl(SearchUrls.GOOGLE_NEWS_URL)
    }

    private fun reload() {
        if (released) return
        loaded = true
        errorView.visibility = View.GONE
        if (webView.url.isNullOrBlank()) webView.loadUrl(SearchUrls.GOOGLE_NEWS_URL) else webView.reload()
    }

    /** Stops loading and destroys the WebView. Safe to call more than once. */
    fun release() {
        if (released) return
        released = true
        runCatching { webView.stopLoading() }
        runCatching { webView.loadUrl("about:blank") }
        runCatching { webView.destroy() }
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
