package io.github.ra5on.titanos.workspace

import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.ui.theme.TitanTheme
import kotlinx.coroutines.MainScope
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w1280dp-h800dp-mdpi", sdk = [35])
class WorkspaceDockOpacityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun appliesDockOpacityWithGlass() = compareOpacity(true)
    @Test fun flatDockStaysOpaque() = compareOpacity(false)

    private fun compareOpacity(glass: Boolean) {
        val settings = WorkspaceSettings(ApplicationProvider.getApplicationContext())
        val state = WorkspaceState(null, settings, "fixture", { "owner" }, MainScope())
        val initial = DesktopPrefs(widgets = emptyList(), dock = Dock(opacity = 30))
        state.store.preset(initial)
        compose.setContent {
            TitanTheme(dark = true, glass = glass) { Workspace(state, program = { _, _ -> }, live = false) }
        }
        fun pixels(): IntArray {
            val image = compose.onNodeWithContentDescription("Dock").captureToImage()
            return IntArray(image.width * image.height).also { image.readPixels(it) }
        }
        val low = pixels()
        assertTrue("Prüfbild muss Dockinhalt enthalten", low.toSet().size > 5)
        compose.runOnIdle { state.store.preset(initial.copy(dock = initial.dock.copy(opacity = 100))) }
        val high = pixels()
        assertEquals(low.size, high.size)
        val different = low.indices.count { low[it] != high[it] }
        assertTrue("Geänderte Dock-Pixel bei 30 und 100 Prozent: " + different + " von " + low.size, (different > 0) == glass)
    }
}
