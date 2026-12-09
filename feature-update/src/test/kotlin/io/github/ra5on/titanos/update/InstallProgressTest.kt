package io.github.ra5on.titanos.update

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InstallProgressTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val emptyCatalog = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(200).message("OK").body("[]".toResponseBody()).build()
    }.build()

    @After fun reset() {
        UpdateState.step = UpdateStep.Idle
        UpdateState.available = null
    }

    @Test fun lookupOnReturningToAboutKeepsInstallationError() = runBlocking {
        val failed = UpdateStep.Failed("checksum")
        UpdateState.step = failed
        UpdateCheck.run(app, emptyCatalog)
        assertEquals(failed, UpdateState.step)
    }

    @Test fun secondTapAfterCommitDoesNotStartAnotherInstall() = runBlocking {
        UpdateRunner.start { UpdateState.step = UpdateStep.Installing(AppKind.TitanOS) }!!.join()
        val duplicate = UpdateRunner.start { }
        duplicate?.join()
        assertNull(duplicate)
    }
}
