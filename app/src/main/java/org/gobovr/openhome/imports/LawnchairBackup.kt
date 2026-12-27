package org.gobovr.openhome.imports

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/** A plain, user-readable import error. The message goes straight into the dialog. */
class LawnchairImportException(message: String) : Exception(message)

/** Raw files read from a Lawnchair backup zip. Only the files OpenHome needs are kept. */
data class LawnchairArchiveData(
    val launcherDb: ByteArray,
    val prefsXml: String?,
    val prefsPb: ByteArray?,
    val infoPb: ByteArray?,
)

/** Preferences read from the backup that OpenHome knows how to map or report. */
data class LawnchairBackup(
    val gridColumns: Int?,
    val gridRows: Int?,
    val screenOrder: List<Int>,
    val iconPackPackage: String?,
    val hiddenApps: List<String>,
    val themedIcons: Boolean?,
    val feedProvider: String?,
    val dockSearchProvider: String?,
    val smartspaceMode: String?,
    val doubleTapHandler: String?,
    val searchAlgorithm: String?,
    val hotseatMode: String?,
)

/**
 * Reads a Lawnchair backup zip (.lawnchairbackup or .zip) in memory. Entries can be at the zip
 * root or inside one folder. The screenshot, wallpapers and any other files are ignored.
 */
object LawnchairArchive {
    const val MAX_DB_BYTES = 16 * 1024 * 1024
    const val MAX_PREFS_BYTES = 1024 * 1024

    fun read(input: InputStream): LawnchairArchiveData {
        var db: ByteArray? = null
        var xml: String? = null
        var pb: ByteArray? = null
        var info: ByteArray? = null
        try {
            val buffered = BufferedInputStream(input)
            buffered.mark(4)
            val magic = ByteArray(4)
            val count = buffered.read(magic)
            buffered.reset()
            val isZip = count == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() &&
                ((magic[2].toInt() == 3 && magic[3].toInt() == 4) ||
                    (magic[2].toInt() == 5 && magic[3].toInt() == 6) ||
                    (magic[2].toInt() == 7 && magic[3].toInt() == 8))
            if (!isZip) {
                throw LawnchairImportException(
                    "This file is not a zip archive. Pick a Lawnchair backup (.lawnchairbackup or .zip).",
                )
            }
            ZipInputStream(buffered).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    val name = entry.name.substringAfterLast('/').lowercase(Locale.ROOT)
                    when (name) {
                        "launcher.db" -> if (db == null) db = readLimited(zip, MAX_DB_BYTES, "launcher.db")
                        "com.android.launcher3.prefs.xml" -> if (xml == null) {
                            xml = readLimited(zip, MAX_PREFS_BYTES, name).toString(Charsets.UTF_8)
                        }
                        "preferences.preferences_pb" -> if (pb == null) {
                            pb = readLimited(zip, MAX_PREFS_BYTES, name)
                        }
                        "info.pb" -> if (info == null) info = readLimited(zip, MAX_PREFS_BYTES, name)
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: LawnchairImportException) {
            throw e
        } catch (_: Exception) {
            throw LawnchairImportException(
                "This file is not a zip archive, or it is damaged. Pick a Lawnchair backup " +
                    "(.lawnchairbackup or .zip).",
            )
        }
        val dbBytes = db ?: throw LawnchairImportException(
            "This zip is not a Lawnchair backup: launcher.db is missing.",
        )
        if (dbBytes.size < 16 || !startsWithSqliteHeader(dbBytes)) {
            throw LawnchairImportException("launcher.db is not a valid database file.")
        }
        return LawnchairArchiveData(dbBytes, xml, pb, info)
    }

    private fun readLimited(input: InputStream, limit: Int, label: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            total += count
            if (total > limit) {
                throw LawnchairImportException("$label in this backup is too large to import.")
            }
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun startsWithSqliteHeader(bytes: ByteArray): Boolean {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        if (bytes.size < header.size) return false
        for (i in header.indices) {
            if (bytes[i] != header[i]) return false
        }
        return true
    }
}

/** Parses the settings files in a backup into a [LawnchairBackup]. Missing files are fine. */
object LawnchairPrefsParser {
    private val stringPref = Regex("""<string\s+name="([^"]+)"\s*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    private val intPref = Regex("""<int\s+name="([^"]+)"\s+value="(-?\d+)"\s*/>""")
    private val boolPref = Regex("""<boolean\s+name="([^"]+)"\s+value="(true|false)"\s*/>""")

