package io.github.ra5on.titanos.files

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Durchsicht F, Teil A („wahrscheinlich“, im Code bestätigt): Office leerte die Datei vor dem Dekodieren. */
@RunWith(RobolectricTestRunner::class)
class OfficeWriteLocalTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun brokenDataLeavesTheFileAsItWas() {
        val f = File(tmp.root, "Brief.docx").apply { writeText("alter Stand") }
        // Abgeschnittene Daten (ein Zeichen zu viel für ein ganzes Byte).
        assertEquals("error", writeLocalFile(app.contentResolver, Uri.fromFile(f), "QUJDR"))
        assertEquals("alter Stand", f.readText())
        val ok = Base64.encodeToString("neuer Stand".toByteArray(), Base64.NO_WRAP)
        assertEquals("ok", writeLocalFile(app.contentResolver, Uri.fromFile(f), ok))
        assertEquals("neuer Stand", f.readText())
    }
}
