package io.github.ra5on.titanos.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InstallFailureStoreTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val receiver = InstallReceiver()

    private fun report(status: Int, message: String? = null, kind: AppKind = AppKind.TitanOS) {
        receiver.onReceive(app, Intent().putExtra(PackageInstaller.EXTRA_STATUS, status)
            .putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, message).putExtra(InstallReceiver.KIND, kind.name))
    }

    @After fun reset() {
        for (kind in AppKind.entries) InstallFailureStore(app, kind).clear()
        UpdateState.step = UpdateStep.Idle
        UpdateState.available = null
    }

    @Test fun exactCodeAndMessageSurviveLossOfInMemoryState() = runBlocking {
        report(PackageInstaller.STATUS_FAILURE_ABORTED, "Session was abandoned")
        UpdateState.step = UpdateStep.Idle
        val restored = InstallFailureStore(app, AppKind.TitanOS).changes().first()!!
        assertEquals(PackageInstaller.STATUS_FAILURE_ABORTED, restored.status)
        assertEquals("Session was abandoned", restored.message)
        assertTrue(restored.timeMillis > 0)
    }

    @Test fun repeatedFailuresWithoutTextRemainDistinguishableAndOnlyOwnSuccessClears() {
        val store = InstallFailureStore(app, AppKind.TitanOS)
        for (code in listOf(PackageInstaller.STATUS_FAILURE_BLOCKED, PackageInstaller.STATUS_FAILURE_STORAGE)) {
            report(code)
            assertEquals(code, store.read()!!.status)
            assertNull(store.read()!!.message)
        }
        report(PackageInstaller.STATUS_SUCCESS, kind = AppKind.Watch)
        assertEquals(PackageInstaller.STATUS_FAILURE_STORAGE, store.read()!!.status)
        report(PackageInstaller.STATUS_SUCCESS)
        assertNull(store.read())
    }

    @Test fun missingStatusIsNotRecordedAsAnAndroidCode() {
        receiver.onReceive(app, Intent())
        assertNull(InstallFailureStore(app, AppKind.TitanOS).read())
        assertEquals(UpdateStep.Failed("install"), UpdateState.step)
    }
}
