package org.gobovr.openhome.data

import org.gobovr.openhome.core.AutoCategory
import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON persistence for [LauncherState]. Written by hand so the project needs no annotation
 * processor or compiler plugin, and so every field has an explicit fallback for bad input.
 */
object LauncherJson {
    private const val FORMAT_VERSION = 1

    fun encode(state: LauncherState): String {
        val settings = state.settings
        val settingsJson = JSONObject().apply {
            put("gridColumns", settings.gridColumns)
            put("gridRows", settings.gridRows)
            put("iconSizeDp", settings.iconSizeDp)
            put("showDock", settings.showDock)
            put("showSearchBar", settings.showSearchBar)
            put("showPageIndicator", settings.showPageIndicator)
            put("showFeed", settings.showFeed)
            put("feedProvider", settings.feedProvider ?: JSONObject.NULL)
            put("feedWebFallback", settings.feedWebFallback)
            put("promptDefaultHome", settings.promptDefaultHome)
            put("theme", settings.theme.name)
            put("hiddenApps", JSONArray(settings.hiddenApps.toList()))
            put("iconPackPackage", settings.iconPackPackage ?: JSONObject.NULL)
            put("autoCategoryNames", JSONObject().apply {
                for ((key, value) in settings.autoCategoryNames) put(key, value)
            })
            put("autoCategoryOverrides", JSONObject().apply {
                for ((key, value) in settings.autoCategoryOverrides) put(key, value.name)
            })
        }

        val pagesJson = JSONArray()
        for (page in state.pages) {
            val itemsJson = JSONArray()
            for (item in page.items) {
                itemsJson.put(JSONObject().apply {
                    put("id", item.id)
                    put("type", item.type.name)
                    put("x", item.x)
                    put("y", item.y)
                    put("spanX", item.spanX)
                    put("spanY", item.spanY)
                    put("componentKey", item.componentKey ?: JSONObject.NULL)
                    put("label", item.label ?: JSONObject.NULL)
                    put("appWidgetId", item.appWidgetId ?: JSONObject.NULL)
                    put("folderApps", JSONArray(item.folderApps))
                })
            }
            pagesJson.put(JSONObject().put("items", itemsJson))
        }

        val manualJson = JSONArray()
        for (category in state.manualCategories) {
            manualJson.put(JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                put("appKeys", JSONArray(category.appKeys.toList()))
            })
        }

