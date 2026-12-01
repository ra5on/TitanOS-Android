package io.github.ra5on.titanos.files

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.TitanApi
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** F5 (App 1.04): nach einem Fehler mitten in der Auswahl lädt ein zweites Tippen nichts doppelt hoch. */
@RunWith(RobolectricTestRunner::class)
class ShareUploadOnceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun secondTapAfterAPartialFailureUploadsOnlyTheRest() = runBlocking {
        val a = File(tmp.root, "a.jpg").apply { writeText("a") }
        val b = File(tmp.root, "b.jpg") // fehlt beim ersten Versuch
        val c = File(tmp.root, "c.jpg").apply { writeText("c") }
        val items = listOf(a, b, c).map { Incoming(Uri.fromFile(it), it.name, 1) }
        val enqueued = mutableListOf<String>()
        val api = TitanApi(NasConnection(listOf(Endpoint("http://127.0.0.1:9/".toHttpUrl(), OkHttpClient())), null))
        val model = ShareModel(app, api, items) { _, item, copy, _ -> enqueued += item.name + "=" + copy.readText() }
        model.choose(Target("share/Docs", "Docs", ""))

        assertEquals(0, model.upload())
        assertEquals("read", model.error)
        assertEquals(listOf("a.jpg=a"), enqueued)

        b.writeText("b")
        assertEquals(3, model.upload())
        assertEquals(listOf("a.jpg=a", "b.jpg=b", "c.jpg=c"), enqueued)
        // Noch ein Tippen (etwa doppelt): nichts kommt doppelt.
        model.upload()
        assertEquals(3, enqueued.size)
    }
}
