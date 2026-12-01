package io.github.ra5on.titanos.update

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/** F6 (App 1.04): Prüfen der Update-APK und Aufräumen nicht im UI-Thread. */
@RunWith(RobolectricTestRunner::class)
class InstallerOffMainTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    /** Wie Dispatchers.IO, zählt aber, wie oft er gebraucht wird. */
    private class Counting : CoroutineDispatcher() {
        @Volatile var used = 0
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            used++
            Dispatchers.IO.dispatch(context, Runnable { block.run() })
        }
    }

    private fun apk(text: String) = File(app.cacheDir, "updates/TitanOS-Android-9.99.apk").apply { parentFile!!.mkdirs(); writeText(text) }

    @Test
    fun archiveCheckRunsOnIoAndRemovesABadFile() = runBlocking {
        assertEquals(Looper.getMainLooper(), Looper.myLooper())
        val io = Counting()
        val bad = apk("keine APK")
        try {
            Installer(app, OkHttpClient(), io).check(bad, AppKind.TitanOS, 999, "ab", "ab")
            fail()
        } catch (e: IOException) {
            assertEquals("not an APK", e.message)
        }
        assertTrue("Prüfung lief auf dem IO-Dispatcher", io.used > 0)
        assertFalse(bad.exists())
    }

    @Test
    fun wrongChecksumIsRejectedOnIo() = runBlocking {
        val io = Counting()
        val bad = apk("x")
        try {
            Installer(app, OkHttpClient(), io).check(bad, AppKind.TitanOS, 999, "aa", "bb")
            fail()
        } catch (e: IOException) {
            assertEquals("checksum", e.message)
        }
        assertTrue(io.used > 0)
        assertFalse(bad.exists())
    }
}