    fun parse(data: LawnchairArchiveData): LawnchairBackup {
        val xmlStrings = HashMap<String, String>()
        data.prefsXml?.let { xml ->
            for (match in stringPref.findAll(xml)) {
                xmlStrings[match.groupValues[1]] = unescapeXml(match.groupValues[2])
            }
        }
        val xmlInts = HashMap<String, Int>()
        data.prefsXml?.let { xml ->
            for (match in intPref.findAll(xml)) {
                match.groupValues[2].toIntOrNull()?.let { xmlInts[match.groupValues[1]] = it }
            }
        }
        val xmlBools = HashMap<String, Boolean>()
        data.prefsXml?.let { xml ->
            for (match in boolPref.findAll(xml)) {
                xmlBools[match.groupValues[1]] = match.groupValues[2].toBoolean()
            }
        }
        val proto = data.prefsPb?.let { ProtoPrefs.parse(it) } ?: ProtoPrefs()

        val infoGrid = data.infoPb?.let { parseInfoGrid(it) }
        val xmlGrid = parseGridPair(xmlStrings["migration_src_workspace_size"])
            ?: parseGridName(xmlStrings["idp_grid_name"])
        val grid = infoGrid ?: xmlGrid

        val screenOrder = xmlStrings["workspace_screen_order"]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.distinct()
            .orEmpty()

        val hidden = LinkedHashSet<String>()
        proto.stringSets["hidden_apps"]?.let { hidden += it }
        proto.strings["hidden_apps"]?.let { hidden += it }

        val themed = when {
            proto.bools.containsKey("themed_icons") -> proto.bools["themed_icons"]
            xmlBools.containsKey("themed_icons") -> xmlBools["themed_icons"]
            else -> null
        }

        return LawnchairBackup(
            gridColumns = grid?.first,
            gridRows = grid?.second,
            screenOrder = screenOrder,
            iconPackPackage = xmlStrings["pref_iconPackPackage"]?.trim()?.takeIf { it.isNotEmpty() },
            hiddenApps = hidden.map { it.trim() }.filter { it.isNotEmpty() },
            themedIcons = themed,
            feedProvider = xmlStrings["pref_feedProvider"]?.trim()?.takeIf { it.isNotEmpty() },
            dockSearchProvider = proto.strings["dock_search_bar_provider"]?.trim()?.takeIf { it.isNotEmpty() },
            smartspaceMode = proto.strings["smartspace_mode"]?.trim()?.takeIf { it.isNotEmpty() },
            doubleTapHandler = proto.strings["double_tap_gesture_handler"]?.trim()?.takeIf { it.isNotEmpty() },
            searchAlgorithm = proto.strings["search_algorithm"]?.trim()?.takeIf { it.isNotEmpty() },
            hotseatMode = proto.strings["hotseat_mode"]?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /** info.pb: field 7 is a small message whose field 1 is the grid text, for example "4,6". */
    private fun parseInfoGrid(bytes: ByteArray): Pair<Int, Int>? {
        val fields = ProtoWire.fields(bytes) ?: return null
        for (field in fields) {
            if (field.number == 7 && field.wire == ProtoWire.WIRE_BYTES) {
                val nested = field.bytes ?: continue
                val inner = ProtoWire.fields(nested) ?: continue
                for (sub in inner) {
                    if (sub.number == 1 && sub.wire == ProtoWire.WIRE_BYTES) {
                        val text = sub.bytes?.toString(Charsets.UTF_8) ?: continue
                        parseGridPair(text)?.let { return it }
                    }
                }
            }
        }
        return null
    }

    /** "4,6" means 4 columns and 6 rows. Values outside 1..12 are rejected as garbage. */
    fun parseGridPair(text: String?): Pair<Int, Int>? {
        val parts = text?.split(',')?.map { it.trim() } ?: return null
        if (parts.size != 2) return null
        val columns = parts[0].toIntOrNull() ?: return null
        val rows = parts[1].toIntOrNull() ?: return null
        if (columns !in 1..12 || rows !in 1..12) return null
        return columns to rows
    }

    /** "4_by_6" means 4 columns and 6 rows. */
    fun parseGridName(text: String?): Pair<Int, Int>? {
        val match = Regex("""(\d+)_by_(\d+)""").find(text ?: return null) ?: return null
        val columns = match.groupValues[1].toIntOrNull() ?: return null
        val rows = match.groupValues[2].toIntOrNull() ?: return null
        if (columns !in 1..12 || rows !in 1..12) return null
        return columns to rows
    }

    private fun unescapeXml(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
}

/** Minimal reader for Android DataStore preferences protobuf files (map<string, Value>). */
class ProtoPrefs {
    val strings: Map<String, String>
    val bools: Map<String, Boolean>
    val stringSets: Map<String, List<String>>

    constructor() {
        strings = emptyMap()
        bools = emptyMap()
        stringSets = emptyMap()
    }

    internal constructor(
        strings: Map<String, String>,
        bools: Map<String, Boolean>,
        stringSets: Map<String, List<String>>,
    ) {
        this.strings = strings
        this.bools = bools
        this.stringSets = stringSets
    }

    companion object {
        fun parse(bytes: ByteArray): ProtoPrefs {
            val strings = HashMap<String, String>()
            val bools = HashMap<String, Boolean>()
            val stringSets = HashMap<String, List<String>>()
            val root = ProtoWire.fields(bytes) ?: return ProtoPrefs(strings, bools, stringSets)
            for (entryField in root) {
                if (entryField.number != 1 || entryField.wire != ProtoWire.WIRE_BYTES) continue
                val entry = entryField.bytes ?: continue
                val entryFields = ProtoWire.fields(entry) ?: continue
                var key: String? = null
                var valueBytes: ByteArray? = null
                for (field in entryFields) {
                    if (field.number == 1 && field.wire == ProtoWire.WIRE_BYTES) {
                        key = field.bytes?.toString(Charsets.UTF_8)
                    } else if (field.number == 2 && field.wire == ProtoWire.WIRE_BYTES) {
                        valueBytes = field.bytes
                    }
                }
                val name = key ?: continue
                val valueFields = ProtoWire.fields(valueBytes ?: continue) ?: continue
                for (valueField in valueFields) {
                    when {
                        valueField.number == 1 && valueField.wire == ProtoWire.WIRE_VARINT ->
                            bools[name] = valueField.varint != 0L
                        valueField.number == 5 && valueField.wire == ProtoWire.WIRE_BYTES ->
                            strings[name] = valueField.bytes?.toString(Charsets.UTF_8) ?: ""
                        valueField.number == 6 && valueField.wire == ProtoWire.WIRE_BYTES -> {
                            val setFields = ProtoWire.fields(valueField.bytes ?: continue) ?: continue
                            val values = setFields
                                .filter { it.number == 1 && it.wire == ProtoWire.WIRE_BYTES }
                                .mapNotNull { it.bytes?.toString(Charsets.UTF_8) }
                            stringSets[name] = values
                        }
                    }
                }
            }
            return ProtoPrefs(strings, bools, stringSets)
        }
    }
}

/** Small protobuf wire-format reader. Returns null on malformed input instead of throwing. */
internal object ProtoWire {
    const val WIRE_VARINT = 0
    const val WIRE_64 = 1
    const val WIRE_BYTES = 2
    const val WIRE_32 = 5

    data class Field(val number: Int, val wire: Int, val varint: Long, val bytes: ByteArray?)

    fun fields(bytes: ByteArray): List<Field>? {
        val out = ArrayList<Field>()
        var index = 0
        try {
            while (index < bytes.size) {
                val key = readVarint(bytes, index) ?: return null
                index = key.second
                val number = (key.first ushr 3).toInt()
                val wire = (key.first and 7L).toInt()
                if (number <= 0) return null
                when (wire) {
                    WIRE_VARINT -> {
                        val value = readVarint(bytes, index) ?: return null
                        index = value.second
                        out += Field(number, wire, value.first, null)
                    }
                    WIRE_64 -> {
                        if (index + 8 > bytes.size) return null
                        index += 8
                        out += Field(number, wire, 0L, null)
                    }
                    WIRE_BYTES -> {
                        val length = readVarint(bytes, index) ?: return null
                        index = length.second
                        val len = length.first.toInt()
                        if (len < 0 || index + len > bytes.size) return null
                        out += Field(number, wire, 0L, bytes.copyOfRange(index, index + len))
                        index += len
                    }
                    WIRE_32 -> {
                        if (index + 4 > bytes.size) return null
                        index += 4
                        out += Field(number, wire, 0L, null)
                    }
                    else -> return null
                }
            }
        } catch (_: Exception) {
            return null
        }
        return out
    }

    private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var index = start
        while (index < bytes.size && shift < 64) {
            val b = bytes[index].toInt() and 0xFF
            index++
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result to index
            shift += 7
        }
        return null
    }
}
