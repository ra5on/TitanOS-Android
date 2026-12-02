package io.github.ra5on.titanos.nod

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.ui.theme.TitanTheme
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w390dp-h844dp-xhdpi")
class NodProgramTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun loadsNodFromItsNativeOpenButton() {
        MockWebServer().use { server ->
            server.start()
            val origin = "https://nod-a123456789.nas.test"
            val entry = "$origin/.titanos/enter?t=example"
            server.enqueue(MockResponse.Builder().body(
                """{"nod":{"state":"running","app":"nod-a123456789","url":"$origin"}}""",
            ).build())
            server.enqueue(MockResponse.Builder().body(
                """{"url":"$entry","expires":"${Instant.now().plusSeconds(120)}"}""",
            ).build())
            val access = ComputeAccess(listOf(Endpoint(server.url("/"), OkHttpClient())), null)
            ui.setContent { TitanTheme(dark = false) { NodRoot(access, onClose = {}) } }
            ui.waitUntil(7_500) { ui.onAllNodesWithText("Nod öffnen").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Nod öffnen").assertIsDisplayed().performClick()
            ui.waitUntil(7_500) {
                var ready = false
                ui.runOnUiThread {
                    ready = webView(ui.activity.window.decorView)?.let { shadowOf(it).lastLoadedUrl == entry } == true
                }
                ready
            }
            ui.runOnIdle {
                val web = requireNotNull(webView(ui.activity.window.decorView))
                assertEquals(entry, shadowOf(web).lastLoadedUrl)
                assertFalse(web.settings.allowFileAccess)
                assertFalse(web.settings.allowContentAccess)
            }
            assertEquals("/api/v1/nod/mine", server.takeRequest(5, TimeUnit.SECONDS)?.url?.encodedPath)
            assertEquals("/api/v1/apps/nod-a123456789/window", server.takeRequest(5, TimeUnit.SECONDS)?.url?.encodedPath)
        }
    }

    private fun webView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) webView(view.getChildAt(i))?.let { return it }
        }
        return null
    }
}
