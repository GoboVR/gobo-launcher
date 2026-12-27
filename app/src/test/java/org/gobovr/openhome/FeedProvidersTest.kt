package org.gobovr.openhome

import org.gobovr.openhome.feed.DiscoverProtocol
import org.gobovr.openhome.feed.buildProviderChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedProvidersTest {
    @Test
    fun pickerStartsWithNoneThenTheFourNamedProvidersThenRuntimeBridges() {
        val choices = buildProviderChoices(
            installedBuiltIns = setOf(
                DiscoverProtocol.GOOGLE_APP_PACKAGE,
                DiscoverProtocol.DISCOVER_RELAY_PACKAGE,
            ),
            runtimeBridges = listOf(
                "com.example.zeta" to "Zeta Feed",
                "com.example.alpha" to "Alpha Feed",
                DiscoverProtocol.GOOGLE_APP_PACKAGE to "Google app duplicate",
                "org.gobovr.openhome" to "This launcher",
            ),
            launcherPackage = "org.gobovr.openhome",
        )

        assertEquals(
            listOf(
                null,
                DiscoverProtocol.GOOGLE_APP_PACKAGE,
                DiscoverProtocol.LAWNFEED_PACKAGE,
                DiscoverProtocol.AIDL_BRIDGE_PACKAGE,
                DiscoverProtocol.DISCOVER_RELAY_PACKAGE,
                "com.example.alpha",
                "com.example.zeta",
            ),
            choices.map { it.packageName },
        )
        assertEquals("None (not selected)", choices[0].label)
        assertTrue(choices.first { it.packageName == DiscoverProtocol.GOOGLE_APP_PACKAGE }.installed)
        assertTrue(choices.first { it.packageName == DiscoverProtocol.GOOGLE_APP_PACKAGE }.builtIn)
        assertFalse(choices.first { it.packageName == DiscoverProtocol.LAWNFEED_PACKAGE }.installed)
        assertFalse(choices.first { it.packageName == DiscoverProtocol.AIDL_BRIDGE_PACKAGE }.installed)
        assertTrue(choices.first { it.packageName == DiscoverProtocol.DISCOVER_RELAY_PACKAGE }.installed)
        val runtime = choices.last()
        assertEquals("Zeta Feed", runtime.label)
        assertTrue(runtime.installed)
        assertFalse(runtime.builtIn)
    }

    @Test
    fun runtimeBridgesAreDedupedAndSkipBlankPackages() {
        val choices = buildProviderChoices(
            installedBuiltIns = emptySet(),
            runtimeBridges = listOf(
                "com.example.same" to "First",
                "com.example.same" to "Second",
                "   " to "Blank",
                "com.example.unlabeled" to " ",
            ),
            launcherPackage = "org.gobovr.openhome",
        )
        val runtime = choices.drop(5)
        assertEquals(
            listOf("com.example.unlabeled", "com.example.same"),
            runtime.map { it.packageName },
        )
        assertEquals("com.example.unlabeled", runtime.first { it.packageName == "com.example.unlabeled" }.label)
        assertFalse(runtime.any { it.packageName.isNullOrBlank() })
    }

    @Test
    fun noProviderIsSelectedInTheBuiltInList() {
        val choices = buildProviderChoices(emptySet(), emptyList(), "org.gobovr.openhome")
        assertEquals(5, choices.size)
        assertNull(choices.first { it.label.contains("None") }.packageName)
        assertEquals(
            listOf("Google app", "Lawnfeed 4", "AIDL Bridge", "Discover Relay"),
            choices.filter { it.builtIn }.map { it.label },
        )
        assertTrue(choices.filter { it.builtIn }.none { it.installed })
    }
}
