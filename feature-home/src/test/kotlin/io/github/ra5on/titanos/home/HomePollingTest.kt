package io.github.ra5on.titanos.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.ra5on.titanos.net.*
import mockwebserver3.*
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomePollingTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pausedHomeStopsRequestsAndOptional403DoesNotMarkNasOffline() {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    if (request.url.encodedPath.endsWith("/system")) MockResponse.Builder().body("""{"hostname":"test"}""").build()
                    else MockResponse.Builder().code(403).build()
            }
            server.start()
            val nas = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null)
            val model = HomeModel(TitanApi(nas), { "user" }, "", ownApps = { throw ApiException(403, "", "") })
            val owner = object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry(this)
            }
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            ui.setContent { CompositionLocalProvider(LocalLifecycleOwner provides owner) { HomePolling(model, true) {} } }
            ui.waitUntil(20_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); !model.state.loading }
            assertNull(model.state.problem)
            assertNotNull(model.state.lastSeen)
            ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
            val count = server.requestCount
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(32))
            ui.waitForIdle()
            assertEquals(count, server.requestCount)
            ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
            ui.waitUntil(20_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); server.requestCount > count }
            ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        }
    }
}
