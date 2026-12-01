package io.github.ra5on.titanos.files

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** F2 (App 1.04): Offline-Dateien des zweiten NAS lassen sich öffnen, ohne Absturz. */
@RunWith(RobolectricTestRunner::class)
class OfflineUriTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun file(base: File, rel: String) = File(base, rel).apply { parentFile!!.mkdirs(); writeText("x") }

    @Test
    fun copiesOfEveryNasGetAnAddress() {
        // Die alte Kopplung (files/offline) und ein weiteres NAS (files/nas-<id>/offline), wie TitanApp sie ablegt.
        val legacy = OfflineStore(app.filesDir).local("share/Docs", "a.pdf").also { it.parentFile!!.mkdirs(); it.writeText("x") }
        val second = OfflineStore(File(app.filesDir, "nas-7f3a").apply { mkdirs() }).local("share/Docs", "b.pdf").also { it.parentFile!!.mkdirs(); it.writeText("x") }
        val a = offlineUri(app, legacy)
        val b = offlineUri(app, second)
        assertNotNull(a)
        assertNotNull(b)
        // Die alte Kopplung behält ihre Adressen.
        assertEquals("offline", a!!.pathSegments.first())
        assertEquals("b.pdf", b!!.lastPathSegment)
        assertEquals("x", app.contentResolver.openInputStream(b)!!.use { it.readBytes().decodeToString() })
    }

    @Test
    fun aFileOutsideTheSharedPlacesGivesNullInsteadOfThrowing() {
        assertNull(offlineUri(app, file(app.cacheDir, "anderes/c.pdf")))
        assertNull(offlineUri(app, File("/data/local/tmp/d.pdf")))
    }
}
