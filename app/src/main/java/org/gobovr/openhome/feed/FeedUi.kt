package org.gobovr.openhome.feed

/** Connection state of the selected Discover provider. */
enum class DiscoverPhase { IDLE, CONNECTING, READY, FAILED }

/** What the left-of-home feed page should show. */
enum class FeedPageMode { NONE, SETUP, WAITING, DISCOVER, WEB, ERROR }

/** Everything the feed page view needs to draw itself. */
data class FeedViewState(
    val mode: FeedPageMode,
    val title: String = "",
    val message: String = "",
    val showSettings: Boolean = false,
    val showRelayLink: Boolean = false,
    val showRetry: Boolean = false,
    val visible: Boolean = false,
)

/**
 * Decides between the Google Discover overlay, the optional WebView fallback and the setup/error
 * cards. A provider is never picked automatically: with no provider selected the page asks for one.
 */
fun resolveFeedPageMode(
    showFeed: Boolean,
    providerSelected: Boolean,
    providerInstalled: Boolean,
    discoverPhase: DiscoverPhase,
    webFallback: Boolean,
): FeedPageMode {
    if (!showFeed) return FeedPageMode.NONE
    if (!providerSelected) return if (webFallback) FeedPageMode.WEB else FeedPageMode.SETUP
    if (!providerInstalled) return if (webFallback) FeedPageMode.WEB else FeedPageMode.ERROR
    return when (discoverPhase) {
        DiscoverPhase.READY -> FeedPageMode.DISCOVER
        DiscoverPhase.FAILED -> if (webFallback) FeedPageMode.WEB else FeedPageMode.ERROR
        DiscoverPhase.IDLE, DiscoverPhase.CONNECTING -> FeedPageMode.WAITING
    }
}

private fun refusalHelp(): String =
    "On Google app 17.82 and later, the installed Google app may refuse the connection. " +
        "Discover Relay may work instead; it needs Shizuku.\n${DiscoverProtocol.DISCOVER_RELAY_URL}"

fun buildFeedViewState(
    showFeed: Boolean,
    providerPackage: String?,
    providerLabel: String,
    providerInstalled: Boolean,
    discoverPhase: DiscoverPhase,
    discoverDetail: String,
    webFallback: Boolean,
    visible: Boolean,
): FeedViewState {
    val selected = !providerPackage.isNullOrBlank()
    val mode = resolveFeedPageMode(
        showFeed = showFeed,
        providerSelected = selected,
        providerInstalled = providerInstalled,
        discoverPhase = discoverPhase,
        webFallback = webFallback,
    )
    val label = providerLabel.ifBlank { providerPackage ?: "the feed provider" }
    val state = when (mode) {
        FeedPageMode.NONE -> FeedViewState(FeedPageMode.NONE)
        FeedPageMode.SETUP -> FeedViewState(
            mode = FeedPageMode.SETUP,
            title = "Google Discover feed",
            message = "No feed provider is selected. Open Settings → News feed and choose a Feed provider. " +
                "Nothing is selected for you.\n\n${refusalHelp()}",
            showSettings = true,
            showRelayLink = true,
        )
        FeedPageMode.WAITING -> FeedViewState(
            mode = FeedPageMode.WAITING,
            title = "Google Discover",
            message = "Connecting to $label…\n\nIf you picked Discover Relay, make sure Shizuku is running " +
                "and Discover Relay has Shizuku access. The Google app may refuse the connection without it.",
            showSettings = true,
            showRelayLink = true,
        )
        // The provider's overlay window covers this page while connected. Keep the host page
        // blank so a quick swipe never flashes a loading card.
        FeedPageMode.DISCOVER -> FeedViewState(mode = FeedPageMode.DISCOVER)
        FeedPageMode.WEB -> FeedViewState(mode = FeedPageMode.WEB)
        FeedPageMode.ERROR -> {
            val reason = if (!providerInstalled) {
                "$label is not installed."
            } else {
                val detail = discoverDetail.trim()
                "Could not connect to $label. " +
                    detail.ifBlank { "The provider did not answer." }
            }
            FeedViewState(
                mode = FeedPageMode.ERROR,
                title = "Feed unavailable",
                message = "$reason\n\n${refusalHelp()}",
                showSettings = true,
                showRelayLink = true,
                showRetry = selected && providerInstalled,
            )
        }
    }
    return state.copy(visible = visible)
}
