package io.github.ra5on.titanos

import android.graphics.Bitmap
import android.graphics.Color
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.docker.RemoteSession
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.phoneLayout
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.workspace.loadPrograms
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NodRemoteTest {
    @Test fun listedPersonalProgramUsesViewerOnItsNas() {
        val name = "nod-0123456789"
        MockWebServer().use { nas ->
            nas.start()
            val connection = ComputeAccess(listOf(Endpoint(nas.url("/"), OkHttpClient())), null)
            fun json(body: String) = MockResponse.Builder().body(body).build()
            nas.enqueue(json("{}")) // Dienste
            nas.enqueue(json("{}")) // Mail-Freigabe
            nas.enqueue(json("""{"apps":[{"app":"$name","title":"Nod","stream":"nod","running":true,"url":"https://nod.example.invalid"}]}"""))
            nas.enqueue(json("""{"apps":[]}""")) // Web-Apps
            val program = runBlocking { loadPrograms(connection, "user", { it }) }.single { it.label == "Nod" }
            assertEquals("docker:$name", program.key)
            assertTrue(phoneLayout(PhonePrefs(), listOf(program.key), 16).pages.flatten().contains(program.key))
            val tile = ByteArrayOutputStream().use { out ->
                out.write(byteArrayOf(4, 0, 0, 0, 0, 0, 0, 1, 0, 1))
                val pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                pixel.eraseColor(Color.BLUE)
                check(pixel.compress(Bitmap.CompressFormat.PNG, 100, out))
                pixel.recycle()
                out.toByteArray().toByteString()
            }
            nas.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("""{"t":"hello","codec":"tiles","width":1,"height":1}""")
                    webSocket.send(tile)
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
            }).build())
            val session = RemoteSession(connection, program.key.substringAfter(':'))
            try {
                session.open()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
                while (session.frame == 0 && System.nanoTime() < deadline) Thread.sleep(10)
                assertEquals(1, session.frame)
                assertEquals(Color.BLUE, session.present()?.getPixel(0, 0))
                val paths = List(5) { nas.takeRequest(1, TimeUnit.SECONDS)?.url?.encodedPath }
                assertEquals("/api/v1/apps/mine", paths[2])
                assertEquals("/api/v1/viewer/$name/stream", paths.last())
            } finally { session.dispose() }
        }
    }
}
