package io.github.ra5on.titanos

import io.github.ra5on.titanos.compute.webText
import io.github.ra5on.titanos.workspace.WorkspaceMode
import io.github.ra5on.titanos.workspace.WorkspaceSettings
import android.content.Intent
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.ra5on.titanos.net.NasProfile
import io.github.ra5on.titanos.net.Pairing
import io.github.ra5on.titanos.net.PinnedAddress
import io.github.ra5on.titanos.ui.components.DisclaimerStore
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {
    @Test fun photosReturnsToAppsOnFreshInstall() = withFreshProfile(WorkspaceMode.Never) { app, device ->
        val apps = app.getString(io.github.ra5on.titanos.ui.R.string.ui_nav_apps)
        val photos = app.getString(io.github.ra5on.titanos.ui.R.string.ui_nav_photos)
        val search = app.getString(R.string.apps_search)
        fun tapTab() {
            val tab = device.wait(Until.findObject(By.desc(apps)), 10_000)
                ?: device.wait(Until.findObject(By.text(apps)), 5_000)
            assertNotNull("Apps tab", tab)
            tab.click()
        }
        tapTab()
        assertTrue(device.wait(Until.hasObject(By.text(search)), 10_000))
        val tile = device.wait(Until.findObject(By.text(photos)), 10_000)
        assertNotNull("Photos tile", tile)
        tile.click()
        assertTrue(device.wait(Until.gone(By.text(search)), 10_000))
        tapTab()
        assertTrue(device.wait(Until.hasObject(By.text(search)), 10_000))
    }

    @Test fun workspaceMenuClosesAndReopens() = withFreshProfile(WorkspaceMode.Always) { app, device ->
        val menu = By.desc(app.webText("desktop.dock.menu"))
        val recent = By.text(app.webText("desktop.menu.recent"))
        repeat(2) {
            val button = device.wait(Until.findObject(menu), 15_000)
            assertNotNull("Workspace launcher", button)
            button.click()
            assertTrue(device.wait(Until.hasObject(recent), 10_000))
            device.pressBack()
            assertTrue(device.wait(Until.gone(recent), 10_000))
        }
    }

    @Test fun workspaceAcceptsMouseContextMenuAndKeyboardLauncher() = withFreshProfile(WorkspaceMode.Always) { app, device ->
        assertTrue(device.wait(Until.hasObject(By.desc(app.webText("desktop.dock.menu"))), 15_000))
        val mouse = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
        val point = MotionEvent.PointerCoords().apply {
            x = device.displayWidth * 0.6f
            y = device.displayHeight * 0.65f
            pressure = 1f
        }
        val down = SystemClock.uptimeMillis()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val buttons = if (action == MotionEvent.ACTION_DOWN) MotionEvent.BUTTON_SECONDARY else 0
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(mouse), arrayOf(point),
                0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
            try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        val sort = By.text(app.webText("desktop.ctx.sort"))
        assertTrue("Desktop context menu", device.wait(Until.hasObject(sort), 8_000))
        device.pressKeyCode(KeyEvent.KEYCODE_ESCAPE)
        assertTrue(device.wait(Until.gone(sort), 8_000))
        device.pressKeyCode(KeyEvent.KEYCODE_SPACE, KeyEvent.META_CTRL_ON)
        assertTrue("Keyboard launcher", device.wait(Until.hasObject(By.text(app.webText("desktop.menu.recent"))), 8_000))
    }

    private fun withFreshProfile(mode: WorkspaceMode, check: (TitanApp, UiDevice) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as TitanApp
        assumeTrue("Requires an empty test installation", app.graph.registry.profiles.isEmpty())
        val device = UiDevice.getInstance(instrumentation)
        val pairing = Pairing("fixture", "android-ui-test", listOf(PinnedAddress("127.0.0.1:9", "fixture")), "Test NAS")
        val id = "n123456789a"
        try {
            instrumentation.runOnMainSync {
                WorkspaceSettings.of(app).chooseMode(mode)
                app.graph.registry.add(NasProfile(id, pairing))
                app.graph.paired(pairing)
                DisclaimerStore.accept(app)
                app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            check(app, device)
        } finally {
            instrumentation.runOnMainSync {
                app.graph.forget(id, byNas = true)
                WorkspaceSettings.of(app).chooseMode(WorkspaceMode.Auto)
            }
        }
    }
}
