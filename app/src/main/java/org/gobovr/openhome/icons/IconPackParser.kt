package org.gobovr.openhome.icons

import org.w3c.dom.Element
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class IconPackData(
    val drawableByComponent: Map<String, String> = emptyMap(),
    val drawableByPackage: Map<String, String> = emptyMap(),
    val iconBacks: List<String> = emptyList(),
    val iconUpon: String? = null,
    val iconMask: String? = null,
    val scale: Float = 1.0f,
)

/**
 * Reads the icon-pack `appfilter.xml` format used by ADW, Nova, Lawnchair and Icon Pack Studio:
 *
 *   <resources>
 *     <item component="ComponentInfo{com.app/.Main}" drawable="icon_name"/>
 *     <iconback img1="back1" img2="back2"/>
 *     <iconupon img1="upon"/>
 *     <iconmask img1="mask"/>
 *     <scale factor="0.9"/>
 *   </resources>
 *
 * [parse] handles plain XML (assets and res/raw). [parse] for XmlPullParser handles compiled
 * res/xml resources on Android. Malformed input throws; callers treat that as "no usable pack".
 */
object IconPackParser {
    fun parse(input: InputStream): IconPackData {
        val factory = DocumentBuilderFactory.newInstance()
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        factory.isExpandEntityReferences = false
        factory.isNamespaceAware = false

        val document = factory.newDocumentBuilder().parse(input)
        val builder = Builder()
        collectDom(document.documentElement, builder)
        return builder.build()
    }

    fun parse(parser: XmlPullParser): IconPackData {
        val builder = Builder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val attributes = LinkedHashMap<String, String>()
                for (i in 0 until parser.attributeCount) {
                    attributes[parser.getAttributeName(i)] = parser.getAttributeValue(i)
                }
                builder.handle(parser.name, attributes)
            }
            event = parser.next()
        }
        return builder.build()
    }

    private fun collectDom(parent: Element?, builder: Builder) {
        if (parent == null) return
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node !is Element) continue
            val attributes = LinkedHashMap<String, String>()
            val attrs = node.attributes
            for (j in 0 until attrs.length) {
                val attr = attrs.item(j) as? org.w3c.dom.Attr ?: continue
                attributes[attr.name] = attr.value
            }
            builder.handle(node.tagName, attributes)
            collectDom(node, builder)
        }
    }

    /** Returns "package/fully.qualified.Activity", or null if the value has no activity part. */
    fun normalizeComponent(component: String): String? {
        var value = component.trim()
        if (value.startsWith("ComponentInfo{")) {
            value = value.removePrefix("ComponentInfo{").removeSuffix("}").trim()
        }
        val slash = value.indexOf('/')
        if (slash <= 0 || slash == value.lastIndex) return null
        val pkg = value.substring(0, slash).trim()
        var cls = value.substring(slash + 1).trim()
        if (pkg.isEmpty() || cls.isEmpty()) return null
        if (cls.startsWith(".")) {
            cls = pkg + cls
        } else if (!cls.contains('.')) {
            cls = "$pkg.$cls"
        }
        return "$pkg/$cls"
    }

    fun packageKey(componentKey: String): String = componentKey.substringBefore('/')

    /**
     * Choose an iconback deterministically when the pack has several backgrounds. The hash is
     * taken from the package, not the activity, so every activity of an app gets the same back.
     */
    fun fallbackBackFor(data: IconPackData, packageName: String): String? {
        if (data.iconBacks.isEmpty()) return null
        return data.iconBacks[Math.floorMod(packageName.hashCode(), data.iconBacks.size)]
    }

    private class Builder {
        private val byComponent = LinkedHashMap<String, String>()
        private val byPackage = LinkedHashMap<String, String>()
        private val iconBacks = ArrayList<String>()
        private var iconUpon: String? = null
        private var iconMask: String? = null
        private var scale = 1.0f

        fun handle(rawTag: String?, attributes: Map<String, String>) {
            val tag = rawTag?.substringAfter(':')?.lowercase(Locale.ROOT) ?: return
            when (tag) {
                "item" -> addItem(attribute(attributes, "component"), attribute(attributes, "drawable"))
                "iconback" -> addIconBack(attributes)
                "iconupon" -> iconUpon = firstImage(attributes)?.takeIf { it.isNotBlank() } ?: iconUpon
                "iconmask" -> iconMask = firstImage(attributes)?.takeIf { it.isNotBlank() } ?: iconMask
                "scale" -> {
                    val factor = attribute(attributes, "factor")?.toFloatOrNull() ?: 1.0f
                    if (factor.isFinite() && factor > 0f) scale = factor.coerceIn(0.1f, 2.0f)
                }
            }
        }

        private fun addItem(component: String?, drawable: String?) {
            val drawableName = drawable?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val rawComponent = component?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val key = IconPackParser.normalizeComponent(rawComponent)
            if (key != null) {
                byComponent.putIfAbsent(key, drawableName)
                return
            }
            // Some packs have a package-only entry (no slash). Keep it as a package fallback.
            var pkg = rawComponent
            if (pkg.startsWith("ComponentInfo{")) pkg = pkg.removePrefix("ComponentInfo{")
            pkg = pkg.removeSuffix("}").trim()
            if (pkg.isNotEmpty() && !pkg.contains('/') && !pkg.contains(' ') && !pkg.contains('{')) {
                byPackage.putIfAbsent(pkg, drawableName)
            }
        }

        private fun addIconBack(attributes: Map<String, String>) {
            val names = ArrayList<String>()
            for ((name, value) in attributes) {
                if (!name.startsWith("img")) continue
                if (value.isNotBlank()) names += value.trim()
            }
            if (names.isEmpty()) return
            // Sort img1, img2, ... img10 in numeric order rather than XML attribute order.
            val sorted = attributes.entries
                .filter { it.key.startsWith("img") && it.value.isNotBlank() }
                .sortedBy { entry -> entry.key.removePrefix("img").toIntOrNull() ?: Int.MAX_VALUE }
                .map { it.value.trim() }
            iconBacks.clear()
            iconBacks += sorted
        }

        private fun firstImage(attributes: Map<String, String>): String? {
            val entry = attributes.entries
                .filter { it.key.startsWith("img") && it.value.isNotBlank() }
                .minByOrNull { it.key.removePrefix("img").toIntOrNull() ?: Int.MAX_VALUE }
            return entry?.value?.trim() ?: attribute(attributes, "img")?.trim()
        }

        private fun attribute(attributes: Map<String, String>, name: String): String? =
            attributes.entries.firstOrNull { it.key.substringAfter(':').equals(name, ignoreCase = true) }?.value

        fun build(): IconPackData = IconPackData(
            drawableByComponent = byComponent.toMap(),
            drawableByPackage = byPackage.toMap(),
            iconBacks = iconBacks.toList(),
            iconUpon = iconUpon,
            iconMask = iconMask,
            scale = scale,
        )
    }
}
