package io.github.ra5on.titanos

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.files.Incoming
import io.github.ra5on.titanos.files.ShareModel
import io.github.ra5on.titanos.files.Target
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.TitanApi
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * F5 (App 1.04): das Kopieren hängt nicht an der Oberfläche. Wird die
 * Activity beim Drehen neu gebaut, läuft es im ViewModel weiter und meldet
 * danach „gestartet“; die neue Activity schließt, statt erneut anzubieten.
 */
@RunWith(RobolectricTestRunner::class)
class ShareViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun uploadFinishesWithoutTheComposition() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val f = File(tmp.root, "a.jpg").apply { writeText("a") }
        val enqueued = mutableListOf<String>()
        val api = TitanApi(NasConnection(listOf(Endpoint("http://127.0.0.1:9/".toHttpUrl(), OkHttpClient())), null))
        val vm = ShareViewModel()
        vm.model = ShareModel(app, api, listOf(Incoming(Uri.fromFile(f), f.name, 1))) { _, item, _, _ -> enqueued += item.name }
            .apply { choose(Target("share/Docs", "Docs", "")) }
        assertNull(vm.started)
        vm.upload()
        // Kein Composable, keine Activity: nur der Hauptthread und der Kopier-Thread.
        val until = System.currentTimeMillis() + 5_000
        while (vm.started == null && System.currentTimeMillis() < until) {
            ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
        assertEquals(1, vm.started)
        assertEquals(listOf("a.jpg"), enqueued)
    }
}
