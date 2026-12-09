package io.github.ra5on.titanos.update

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.ui.theme.TitanTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "de-w360dp-h640dp")
class UpdatePanelTest {
    @get:Rule val compose = createComposeRule()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @After fun reset() {
        UpdateState.step = UpdateStep.Idle
        InstallFailureStore(app, AppKind.TitanOS).clear()
    }

    @Test fun errorAndStatusAreVisibleAtTheButtonBeforeLongReleaseNotes() {
        val notes = List(80) { "Änderung $it" }.joinToString("\n")
        val release = AppRelease("v1.15.0", "1.15", 115, false, notes, emptyMap(), null, emptyMap())
        val status = PackageInstaller.STATUS_FAILURE_STORAGE
        InstallReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, status)
            .putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "Testmeldung"))
        compose.setContent {
            TitanTheme(dark = true) {
                Column(Modifier.verticalScroll(rememberScrollState())) { UpdatePanel(UpdateState.step, release, null) }
            }
        }
        compose.onNodeWithText(app.getString(R.string.upd_install)).assertIsDisplayed()
        val message = compose.onNodeWithText("Testmeldung", substring = true)
        message.assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.upd_install_status, status), substring = true).assertIsDisplayed()
        val notesTop = compose.onNodeWithText(notes).fetchSemanticsNode().positionInRoot.y
        assertTrue(message.fetchSemanticsNode().positionInRoot.y < notesTop)
    }

    @Test fun pendingWithoutNotificationOrCatalogOpensOnlyFromVisibleButton() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val confirm = Intent("lab.CONFIRM", Uri.parse("lab://session/42")).putExtra("marker", 42)
        InstallReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            .putExtra(Intent.EXTRA_INTENT, confirm))
        val pending = UpdateState.step as UpdateStep.NeedsConfirm
        assertNull(UpdateRunner.start { error("duplicate install") })
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(app.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
        compose.setContent { TitanTheme(dark = true) { Column { UpdatePanel(UpdateState.step, null, null) } } }
        compose.onNodeWithText(app.getString(R.string.upd_open_confirmation)).assertIsDisplayed().performClick()
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(confirm.action, opened.action)
        assertEquals(confirm.data, opened.data)
        assertEquals(42, opened.getIntExtra("marker", -1))
        assertSame(pending, UpdateState.step)
        compose.runOnIdle {
            InstallReceiver().onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS))
            pending.open(app)
            assertNull(shadowOf(app).nextStartedActivity)
        }
    }
}