        return JSONObject().apply {
            put("formatVersion", FORMAT_VERSION)
            put("settings", settingsJson)
            put("pages", pagesJson)
            put("dock", JSONArray(state.dock))
            put("manualCategories", manualJson)
            put("categoryOrder", JSONArray(state.categoryOrder))
            put("dockSeeded", state.dockSeeded)
        }.toString()
    }

    /** Returns null for blank or malformed JSON; callers then use defaults. */
    fun decode(raw: String?): LauncherState? {
        if (raw.isNullOrBlank()) return null
        return try {
            val root = JSONObject(raw)
            val settings = decodeSettings(root.optJSONObject("settings") ?: JSONObject())
            val pages = decodePages(root.optJSONArray("pages"))
            val dock = stringList(root.optJSONArray("dock"))
            val categories = decodeCategories(root.optJSONArray("manualCategories"))
            val order = stringList(root.optJSONArray("categoryOrder"))
            LauncherState(
                settings = settings,
                pages = pages.ifEmpty { listOf(HomePage()) },
                dock = dock,
                manualCategories = categories,
                categoryOrder = order,
                dockSeeded = root.optBoolean("dockSeeded", false),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSettings(json: JSONObject): LauncherSettings {
        val theme = runCatching { ThemeMode.valueOf(json.optString("theme", ThemeMode.SYSTEM.name)) }
            .getOrDefault(ThemeMode.SYSTEM)
        val iconPack = if (json.has("iconPackPackage") && !json.isNull("iconPackPackage")) {
            json.optString("iconPackPackage").takeIf { it.isNotBlank() }
        } else {
            null
        }
        val feedProvider = if (json.has("feedProvider") && !json.isNull("feedProvider")) {
            json.optString("feedProvider").takeIf { it.isNotBlank() }
        } else {
            null
        }
        return LauncherSettings(
            gridColumns = json.optInt("gridColumns", 5),
            gridRows = json.optInt("gridRows", 5),
            iconSizeDp = json.optInt("iconSizeDp", 48),
            showDock = json.optBoolean("showDock", true),
            showSearchBar = json.optBoolean("showSearchBar", true),
            showPageIndicator = json.optBoolean("showPageIndicator", true),
            showFeed = json.optBoolean("showFeed", true),
            feedProvider = feedProvider,
            feedWebFallback = json.optBoolean("feedWebFallback", false),
            promptDefaultHome = json.optBoolean("promptDefaultHome", true),
            theme = theme,
            hiddenApps = stringList(json.optJSONArray("hiddenApps")).filter { it.isNotBlank() }.toSet(),
            iconPackPackage = iconPack,
            autoCategoryNames = decodeAutoCategoryNames(json.optJSONObject("autoCategoryNames")),
            autoCategoryOverrides = decodeAutoCategoryOverrides(json.optJSONObject("autoCategoryOverrides")),
        )
    }

    private fun decodeAutoCategoryNames(json: JSONObject?): Map<String, String> {
        if (json == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (runCatching { AutoCategory.valueOf(key) }.isFailure) continue
            val name = json.optString(key, "").trim()
            if (name.isNotEmpty()) result[key] = name
        }
        return result
    }

    private fun decodeAutoCategoryOverrides(json: JSONObject?): Map<String, AutoCategory> {
        if (json == null) return emptyMap()
        val result = LinkedHashMap<String, AutoCategory>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.isBlank()) continue
            val category = runCatching { AutoCategory.valueOf(json.optString(key, "")) }.getOrNull() ?: continue
            result[key] = category
        }
        return result
    }

    private fun decodePages(array: JSONArray?): List<HomePage> {
        if (array == null) return listOf(HomePage())
        val pages = ArrayList<HomePage>(array.length())
        for (i in 0 until array.length()) {
            val pageJson = array.optJSONObject(i) ?: continue
            val itemsArray = pageJson.optJSONArray("items") ?: JSONArray()
            val items = ArrayList<HomeItem>(itemsArray.length())
            for (j in 0 until itemsArray.length()) {
                val itemJson = itemsArray.optJSONObject(j) ?: continue
                val id = itemJson.optString("id", "")
                if (id.isBlank()) continue
                val type = runCatching { ItemType.valueOf(itemJson.optString("type", ItemType.APP.name)) }
                    .getOrDefault(ItemType.APP)
                val componentKey = if (itemJson.has("componentKey") && !itemJson.isNull("componentKey")) {
                    itemJson.optString("componentKey").takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val label = if (itemJson.has("label") && !itemJson.isNull("label")) {
                    itemJson.optString("label").takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val widgetId = if (itemJson.has("appWidgetId") && !itemJson.isNull("appWidgetId")) {
                    itemJson.optInt("appWidgetId")
                } else {
                    null
                }
                val folderApps = stringList(itemJson.optJSONArray("folderApps"))
                items += HomeItem(
                    id = id,
                    type = type,
                    x = itemJson.optInt("x", 0),
                    y = itemJson.optInt("y", 0),
                    spanX = itemJson.optInt("spanX", 1),
                    spanY = itemJson.optInt("spanY", 1),
                    componentKey = componentKey,
                    label = label,
                    appWidgetId = widgetId,
                    folderApps = folderApps,
                )
            }
            pages += HomePage(items)
        }
        return pages
    }

    private fun decodeCategories(array: JSONArray?): List<ManualCategory> {
        if (array == null) return emptyList()
        val categories = ArrayList<ManualCategory>(array.length())
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            val id = json.optString("id", "")
            val name = json.optString("name", "")
            if (id.isBlank() || name.isBlank()) continue
            categories += ManualCategory(
                id = id,
                name = name,
                appKeys = stringList(json.optJSONArray("appKeys")).filter { it.isNotBlank() }.toSet(),
            )
        }
        return categories
    }

    private fun stringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val result = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotEmpty()) result += value
        }
        return result
    }
}
