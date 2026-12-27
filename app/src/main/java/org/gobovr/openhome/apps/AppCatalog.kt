package org.gobovr.openhome.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.gobovr.openhome.core.AutoCategory
import org.gobovr.openhome.core.CategoryClassifier
import org.gobovr.openhome.icons.IconPackManager
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

data class AppEntry(
    val key: String,
    val packageName: String,
    val activityName: String,
    val label: String,
    val autoCategory: AutoCategory,
    val icon: Drawable,
)

/**
 * Loads launchable apps, labels and icons. Icon resolution for the selected icon pack is done on
 * a background thread. Results are cached in memory and delivered on the main thread.
 */
class AppCatalog(private val context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger(0)

    @Volatile
    var cached: List<AppEntry> = emptyList()
        private set

    fun load(iconPackPackage: String?, onLoaded: (List<AppEntry>) -> Unit) {
        val requestGeneration = generation.incrementAndGet()
        executor.execute {
            val apps = runCatching { loadBlocking(iconPackPackage) }.getOrDefault(emptyList())
            mainHandler.post {
                if (requestGeneration == generation.get()) {
                    cached = apps
                    onLoaded(apps)
                }
            }
        }
    }

    private fun loadBlocking(iconPackPackage: String?): List<AppEntry> {
        val pack = iconPackPackage?.let { runCatching { IconPackManager.load(appContext, it) }.getOrNull() }
        val pm = appContext.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val byKey = LinkedHashMap<String, AppEntry>()
        for (resolveInfo in resolved) {
            val activityInfo = resolveInfo.activityInfo ?: continue
            val appInfo = activityInfo.applicationInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            val activity = activityInfo.name ?: continue
            if (pkg == appContext.packageName) continue
            val key = "$pkg/$activity"
            if (key in byKey) continue

            val label = runCatching { resolveInfo.loadLabel(pm).toString().trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: pkg
            val defaultIcon: Drawable = runCatching { resolveInfo.loadIcon(pm) }.getOrNull()
                ?: ColorDrawable(Color.GRAY)
            val category = CategoryClassifier.classify(pkg, label, appInfo.category)
            val icon = runCatching { pack?.iconFor(key, pkg, defaultIcon) }.getOrNull() ?: defaultIcon
            byKey[key] = AppEntry(key, pkg, activity, label, category, icon)
        }
        return byKey.values.sortedWith(compareBy({ it.label.lowercase(Locale.ROOT) }, { it.key }))
    }
}

object AppLauncher {
    /** Opens a launcher activity from its "package/activity" key. Returns false if it is gone. */
    fun launch(context: Context, componentKey: String): Boolean {
        val slash = componentKey.indexOf('/')
        if (slash <= 0 || slash == componentKey.lastIndex) return false
        val pkg = componentKey.substring(0, slash)
        val activity = componentKey.substring(slash + 1)
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(pkg, activity))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
