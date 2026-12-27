package org.gobovr.openhome

import android.content.Context
import org.gobovr.openhome.feed.DiscoverPhase
import org.gobovr.openhome.feed.DiscoverProtocol
import org.gobovr.openhome.feed.FeedPageMode
import org.gobovr.openhome.feed.buildFeedViewState
import org.gobovr.openhome.feed.resolveFeedPageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedUiTest {
    @Test
    fun defaultSettingsAskForAProviderAndNeverPickOneAutomatically() {
        assertEquals(
            FeedPageMode.SETUP,
            resolveFeedPageMode(
                showFeed = true,
                providerSelected = false,
                providerInstalled = false,
                discoverPhase = DiscoverPhase.IDLE,
                webFallback = false,
            ),
        )
        val state = buildFeedViewState(
            showFeed = true,
            providerPackage = null,
            providerLabel = "",
            providerInstalled = false,
            discoverPhase = DiscoverPhase.IDLE,
            discoverDetail = "",
            webFallback = false,
            visible = true,
        )
        assertEquals(FeedPageMode.SETUP, state.mode)
        assertTrue(state.showSettings)
        assertTrue(state.showRelayLink)
        assertFalse(state.showRetry)
        assertTrue(state.visible)
        assertTrue(state.message.contains("Nothing is selected for you"))
        assertTrue(state.message.contains("Google app 17.82"))
        assertTrue(state.message.contains("may refuse the connection"))
        assertTrue(state.message.contains("Discover Relay"))
        assertTrue(state.message.contains("Shizuku"))
        assertTrue(state.message.contains(DiscoverProtocol.DISCOVER_RELAY_URL))
    }

    @Test
    fun webFallbackIsUsedOnlyWhenEnabledAndNoProviderIsSelected() {
        assertEquals(
            FeedPageMode.WEB,
            resolveFeedPageMode(true, providerSelected = false, providerInstalled = false, DiscoverPhase.IDLE, webFallback = true),
        )
        assertEquals(
            FeedPageMode.SETUP,
            resolveFeedPageMode(true, providerSelected = false, providerInstalled = false, DiscoverPhase.IDLE, webFallback = false),
        )
        assertEquals(FeedPageMode.WEB, buildFeedViewState(true, null, "", false, DiscoverPhase.IDLE, "", true, false).mode)
    }

    @Test
    fun connectedProviderShowsDiscoverEvenIfWebFallbackIsOn() {
        assertEquals(
            FeedPageMode.DISCOVER,
            resolveFeedPageMode(
                showFeed = true,
                providerSelected = true,
                providerInstalled = true,
                discoverPhase = DiscoverPhase.READY,
                webFallback = true,
            ),
        )
        assertEquals(
            FeedPageMode.DISCOVER,
            resolveFeedPageMode(true, true, true, DiscoverPhase.READY, false),
        )
    }

    @Test
    fun connectingProviderWaitsInsteadOfFlashingTheWebFallback() {
        for (phase in listOf(DiscoverPhase.IDLE, DiscoverPhase.CONNECTING)) {
            assertEquals(
                FeedPageMode.WAITING,
                resolveFeedPageMode(true, true, true, phase, webFallback = true),
            )
        }
        val waiting = buildFeedViewState(
            showFeed = true,
            providerPackage = DiscoverProtocol.DISCOVER_RELAY_PACKAGE,
            providerLabel = "Discover Relay",
            providerInstalled = true,
            discoverPhase = DiscoverPhase.CONNECTING,
            discoverDetail = "",
            webFallback = false,
            visible = true,
        )
        assertEquals(FeedPageMode.WAITING, waiting.mode)
        assertTrue(waiting.message.contains("Discover Relay"))
        assertTrue(waiting.message.contains("Shizuku"))
        assertTrue(waiting.showSettings)
    }

    @Test
    fun failedProviderUsesFallbackWhenEnabledOtherwiseExplainsAndOffersRetry() {
        assertEquals(
            FeedPageMode.WEB,
            resolveFeedPageMode(true, true, true, DiscoverPhase.FAILED, webFallback = true),
        )
        assertEquals(
            FeedPageMode.ERROR,
            resolveFeedPageMode(true, true, true, DiscoverPhase.FAILED, webFallback = false),
        )
        val state = buildFeedViewState(
            showFeed = true,
            providerPackage = DiscoverProtocol.GOOGLE_APP_PACKAGE,
            providerLabel = "Google app",
            providerInstalled = true,
            discoverPhase = DiscoverPhase.FAILED,
            discoverDetail = "The provider did not answer.",
            webFallback = false,
            visible = true,
        )
        assertEquals(FeedPageMode.ERROR, state.mode)
        assertTrue(state.message.contains("Could not connect to Google app"))
        assertTrue(state.message.contains("The provider did not answer."))
        assertTrue(state.message.contains("may refuse the connection"))
        assertTrue(state.message.contains(DiscoverProtocol.DISCOVER_RELAY_URL))
        assertTrue(state.showRetry)
        assertTrue(state.showSettings)
        assertTrue(state.showRelayLink)
    }

    @Test
    fun missingProviderIsAnErrorOrTheFallback() {
        assertEquals(
            FeedPageMode.ERROR,
            resolveFeedPageMode(true, providerSelected = true, providerInstalled = false, DiscoverPhase.IDLE, webFallback = false),
        )
        assertEquals(
            FeedPageMode.WEB,
            resolveFeedPageMode(true, providerSelected = true, providerInstalled = false, DiscoverPhase.IDLE, webFallback = true),
        )
        val state = buildFeedViewState(
            showFeed = true,
            providerPackage = DiscoverProtocol.LAWNFEED_PACKAGE,
            providerLabel = "Lawnfeed 4",
            providerInstalled = false,
            discoverPhase = DiscoverPhase.IDLE,
            discoverDetail = "",
            webFallback = false,
            visible = true,
        )
        assertEquals(FeedPageMode.ERROR, state.mode)
        assertTrue(state.message.contains("Lawnfeed 4 is not installed."))
        assertFalse(state.showRetry)
    }

    @Test
    fun hiddenFeedNeedsNoPage() {
        assertEquals(
            FeedPageMode.NONE,
            resolveFeedPageMode(false, true, true, DiscoverPhase.READY, webFallback = true),
        )
        assertEquals(FeedPageMode.NONE, buildFeedViewState(false, null, "", false, DiscoverPhase.IDLE, "", true, true).mode)
    }

    @Test
    fun overlayProtocolUriAndBindFlagsAreStable() {
        assertEquals(
            "app://org.gobovr.openhome:10123?v=7&cv=9",
            DiscoverProtocol.overlayDataUri("org.gobovr.openhome", 10123),
        )
        val legacy = DiscoverProtocol.bindFlags(33)
        assertTrue(legacy and Context.BIND_AUTO_CREATE != 0)
        assertTrue(legacy and Context.BIND_IMPORTANT != 0)
        assertTrue(legacy and Context.BIND_ALLOW_ACTIVITY_STARTS == 0)
        val modern = DiscoverProtocol.bindFlags(34)
        assertTrue(modern and Context.BIND_ALLOW_ACTIVITY_STARTS != 0)
        assertTrue(modern and Context.BIND_AUTO_CREATE != 0)
    }
}
