package io.github.ra5on.titanos.pim

import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Mit Robolectric, weil der Strom android.util.Log schreibt. */
@RunWith(RobolectricTestRunner::class)
class PimLiveTest {
    @Test
    fun streamGivesKinds() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(
                    "event: ready\ndata: {\"account\":\"alex\",\"generations\":{}}\n\n: keep-alive\n\n" +
                        "event: pim\ndata: {\"account\":\"alex\",\"kind\":\"calendar\",\"collection\":\"arbeit\",\"generation\":\"1-2\"}\n\n" +
                        "event: resync\ndata: {\"account\":\"alex\"}\n\n" +
                        "event: pim\ndata: {\"account\":\"alex\",\"kind\":\"contacts\",\"collection\":\"kontakte\",\"generation\":\"1-3\"}\n\n",
                ).build(),
            )
            val nas = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null)
            val got = withTimeout(5000) { pimChanges(nas).take(3).toList() }
            assertEquals(listOf("calendar", "resync", "contacts"), got)
            assertEquals("/api/v1/calendar/stream", server.takeRequest().url.encodedPath)
        }
    }
}

/** F13 (App 1.04): die Abfrage „gibt es Ungespeichertes“ läuft nicht im UI-Thread. */
@RunWith(RobolectricTestRunner::class)
class DirtyCheckOffMainTest {
    @Test
    fun queryRunsOffTheMainThread() = runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        // Der Test selbst läuft im Hauptthread von Robolectric.
        assertEquals(android.os.Looper.getMainLooper(), android.os.Looper.myLooper())
        var onMain: Boolean? = null
        val got = DirtyCheck(query = { _, _ -> onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper(); true })
            .check(context, android.provider.ContactsContract.AUTHORITY)
        assertEquals(true, got)
        assertEquals(false, onMain)
    }
}

/** Durchsicht F, Teil B: nach dem Pausieren bleibt die Live-Verbindung nicht bis zum nächsten Keep-alive offen. */
@RunWith(RobolectricTestRunner::class)
class PimLiveCloseTest {
    @Test
    fun pausingClosesTheConnectionAtOnce() = runBlocking {
        val server = java.net.ServerSocket(0)
        val closedByApp = java.util.concurrent.CountDownLatch(1)
        val firstEvent = java.util.concurrent.CountDownLatch(1)
        val t = Thread {
            server.accept().use { s ->
                val input = s.getInputStream().bufferedReader()
                while (input.readLine()?.isNotEmpty() == true) Unit
                val out = s.getOutputStream()
                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\nevent: pim\ndata: {\"kind\":\"calendar\"}\n\n".toByteArray())
                out.flush()
                // Danach schweigt das NAS (kein Keep-alive); die App muss selbst schließen.
                if (s.getInputStream().read() == -1) closedByApp.countDown()
            }
        }.apply { isDaemon = true; start() }
        val client = okhttp3.OkHttpClient.Builder().readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
        val nas = NasConnection(listOf(Endpoint("http://127.0.0.1:${server.localPort}/".toHttpUrl(), client)), null)
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            pimChanges(nas).collect { firstEvent.countDown() }
        }
        assertEquals(true, firstEvent.await(5, java.util.concurrent.TimeUnit.SECONDS))
        job.cancel()
        assertEquals("Verbindung sofort zu", true, closedByApp.await(3, java.util.concurrent.TimeUnit.SECONDS))
        withTimeout(3_000) { job.join() }
        server.close()
        t.join(1_000)
    }
}
