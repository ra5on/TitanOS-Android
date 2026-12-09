package io.github.ra5on.titanos.workspace

import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.ui.components.CloseProtection
import kotlinx.coroutines.MainScope
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkspaceCloseTest {
    @Test fun closingRespectsBusyDirtyAndCancel() {
        val settings = WorkspaceSettings(ApplicationProvider.getApplicationContext())
        val state = WorkspaceState(null, settings, "close-fixture", { "owner" }, MainScope())
        val id = state.wm.open("app:vms", "", "VM")
        var protection = CloseProtection.Busy
        state.closeGuard(id).register { protection }
        state.requestClose(id)
        assertNotNull(state.wm.find(id))
        protection = CloseProtection.Unsaved
        state.closeApp("app:vms")
        assertEquals(id, state.closing)
        state.cancelClose()
        assertNotNull(state.wm.find(id))
        state.requestClose(id)
        state.confirmClose()
        assertNull(state.wm.find(id))
    }
}
