package io.github.ra5on.titanos.docker

import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.Endpoint
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.*
import org.junit.Test

class RemoteSessionTest {
    @Test fun lostStreamAndReconnectUseTheSameNasAndClearOldContent() {
        MockWebServer().use { nas ->
            nas.start()
            val streams = LinkedBlockingQueue<WebSocket>()
            val response = MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { streams.add(webSocket) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
            }).build()
            nas.enqueue(response)
            nas.enqueue(response)
            val client = ComputeAccess(listOf(Endpoint(nas.url("/"), OkHttpClient())), null)
            val session = RemoteSession(client, "editor")
            try {
                session.open()
                val first = requireNotNull(streams.poll(5, TimeUnit.SECONDS))
                first.send("""{"t":"clipboard","text":"Test"}""")
                await { session.clipboard == "Test" }
                first.cancel()
                await { session.phase == "ended" && session.clipboard.isEmpty() }
                assertEquals("lost", session.bye)
                session.open()
                val second = requireNotNull(streams.poll(5, TimeUnit.SECONDS))
                second.send("""{"t":"error","code":"viewer_unavailable"}""")
                await { session.failure == "viewer_unavailable" }
                assertEquals("ended", session.phase)
                assertEquals(List(2) { "/api/v1/viewer/editor/stream" }, List(2) { nas.takeRequest().url.encodedPath })
            } finally { session.close() }
        }
    }

    private fun await(ready: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!ready() && System.nanoTime() < until) Thread.sleep(10)
        assertTrue(ready())
    }
}
