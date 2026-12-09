package io.github.ra5on.titanos.docker

import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.Endpoint
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory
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
            val sockets = CopyOnWriteArrayList<Socket>()
            val factory = object : SocketFactory() {
                override fun createSocket() = Socket().also { sockets.add(it) }
                override fun createSocket(host: String, port: Int) = Socket(host, port)
                override fun createSocket(host: InetAddress, port: Int) = Socket(host, port)
                override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int) =
                    Socket(host, port, local, localPort)
                override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int) =
                    Socket(host, port, local, localPort)
            }
            val transport = OkHttpClient.Builder().socketFactory(factory).build()
            val client = ComputeAccess(listOf(Endpoint(nas.url("/"), transport)), null)
            val session = RemoteSession(client, "editor")
            try {
                session.open()
                val first = requireNotNull(streams.poll(5, TimeUnit.SECONDS))
                first.send("""{"t":"clipboard","text":"Test"}""")
                await("Clipboard delivered on first stream") { session.clipboard == "Test" }
                // "localhost" may try IPv6 first; sever the connection that delivered the clipboard.
                sockets.single { it.isConnected && !it.isClosed && it.port == nas.port }.close()
                await("Disconnect cleared the first stream") { session.phase == "ended" && session.clipboard.isEmpty() }
                assertEquals("lost", session.bye)
                session.open()
                val second = requireNotNull(streams.poll(5, TimeUnit.SECONDS))
                second.send("""{"t":"error","code":"viewer_unavailable"}""")
                await("New stream delivered its own error") { session.failure == "viewer_unavailable" }
                assertEquals("ended", session.phase)
                assertEquals(List(2) { "/api/v1/viewer/editor/stream" }, List(2) { nas.takeRequest().url.encodedPath })
            } finally { session.close() }
        }
    }

    private fun await(message: String, ready: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!ready() && System.nanoTime() < until) Thread.sleep(10)
        assertTrue(message, ready())
    }
}
