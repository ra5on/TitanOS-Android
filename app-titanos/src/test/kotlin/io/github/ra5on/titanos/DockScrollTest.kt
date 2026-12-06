package io.github.ra5on.titanos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.ra5on.titanos.home.DOCK_PAGES
import io.github.ra5on.titanos.home.LABELS_SELECTED
import io.github.ra5on.titanos.home.PhoneDock
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockGeometry
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Fließendes Dock (1.08): zwölf Plätze, Start angeheftet, sechs auf einmal,
 * große Symbole. Wischen bringt hintere Plätze ins Bild, Ablegen zählt den
 * Scrollstand mit; dazu Bilder hell und dunkel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w412dp-h915dp-xxhdpi")
class DockScrollTest {
    @get:Rule val ui = createComposeRule()

    private val icons = listOf(TitanIcons.folder, TitanIcons.photo, TitanIcons.bell, TitanIcons.docker, TitanIcons.mail, TitanIcons.cal, TitanIcons.user, TitanIcons.hdd, TitanIcons.monitor, TitanIcons.gear, TitanIcons.shield)
    private val names = listOf("Dateien", "Fotos", "Mitteilungen", "Docker", "Mail", "Kalender", "Kontakte", "Speicher", "VMs", "Einstellungen", "Sicherheit")
    private val items = listOf(DockItem("app:home", "Start", TitanIcons.home)) + names.mapIndexed { i, n -> DockItem("app:x$i", n, icons[i]) }

    @Test
    fun scrollsAndDropsWithPinnedStart() {
        val geometry = DockGeometry()
        val style = dockStyle(PhoneDock(perView = 6, size = "l", pinHome = true))
        ui.setContent {
            TitanTheme(dark = true) {
                Box(Modifier.fillMaxSize()) {
                    DockBar(items, "app:home", labels = true, onSelect = {}, modifier = Modifier.align(Alignment.BottomCenter), geometry = geometry, style = style)
                }
            }
        }
        ui.waitForIdle()
        assertTrue(geometry.scrolling)
        assertTrue(geometry.pinned)
        // TalkBack sagt, welche Plätze zu sehen sind.
        ui.onNodeWithContentDescription("Dock").assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.StateDescription))
        assertEquals(0f, geometry.scrolled)
        // Hinten liegt „Sicherheit“ noch außerhalb; nach dem Wischen ist sie zu sehen, Start bleibt stehen.
        val last = ui.onNodeWithContentDescription("Sicherheit")
        assertFalse(runCatching { last.assertIsDisplayed() }.isSuccess)
        ui.onNodeWithContentDescription("Dateien").performTouchInput { swipeLeft(startX = right - 2f, endX = left - 900f, durationMillis = 250) }
        ui.waitForIdle()
        last.assertIsDisplayed()
        ui.onNodeWithContentDescription("Start").assertIsDisplayed()
        assertTrue(geometry.scrolled > 0f)
        // Ablegen auf dem angehefteten Start legt dahinter ab; rechts zählt der Scrollstand.
        val r = geometry.rect
        assertEquals(1, geometry.slotAt(Offset(r.left + 5f, r.center.y), 0f))
        val right = geometry.slotAt(Offset(r.right - 5f, r.center.y), 0f)!!
        assertTrue("rechts nach dem Scrollen: $right", right >= 8)
    }

    @Test
    fun pictures() {
        for (dark in listOf(true, false)) {
            for ((name, dock) in listOf(
                "dock-fliessend" to PhoneDock(),
                "dock-fliessend-start-gross" to PhoneDock(perView = 6, size = "l", pinHome = true, labelMode = LABELS_SELECTED),
                "dock-seiten" to PhoneDock(scroll = DOCK_PAGES),
            )) {
                captureRoboImage("build/outputs/roborazzi/$name-${if (dark) "dunkel" else "hell"}.png") {
                    TitanTheme(dark = dark) {
                        Box(Modifier.fillMaxSize()) {
                            DockBar(items, "app:x1", labels = true, onSelect = {}, modifier = Modifier.align(Alignment.BottomCenter), style = dockStyle(dock))
                        }
                    }
                }
            }
        }
    }
}
