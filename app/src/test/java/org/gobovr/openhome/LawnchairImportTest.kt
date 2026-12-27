package org.gobovr.openhome

import org.gobovr.openhome.data.HomeItem
import org.gobovr.openhome.data.HomePage
import org.gobovr.openhome.data.InMemoryStorage
import org.gobovr.openhome.data.ItemType
import org.gobovr.openhome.data.LauncherJson
import org.gobovr.openhome.data.LauncherRepository
import org.gobovr.openhome.imports.LawnchairArchive
import org.gobovr.openhome.imports.LawnchairFavorite
import org.gobovr.openhome.imports.LawnchairImportException
import org.gobovr.openhome.imports.LawnchairPlanner
import org.gobovr.openhome.imports.LawnchairPrefsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LawnchairImportTest {
    private fun fixture(): ByteArray {
        val stream = javaClass.getResourceAsStream("/lawnchair-sample-backup.zip")
        assertNotNull("test fixture is missing", stream)
        return stream!!.use { it.readBytes() }
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readsAnonymizedFixtureAndItsPreferences() {
        val archive = LawnchairArchive.read(fixture().inputStream())
        assertTrue(archive.launcherDb.isNotEmpty())

        val backup = LawnchairPrefsParser.parse(archive)
        assertEquals(4, backup.gridColumns)
        assertEquals(6, backup.gridRows)
        assertEquals(listOf(0, 1), backup.screenOrder)
        assertEquals("com.example.iconpack", backup.iconPackPackage)
        assertEquals(listOf("com.example.secret/.SecretActivity"), backup.hiddenApps)
        assertEquals("amirz.aidlbridge", backup.feedProvider)
        assertEquals(false, backup.themedIcons)
        assertEquals("google", backup.smartspaceMode)
    }

    @Test
    fun rejectsFilesThatAreNotLawnchairBackups() {
        try {
            LawnchairArchive.read("hello, not a zip".toByteArray().inputStream())
            fail("expected an import error")
        } catch (e: LawnchairImportException) {
            assertTrue(e.message!!.contains("not a zip"))
        }

        try {
            LawnchairArchive.read(zipOf("info.pb" to byteArrayOf(1, 2, 3)).inputStream())
            fail("expected an import error")
        } catch (e: LawnchairImportException) {
            assertTrue(e.message!!.contains("launcher.db is missing"))
        }

        try {
            LawnchairArchive.read(zipOf("launcher.db" to "not sqlite at all, just text".toByteArray()).inputStream())
            fail("expected an import error")
        } catch (e: LawnchairImportException) {
            assertTrue(e.message!!.contains("not a valid database"))
        }
    }

    @Test
    fun acceptsEntriesInsideASubfolder() {
        val db = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(64)
        val archive = LawnchairArchive.read(
            zipOf(
                "gobo-launcher/launcher.db" to db,
                "gobo-launcher/info.pb" to byteArrayOf(0x3a, 0x07, 0x0a, 0x03, '4'.code.toByte(), ','.code.toByte(), '6'.code.toByte(), 0x10, 0x04),
            ).inputStream(),
        )
        val backup = LawnchairPrefsParser.parse(archive)
        assertEquals(4, backup.gridColumns)
        assertEquals(6, backup.gridRows)
    }

    @Test
    fun parsesGridNameAndClampsNothingInParser() {
        assertEquals(4 to 6, LawnchairPrefsParser.parseGridPair("4,6"))
        assertEquals(4 to 6, LawnchairPrefsParser.parseGridName("4_by_6"))
        assertEquals(null, LawnchairPrefsParser.parseGridPair("0,99"))
        assertEquals(null, LawnchairPrefsParser.parseGridName("not a grid"))
    }

    private val installed = mapOf(
        "com.example.notes/com.example.notes.MainActivity" to "Notes",
        "com.example.maps/com.example.maps.MapActivity" to "Maps",
        "com.example.calc/com.example.calc.CalcActivity" to "Calc",
        "com.example.clock/com.example.clock.ClockActivity" to "Clock",
        "com.example.phone/com.example.phone.DialerActivity" to "Phone",
        "com.example.mail/com.example.mail.MailActivity" to "Mail",
        "com.example.secret/com.example.secret.SecretActivity" to "Secret",
    )

    private fun intent(pkg: String, component: String) =
        "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;package=$pkg;component=$component;end"

    private fun sampleFavorites(): List<LawnchairFavorite> = listOf(
        LawnchairFavorite(1, "Notes", intent("com.example.notes", "com.example.notes/.MainActivity"), -100, 0, 0, 0, 1, 1, 0, null, 0),
        LawnchairFavorite(2, "Maps", intent("com.example.maps", "com.example.maps/com.example.maps.MapActivity"), -100, 0, 2, 2, 1, 1, 0, null, 0),
        LawnchairFavorite(3, "Tools", null, -100, 0, 0, 5, 1, 1, 2, null, 0),
        LawnchairFavorite(4, null, null, -100, 0, 1, 2, 2, 1, 4, "com.example.widget/com.example.widget.TimerWidget", 0),
        LawnchairFavorite(5, null, null, -100, 1, 0, 0, 4, 3, 4, "com.example.widget/com.example.widget.BigWidget", 0),
        LawnchairFavorite(6, "Calc", intent("com.example.calc", "com.example.calc/.CalcActivity"), 3, 0, 0, 0, 1, 1, 0, null, 0),
        LawnchairFavorite(7, "Clock", intent("com.example.clock", "com.example.clock/.ClockActivity"), 3, 0, 1, 0, 1, 1, 0, null, 1),
        LawnchairFavorite(8, "Phone", intent("com.example.phone", "com.example.phone/.DialerActivity"), -101, 0, 0, 0, 1, 1, 0, null, 1),
        LawnchairFavorite(9, "Mail", intent("com.example.mail", "com.example.mail/.MailActivity"), -101, 0, 1, 0, 1, 1, 0, null, 0),
        LawnchairFavorite(10, "Gone", intent("com.example.gone", "com.example.gone/.GoneActivity"), -100, 0, 3, 0, 1, 1, 0, null, 0),
        LawnchairFavorite(11, "Hidden", intent("com.example.hidden", "com.example.hidden/.SecretActivity"), -100, 0, 3, 1, 1, 1, 0, null, 0),
    )

    private fun plan(iconPackAvailable: Boolean = true) = LawnchairPlanner.plan(
        backup = LawnchairPrefsParser.parse(LawnchairArchive.read(fixture().inputStream())),
        favorites = sampleFavorites(),
        installed = installed,
        widgetLabels = mapOf("com.example.widget/com.example.widget.TimerWidget" to "Timer"),
        iconPackAvailable = iconPackAvailable,
        iconPackLabel = "Example Icons",
        currentHidden = emptySet(),
    )

    @Test
    fun plansPagesFoldersDockWidgetsAndMissingItems() {
        val result = plan()
        assertEquals(4, result.gridColumns)
        assertEquals(6, result.gridRows)
        assertEquals(2, result.pages.size)

        val page0 = result.pages[0].items
        val notes = page0.first { it.componentKey == "com.example.notes/com.example.notes.MainActivity" }
        assertEquals(ItemType.APP, notes.type)
        assertEquals(0, notes.x)
        assertEquals(0, notes.y)
        val maps = page0.first { it.componentKey == "com.example.maps/com.example.maps.MapActivity" }
        assertEquals(2, maps.x)
        assertEquals(2, maps.y)

        val folder = page0.first { it.isFolder }
        assertEquals("Tools", folder.label)
        assertEquals(0, folder.x)
        assertEquals(5, folder.y)
        assertEquals(
            listOf("com.example.calc/com.example.calc.CalcActivity", "com.example.clock/com.example.clock.ClockActivity"),
            folder.folderApps,
        )
        assertEquals(1, result.folders.size)
        assertEquals(2, result.appsPlaced)
        assertTrue("page 2 stays empty because its only item was a widget", result.pages[1].items.isEmpty())

        assertEquals(
            listOf("com.example.phone/com.example.phone.DialerActivity", "com.example.mail/com.example.mail.MailActivity"),
            result.dock,
        )

        assertEquals(2, result.widgetsSkipped.size)
        val timer = result.widgetsSkipped.first { it.provider.contains("TimerWidget") }
        assertEquals("Timer", timer.label)
        assertEquals(2, timer.spanX)
        assertEquals(1, timer.spanY)
        assertEquals(1, timer.page)
        assertEquals(1, timer.cellX)
        assertEquals(2, timer.cellY)

        val notFoundLabels = result.notFound.map { it.label }
        assertTrue("missing app is reported", notFoundLabels.contains("Gone"))
        assertTrue("missing folder app is reported", notFoundLabels.contains("Hidden"))

        assertEquals(setOf("com.example.secret/com.example.secret.SecretActivity"), result.hiddenApps)
        assertEquals("com.example.iconpack", result.iconPackPackage)
        assertTrue(result.settingsApplied.any { it.startsWith("Grid 4 × 6") })
        assertTrue(result.settingsSkipped.any { it.contains("Feed provider") })
        assertTrue(result.settingsSkipped.any { it.contains("smartspace") || it.contains("At a Glance") })
    }

    @Test
    fun reportsIconPackSkippedWhenNotInstalled() {
        val result = plan(iconPackAvailable = false)
        assertEquals(null, result.iconPackPackage)
        assertTrue(result.settingsSkipped.any { it.contains("Icon pack") && it.contains("Example Icons") })
    }

    @Test
    fun packageFallbackFindsAppWhenActivityNameChanged() {
        val rows = listOf(
            LawnchairFavorite(1, "Notes", intent("com.example.notes", "com.example.notes/.Renamed"), -100, 0, 0, 0, 1, 1, 0, null, 0),
        )
        val result = LawnchairPlanner.plan(
            backup = LawnchairPrefsParser.parse(LawnchairArchive.read(fixture().inputStream())),
            favorites = rows,
            installed = installed,
            widgetLabels = emptyMap(),
            iconPackAvailable = true,
            iconPackLabel = "Example Icons",
            currentHidden = emptySet(),
        )
        assertEquals(1, result.appsPlaced)
        assertEquals(
            "com.example.notes/com.example.notes.MainActivity",
            result.pages[0].items.single().componentKey,
        )
    }

    @Test
    fun hiddenAppProfileSuffixIsStrippedAndMerged() {
        val backup = org.gobovr.openhome.imports.LawnchairBackup(
            gridColumns = 5,
            gridRows = 5,
            screenOrder = emptyList(),
            iconPackPackage = null,
            hiddenApps = listOf("com.example.secret/com.example.secret.SecretActivity#0"),
            themedIcons = true,
            feedProvider = null,
            dockSearchProvider = "duckduckgo",
            smartspaceMode = null,
            doubleTapHandler = "{\"type\":\"noOp\"}",
            searchAlgorithm = "appSearch",
            hotseatMode = null,
        )
        val result = LawnchairPlanner.plan(
            backup = backup,
            favorites = emptyList(),
            installed = installed,
            widgetLabels = emptyMap(),
            iconPackAvailable = false,
            iconPackLabel = null,
            currentHidden = emptySet(),
        )
        assertEquals(setOf("com.example.secret/com.example.secret.SecretActivity"), result.hiddenApps)
        assertEquals(1, result.pages.size)
        assertEquals(0, result.pages[0].items.size)
        assertTrue(result.settingsSkipped.any { it.contains("Themed icons") })
        assertTrue(result.settingsApplied.any { it.contains("DuckDuckGo") })
    }

    @Test
    fun gridOutsideSupportedRangeIsClampedAndReported() {
        val backup = org.gobovr.openhome.imports.LawnchairBackup(
            gridColumns = 7,
            gridRows = 7,
            screenOrder = emptyList(),
            iconPackPackage = null,
            hiddenApps = emptyList(),
            themedIcons = null,
            feedProvider = null,
            dockSearchProvider = null,
            smartspaceMode = null,
            doubleTapHandler = null,
            searchAlgorithm = null,
            hotseatMode = null,
        )
        val result = LawnchairPlanner.plan(
            backup, emptyList(), installed, emptyMap(), false, null, emptySet(),
        )
        assertEquals(6, result.gridColumns)
        assertEquals(6, result.gridRows)
        assertTrue(result.settingsApplied.any { it.contains("adjusted") })
    }

    @Test
    fun repositoryImportReplacesLayoutAtomicallyAndPersistsFolders() {
        val storage = InMemoryStorage()
        val repo = LauncherRepository(storage) { "id" }
        repo.addAppToPage("com.old.app/.Main", "Old")
        repo.addDockApp("com.old.app/.Main")
        repo.setAppHidden("com.old.hidden/.Main", true)

        val imported = plan()
        assertTrue(
            repo.importLayout(
                pages = imported.pages,
                dock = imported.dock,
                gridColumns = imported.gridColumns,
                gridRows = imported.gridRows,
                iconPackPackage = imported.iconPackPackage,
                applyIconPack = true,
                hiddenApps = imported.hiddenApps,
            ),
        )
        assertEquals(2, repo.state.pages.size)
        assertEquals(4, repo.state.settings.gridColumns)
        assertEquals(6, repo.state.settings.gridRows)
        assertEquals("com.example.iconpack", repo.state.settings.iconPackPackage)
        assertEquals(imported.dock, repo.state.dock)
        assertTrue(repo.state.settings.hiddenApps.contains("com.old.hidden/.Main"))
        assertTrue(repo.state.settings.hiddenApps.contains("com.example.secret/com.example.secret.SecretActivity"))
        assertTrue(repo.state.pages[0].items.any { it.isFolder && it.folderApps.size == 2 })
        assertTrue(repo.state.pages[0].items.none { it.componentKey == "com.old.app/.Main" })
        assertTrue(repo.state.dockSeeded)
        assertEquals(0, repo.currentPage)

        // Saved as JSON and read back by a new repository instance (app restart).
        val raw = storage.getString(LauncherRepository.STORAGE_KEY)
        val decoded = LauncherJson.decode(raw)
        assertNotNull(decoded)
        val folder = decoded!!.pages[0].items.first { it.isFolder }
        assertEquals(listOf("com.example.calc/com.example.calc.CalcActivity", "com.example.clock/com.example.clock.ClockActivity"), folder.folderApps)
        val reopened = LauncherRepository(storage) { "id2" }
        assertEquals(2, reopened.state.pages.size)
        assertTrue(reopened.state.pages[0].items.any { it.isFolder })
    }

    @Test
    fun repositoryRejectsInvalidGridWithoutChangingState() {
        val repo = LauncherRepository(InMemoryStorage()) { "id" }
        repo.addAppToPage("com.keep/.Main", "Keep")
        val before = LauncherJson.encode(repo.state)
        assertFalse(repo.importLayout(listOf(HomePage()), emptyList(), 7, 4, null, false, emptySet()))
        assertFalse(repo.importLayout(emptyList(), emptyList(), 5, 5, null, false, emptySet()))
        assertEquals(before, LauncherJson.encode(repo.state))
    }

    @Test
    fun folderItemSurvivesJsonRoundTrip() {
        val state = HomePage(
            listOf(
                HomeItem(
                    id = "f1",
                    type = ItemType.FOLDER,
                    x = 1,
                    y = 2,
                    label = "Games",
                    folderApps = listOf("com.a/.A", "com.b/.B"),
                ),
            ),
        )
        val json = LauncherJson.encode(
            org.gobovr.openhome.data.LauncherState(pages = listOf(state)),
        )
        val decoded = LauncherJson.decode(json)!!.pages[0].items.single()
        assertEquals(ItemType.FOLDER, decoded.type)
        assertEquals(listOf("com.a/.A", "com.b/.B"), decoded.folderApps)
    }
}
