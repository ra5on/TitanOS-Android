package io.github.ra5on.titanos.net

import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class AppIconsTest {
    @Test fun onlySameNasAssetTrees() {
        assertEquals("/webapps/tword/1.2/favicon.svg", nasIconPath("/webapps/tword/1.2/favicon.svg"))
        assertEquals("/icons/app.png?rev=2", nasIconPath("/icons/app.png?rev=2"))
        for (invalid in listOf("//example.com/icons/img.png", "/icons/../api/v1/session", "/webapps/%2e%2e/api/v1/session", "/api/v1/session", "/icons/img.png#frag")) {
            assertNull(invalid, nasIconPath(invalid))
        }
    }

    @Test fun publicIconsCannotReachLocalPrivateOrVpnAddresses() {
        for (ip in listOf("127.0.0.1", "192.168.1.2", "100.64.10.2", "169.254.169.254", "172.20.1.1", "::1", "fd00::1")) {
            assertFalse(ip, publicIconAddress(InetAddress.getByName(ip)))
        }
        assertTrue(publicIconAddress(InetAddress.getByName("8.8.8.8")))
        assertTrue(publicIconAddress(InetAddress.getByName("2001:4860:4860::8888")))
    }

    @Test fun imageLimitAndTypeAreChecked() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val connection = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null)
            server.enqueue(MockResponse.Builder().addHeader("Content-Type","image/svg+xml").body("<svg/>").build())
            assertEquals("<svg/>", connection.appIconBytes("/icons/own.svg")?.decodeToString())
            assertEquals("/icons/own.svg", server.takeRequest().url.encodedPath)
            server.enqueue(MockResponse.Builder().addHeader("Content-Type","text/html").body("<html/>").build())
            assertNull(connection.appIconBytes("/webapps/myapp/1.0/"))
            server.enqueue(MockResponse.Builder().addHeader("Content-Type","image/png").body("x".repeat(513 * 1024)).build())
            assertNull(connection.appIconBytes("/icons/too-large.png"))
            assertNull(connection.appIconBytes("https://127.0.0.1/icon.png"))
        }
    }
}
