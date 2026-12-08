package io.github.ra5on.titanos.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class OwnedDockUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun canPinAndRemoveAnOwnAppFromPhoneSettings() {
        var saved = PhonePrefs()
        ui.setContent {
            var prefs by remember { mutableStateOf(saved) }
            TitanTheme(dark = false) {
                val choices = listOf(DockChoice(DOCK_HOME, "Start", TitanIcons.home), DockChoice("docker:jellyfin", "Jellyfin", TitanIcons.docker))
                HomeDockSettingsPage(prefs, choices, onNas = true, onChange = { saved = it; prefs = it }, onEdit = {}, onBack = {})
            }
        }
        ui.onNodeWithText("Leiste wie im Web").performClick()
        ui.onNodeWithText("Programme im Dock").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Jellyfin ins Dock").performClick()
        ui.runOnIdle {
            assertEquals(BAR_DOCK, saved.dock.bar)
            assertTrue("docker:jellyfin" in saved.dock.apps)
        }
        ui.onNodeWithContentDescription("Jellyfin aus dem Dock nehmen").performClick()
        ui.runOnIdle { assertFalse("docker:jellyfin" in saved.dock.apps) }
    }
}
