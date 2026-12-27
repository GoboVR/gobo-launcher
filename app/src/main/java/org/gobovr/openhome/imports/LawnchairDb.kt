package org.gobovr.openhome.imports

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import org.gobovr.openhome.icons.IconPackManager
import java.io.File

/** Android-side readers for a Lawnchair backup: the SQLite database and the phone's apps/widgets. */
object LawnchairDb {
    private val REQUIRED_COLUMNS = listOf(
        "_id", "title", "intent", "container", "screen",
        "cellX", "cellY", "spanX", "spanY", "itemType", "appWidgetProvider",
    )

    /** Reads the Launcher3 favorites table from an extracted launcher.db file. */
    fun read(file: File): List<LawnchairFavorite> {
        if (!file.isFile || file.length() == 0L) {
            throw LawnchairImportException("launcher.db in this backup is empty.")
        }
        val db = try {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        } catch (_: Exception) {
            throw LawnchairImportException("launcher.db is not a readable database.")
        }
        db.use { database ->
            val columns = HashSet<String>()
            database.rawQuery("PRAGMA table_info(favorites)", null).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(1)?.let { columns += it }
                }
            }
            val missing = REQUIRED_COLUMNS.filter { it !in columns }
            if (missing.isNotEmpty()) {
                throw LawnchairImportException(
                    "launcher.db is not a Lawnchair database: the favorites table is missing.",
                )
            }
            val hasRank = "rank" in columns
            val sql = "SELECT _id, title, intent, container, screen, cellX, cellY, spanX, spanY, " +
                "itemType, appWidgetProvider" + (if (hasRank) ", rank" else "") +
                " FROM favorites ORDER BY container, screen, cellY, cellX"
            val favorites = ArrayList<LawnchairFavorite>()
            try {
                database.rawQuery(sql, null).use { cursor ->
                    while (cursor.moveToNext()) {
                        favorites += LawnchairFavorite(
                            id = cursor.getLong(0),
                            title = if (cursor.isNull(1)) null else cursor.getString(1),
                            intent = if (cursor.isNull(2)) null else cursor.getString(2),
                            container = cursor.getLong(3),
                            screen = cursor.getInt(4),
                            cellX = cursor.getInt(5),
                            cellY = cursor.getInt(6),
                            spanX = cursor.getInt(7),
                            spanY = cursor.getInt(8),
                            itemType = cursor.getInt(9),
                            provider = if (cursor.isNull(10)) null else cursor.getString(10),
                            rank = if (hasRank) cursor.getInt(11) else 0,
                        )
                    }
                }
            } catch (_: Exception) {
                throw LawnchairImportException("Could not read the favorites table in launcher.db.")
            }
            return favorites
        }
    }

    /** Installed launcher activities keyed by "package/activity", mapped to their labels. */
    fun installedLauncherApps(context: Context): Map<String, String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        val result = LinkedHashMap<String, String>()
        for (info in resolved) {
            val activity = info.activityInfo ?: continue
            val pkg = activity.packageName ?: continue
            val name = activity.name ?: continue
            if (pkg == context.packageName) continue
            val key = "$pkg/$name"
            if (key in result) continue
            val label = runCatching { info.loadLabel(pm).toString().trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: pkg
            result[key] = label
        }
        return result
    }

    /** Installed widget providers keyed by "package/full.ClassName", mapped to their labels. */
    fun installedWidgetLabels(context: Context): Map<String, String> {
        val manager = AppWidgetManager.getInstance(context)
        val providers = runCatching { manager.installedProviders }.getOrDefault(emptyList())
        val result = HashMap<String, String>()
        for (info in providers) {
            val component = info.provider ?: continue
            val key = "${component.packageName}/${component.className}"
            val label = runCatching { info.loadLabel(context.packageManager).toString().trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: component.className.substringAfterLast('.')
            result[key] = label
        }
        return result
    }

    /** Returns (available, label). A pack is available only when it is an installed, readable pack. */
    fun iconPackStatus(context: Context, packageName: String): Pair<Boolean, String?> {
        val installed = runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess
        val label = if (installed) IconPackManager.labelFor(context, packageName) else packageName
        if (!installed) return false to label
        val loaded = runCatching { IconPackManager.load(context, packageName) }.getOrNull()
        return (loaded != null) to label
    }
}
