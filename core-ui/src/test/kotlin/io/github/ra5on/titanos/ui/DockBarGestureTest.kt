package io.github.ra5on.titanos.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "de-w390dp-h844dp-xhdpi")
class DockBarGestureTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun longPressDragEntersEditWithoutOpeningTheApp() {
        var edits = 0
        var opened = false
        var reordered: String? = null
        ui.setContent {
            var editing by remember { mutableStateOf(false) }
            TitanTheme(dark = false) {
                DockBar(
                    listOf(DockItem("app:home", "Start", TitanIcons.home), DockItem("docker:immich", "Immich", TitanIcons.docker)),
                    selected = null, labels = true, onSelect = { opened = true },
                    editing = editing, onEdit = { edits++; editing = true },
                    onReorder = { key, _ -> reordered = key },
                    onRemove = {},
                )
            }
        }
        ui.onNodeWithContentDescription("Immich").performTouchInput {
            down(center)
            advanceEventTime(750)
            moveBy(Offset(-35f, 0f))
            moveBy(Offset(-60f, 0f))
            up()
        }
        ui.runOnIdle {
            assertFalse(opened)
            assertEquals(1, edits)
            assertEquals("docker:immich", reordered)
        }
    }
}
