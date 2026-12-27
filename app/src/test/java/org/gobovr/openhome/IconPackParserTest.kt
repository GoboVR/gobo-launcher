package org.gobovr.openhome

import org.gobovr.openhome.icons.IconPackParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class IconPackParserTest {
    private val sample = """
        <?xml version="1.0" encoding="utf-8"?>
        <resources>
            <item component="ComponentInfo{com.example.app/com.example.app.MainActivity}" drawable="icon_full"/>
            <item component="ComponentInfo{com.other/.Main}" drawable="icon_other"/>
            <item component="ComponentInfo{com.third/com.third.ui.Main}" drawable="icon_third"/>
            <item component="ComponentInfo{com.third/com.third.ui.Second}" drawable="icon_second"/>
            <item component="ComponentInfo{com.pkgonly}" drawable="icon_pkg"/>
            <item component="ComponentInfo{com.bad/}" drawable="ignored"/>
            <item component="ComponentInfo{com.nodrawable/.Main}"/>
            <iconback img1="back1" img2="back2" img10="back10" img3="back3"/>
            <iconupon img1="upon"/>
            <iconmask img1="mask"/>
            <scale factor="0.9"/>
        </resources>
    """.trimIndent()

    private fun parse(xml: String) = IconPackParser.parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

    @Test
    fun parsesComponentMappingsInShortAndFullForms() {
        val data = parse(sample)
        assertEquals("icon_full", data.drawableByComponent["com.example.app/com.example.app.MainActivity"])
        assertEquals("icon_other", data.drawableByComponent["com.other/com.other.Main"])
        assertEquals("icon_third", data.drawableByComponent["com.third/com.third.ui.Main"])
        assertEquals("icon_second", data.drawableByComponent["com.third/com.third.ui.Second"])
        assertEquals("icon_pkg", data.drawableByPackage["com.pkgonly"])
        assertEquals(5, data.drawableByComponent.size + data.drawableByPackage.size)
    }

    @Test
    fun skipsBadEntriesAndMissingValues() {
        val data = parse(sample)
        assertNull(data.drawableByComponent["com.bad/com.bad."])
        assertNull(data.drawableByComponent["com.nodrawable/com.nodrawable.Main"])
        assertEquals("icon_full", data.drawableByComponent["com.example.app/com.example.app.MainActivity"])
    }

    @Test
    fun parsesBacksInNumericOrderAlongWithUponMaskAndScale() {
        val data = parse(sample)
        assertEquals(listOf("back1", "back2", "back3", "back10"), data.iconBacks)
        assertEquals("upon", data.iconUpon)
        assertEquals("mask", data.iconMask)
        assertEquals(0.9f, data.scale, 0.0001f)
    }

    @Test
    fun fallbackBackIsStableForAPackage() {
        val data = parse(sample)
        val first = IconPackParser.fallbackBackFor(data, "com.example.one")
        val second = IconPackParser.fallbackBackFor(data, "com.example.one")
        assertNotNull(first)
        assertEquals(first, second)
        assertTrue(first in data.iconBacks)
        assertNull(IconPackParser.fallbackBackFor(data.copy(iconBacks = emptyList()), "com.example.one"))
    }

    @Test
    fun normalizeComponentHandlesCommonForms() {
        assertEquals("com.a/com.a.Main", IconPackParser.normalizeComponent("ComponentInfo{com.a/.Main}"))
        assertEquals("com.a/com.a.Main", IconPackParser.normalizeComponent("ComponentInfo{com.a/com.a.Main}"))
        assertEquals("com.a/com.a.Main", IconPackParser.normalizeComponent("com.a/.Main"))
        assertEquals("com.a/com.a.Main", IconPackParser.normalizeComponent("com.a/Main"))
        assertNull(IconPackParser.normalizeComponent("ComponentInfo{com.a}"))
        assertNull(IconPackParser.normalizeComponent(""))
        assertNull(IconPackParser.normalizeComponent("ComponentInfo{com.a/}"))
    }

    @Test
    fun emptyResourcesAreAllowed() {
        val data = parse("<resources/>")
        assertTrue(data.drawableByComponent.isEmpty())
        assertTrue(data.drawableByPackage.isEmpty())
        assertTrue(data.iconBacks.isEmpty())
        assertNull(data.iconUpon)
        assertNull(data.iconMask)
        assertEquals(1.0f, data.scale, 0.0001f)
    }

    @Test
    fun malformedXmlThrowsForCallerToIgnore() {
        assertThrows(Exception::class.java) { parse("<resources><item") }
        assertThrows(Exception::class.java) { parse("not xml at all") }
    }

    @Test
    fun packageKeyReturnsPrefix() {
        assertEquals("com.a", IconPackParser.packageKey("com.a/com.a.Main"))
    }
}
