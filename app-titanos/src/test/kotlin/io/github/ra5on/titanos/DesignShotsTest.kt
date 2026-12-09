package io.github.ra5on.titanos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.ra5on.titanos.files.FilesHomeScreen
import io.github.ra5on.titanos.files.RootsState
import io.github.ra5on.titanos.home.DOCK_FILES
import io.github.ra5on.titanos.home.DOCK_HOME
import io.github.ra5on.titanos.home.DockChoice
import io.github.ra5on.titanos.home.HomeDockSettingsPage
import io.github.ra5on.titanos.home.HomeScreen
import io.github.ra5on.titanos.home.HomeState
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.visiblePrograms
import io.github.ra5on.titanos.model.FileRoot
import io.github.ra5on.titanos.model.Volume
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.TabBar
import io.github.ra5on.titanos.ui.components.TabItem
import io.github.ra5on.titanos.ui.theme.TitanGlass
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/**
 * Bildtests des neuen Designs 1.04 (PLAN §148 C/D): Transparenz (Liquid ab
 * Werk; Unschärfe und Lichtbrechung zeichnet die Testumgebung nicht, nur
 * Tönung und Lichtkante), Leiste Start · Apps · Dateien · Konto unten bzw.
 * quer links, Reiter „Apps“, gruppierte Listen. Dunkel und hell.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xhdpi")
class DesignShotsTest {
    @Before
    fun setUp() {
        Locale.setDefault(Locale.GERMANY)
        TitanGlass.clear()
    }

    private val home = HomeState(
        hostname = "nas",
        loading = false,
        volumes = listOf(Volume("Data", "raid1", "btrfs", "ok", true, 8_000_000_000_000, 4_100_000_000_000)),
        uptimeSeconds = 3 * 86_400 + 5_000,
        programs = visiblePrograms("owner", mapOf("mail" to true, "calendar" to true, "contacts" to true)),
    )

    private fun shot(name: String, content: @Composable () -> Unit) {
        for (dark in listOf(true, false)) {
            captureRoboImage("build/outputs/roborazzi/design/$name-${if (dark) "dunkel" else "hell"}.png") {
                TitanTheme(dark = dark, glass = true) { Box(Modifier.fillMaxSize()) { content() } }
            }
        }
    }

    @Composable
    private fun Bar(selected: String, vertical: Boolean = false) {
        TabBar(
            listOf(
                TabItem("start", stringResource(UiR.string.ui_nav_home), TitanIcons.home),
                TabItem("apps", stringResource(UiR.string.ui_nav_apps), TitanIcons.grid),
                TabItem("files", stringResource(UiR.string.ui_nav_files), TitanIcons.folder),
                TabItem("account", stringResource(UiR.string.ui_nav_account), TitanIcons.user, note = "Neue Version 1.05"),
            ),
            selected,
            {},
            vertical = vertical,
        )
    }

    @Composable
    private fun Shell(selected: String, content: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            Bar(selected)
        }
    }

    @Test
    fun d01_start() = shot("01-start") {
        Shell("start") { HomeScreen(home, PhonePrefs(), null, {}, {}, {}, {}, {}, {}, Modifier.fillMaxSize(), title = "nas", photos = "12 418 gesichert", wiggle = false, showMenu = false) }
    }

    @Test
    @Config(qualifiers = "de-w915dp-h412dp-land-xhdpi")
    fun d02_start_quer() = shot("02-start-quer") {
        Row(Modifier.fillMaxSize()) {
            Bar("start", vertical = true)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                HomeScreen(home, PhonePrefs(), null, {}, {}, {}, {}, {}, {}, Modifier.fillMaxSize(), title = "nas", photos = "12 418 gesichert", wiggle = false, showMenu = false)
            }
        }
    }

    @Test
    fun d03_apps() = shot("03-apps") {
        Shell("apps") {
            AppsTab(
                programs = io.github.ra5on.titanos.home.homePrograms(home.programs),
                docker = listOf(AppsEntry("docker:immich", "Immich", true), AppsEntry("docker:jellyfin", "Jellyfin", true), AppsEntry("docker:paperless", "Paperless", false)),
                vms = listOf(AppsEntry("win11", "Windows 11 Büro", false), AppsEntry("debian", "Debian", true)),
                canDocker = true, canVms = true,
                onProgram = {}, onDocker = {}, onVm = {}, load = { true to true },
            )
        }
    }

    private fun root(name: String, free: Long, total: Long) =
        FileRoot("share/$name", name, "share", writable = true, recycle = true, recycleDays = 30, totalBytes = total, freeBytes = free)

    @Test
    fun d04_dateien() = shot("04-dateien") {
        Shell("files") {
            FilesHomeScreen(
                RootsState(listOf(root("Documents", 3_900_000_000_000, 8_000_000_000_000), root("Media", 3_900_000_000_000, 8_000_000_000_000), root("Projects", 400_000_000_000, 1_000_000_000_000))),
                running = 1, finished = 4, offlineSummary = "3 Ordner, 14 Dateien · 1,2 GB", onRoot = {}, onTransfers = {}, onOffline = {}, onSearch = {}, onTrash = {}, onJobs = {}, bottomBar = {},
            )
        }
    }

    @Test
    fun d05_einstellungen() = shot("05-startbildschirm-und-leiste") {
        Shell("account") {
            HomeDockSettingsPage(
                PhonePrefs(),
                listOf(DockChoice(DOCK_HOME, "Start", TitanIcons.home), DockChoice(DOCK_FILES, "Dateien", TitanIcons.folder)),
                onNas = true, onChange = {}, onEdit = {}, onBack = {},
            )
        }
    }
}
