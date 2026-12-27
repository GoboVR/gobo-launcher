package org.gobovr.openhome.icons

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import java.util.Locale

data class IconPackSummary(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

/**
 * A pack that is installed and parsed. Only resources are read; no code from the pack runs and no
 * permission is needed. If no appfilter mapping exists, the pack's iconback is composed with the
 * app's own icon.
 */
class LoadedIconPack(
    val packageName: String,
    val label: String,
    private val packContext: Context,
    private val resources: Resources,
    val data: IconPackData,
) {
    fun iconFor(componentKey: String, packageName: String, defaultIcon: Drawable?): Drawable? {
        val exactName = data.drawableByComponent[componentKey] ?: data.drawableByPackage[packageName]
        if (exactName != null) {
            return loadDrawable(exactName)
        }
        val backName = IconPackParser.fallbackBackFor(data, packageName) ?: return null
        val back = loadDrawable(backName) ?: return null
        if (defaultIcon == null) return back
        return ThemedIconDrawable(
            back = back,
            appIcon = defaultIcon,
            upon = data.iconUpon?.let(::loadDrawable),
            mask = data.iconMask?.let(::loadDrawable),
            iconScale = data.scale,
        )
    }

    private fun loadDrawable(name: String): Drawable? {
        var id = resources.getIdentifier(name, "drawable", packageName)
        if (id == 0) id = resources.getIdentifier(name, "mipmap", packageName)
        if (id == 0) return null
        return runCatching { resources.getDrawable(id, packContext.theme) }.getOrNull()
    }
}

object IconPackManager {
    /**
     * Intent actions that standard launcher icon packs declare. The manifest <queries> block
     * lists the same actions so Android 11+ lets us see installed packs.
     */
    val ICON_PACK_ACTIONS: List<String> = listOf(
        "org.adw.launcher.THEMES",
        "org.adw.ActivityStarter.THEMES",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.anddoes.launcher.THEME",
    )

    fun discover(context: Context): List<IconPackSummary> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, IconPackSummary>()
        for (action in ICON_PACK_ACTIONS) {
            val matches = runCatching { pm.queryIntentActivities(Intent(action), 0) }.getOrDefault(emptyList())
            for (resolveInfo in matches) {
                val activityInfo = resolveInfo.activityInfo ?: continue
                val pkg = activityInfo.packageName ?: continue
                if (pkg == context.packageName || pkg in found) continue
                val appInfo = activityInfo.applicationInfo
                val label = runCatching { resolveInfo.loadLabel(pm).toString().trim() }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: runCatching { pm.getApplicationLabel(appInfo).toString().trim() }.getOrNull()
                        ?.takeIf { it.isNotEmpty() }
                    ?: pkg
                val icon = runCatching { resolveInfo.loadIcon(pm) }.getOrNull()
                    ?: runCatching { appInfo?.loadIcon(pm) }.getOrNull()
                found[pkg] = IconPackSummary(pkg, label, icon)
            }
        }
        return found.values.sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.packageName }))
    }

    fun labelFor(context: Context, packageName: String): String {
        val pm = context.packageManager
        return runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: packageName
    }

    /** Loads and parses one pack. Returns null if its resources cannot be opened. */
    fun load(context: Context, packageName: String): LoadedIconPack? {
        val packContext = runCatching {
            context.createPackageContext(packageName, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: return null
        val resources = packContext.resources
        val data = readAppFilter(packContext, resources, packageName) ?: IconPackData()
        return LoadedIconPack(packageName, labelFor(context, packageName), packContext, resources, data)
    }

    private fun readAppFilter(packContext: Context, resources: Resources, pkg: String): IconPackData? {
        // 1. Compiled res/xml/appfilter.xml (the recommended standard location).
        val xmlId = resources.getIdentifier("appfilter", "xml", pkg)
        if (xmlId != 0) {
            runCatching { parseCompiled(resources, xmlId) }.getOrNull()?.let { return it }
        }

        // 2. res/raw/appfilter.xml (documented by Icon Pack Studio as its launcher format).
        val rawId = resources.getIdentifier("appfilter", "raw", pkg)
        if (rawId != 0) {
            runCatching {
                resources.openRawResource(rawId).use { stream -> IconPackParser.parse(stream) }
            }.getOrNull()?.let { return it }
            // If a pack put compiled XML under raw, try the compiled reader too.
            runCatching { parseCompiled(resources, rawId) }.getOrNull()?.let { return it }
        }

        // 3. assets/appfilter.xml.
        runCatching {
            packContext.assets.open("appfilter.xml").use { stream -> IconPackParser.parse(stream) }
        }.getOrNull()?.let { return it }

        return null
    }

    private fun parseCompiled(resources: Resources, id: Int): IconPackData {
        val parser = resources.getXml(id)
        try {
            return IconPackParser.parse(parser)
        } finally {
            parser.close()
        }
    }

    @Suppress("unused")
    private fun isPackageInstalled(context: Context, packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)
}
