package io.github.ra5on.titanos.nod

import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.DeviceKey
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.Pairing
import io.github.ra5on.titanos.net.SessionManager
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.util.concurrent.TimeUnit

class NodApiTest {
    private val app = "nod-a123456789"
    private val origin = "https://$app.nas.test:9443"
    private val now = Instant.parse("2026-12-01T10:00:00Z")

    @Test
    fun onlyAReadyPersonalOriginCanBeOpened() {
        val ready = NodStatus("running", app, origin)
        assertEquals("$origin/", ready.origin().toString())
        assertNull(ready.copy(state = "starting").origin())
        assertNull(ready.copy(app = "../app").origin())
        assertNull(ready.copy(url = "http://$app.nas.test").origin())
        assertNull(ready.copy(url = "https://user:pass@$app.nas.test").origin())
        assertNull(ready.copy(url = "https://different.nas.test").origin())
        assertNull(ready.copy(url = "$origin/other").origin())
        assertNull(ready.copy(url = "$origin/?other=1").origin())
    }

    @Test
    fun passIsSinglePurposeAndCannotReachAnotherOrigin() {
        val base = origin.toHttpUrl()
        val path = "/.titanos/enter?t=example"
        val window = NodWindow(origin + path, now.plusSeconds(60).toString())
        assertEquals(origin + path, window.entry(base, now).toString())
        assertNull(window.entry(base, now.plusSeconds(60)))
        for (invalid in listOf(
            "http://$app.nas.test:9443$path", "https://other.nas.test:9443$path",
            "https://$app.nas.test$path", "$origin/elsewhere?t=example", "$origin/.titanos/enter?a=example",
            "$origin$path&frame=1", "$origin$path#redirect",
        )) assertNull(window.copy(url = invalid).entry(base, now))
        assertEquals(false, window.toString().contains("example"))
        assertEquals(true, sameNodOrigin(base, "$origin/api/mine"))
        assertEquals(false, sameNodOrigin(base, "https://$app.nas.test/api/mine"))
        assertEquals(false, sameNodOrigin(base, "file:///data/example"))
    }

    @Test
    fun discoveryAndOpeningUseThePairedAccountSession() {
        MockWebServer().use { server ->
            server.start()
            for (json in listOf(
                """{"nonce":"nonce"}""",
                """{"cookie":"titanos","token":"account-session","user":{"name":"alice"}}""",
                """{"nod":{"state":"running","app":"$app","url":"$origin","model":"ollama"}}""",
                """{"url":"$origin/.titanos/enter?t=one-use","expires":"${Instant.now().plusSeconds(120)}"}""",
            )) server.enqueue(MockResponse.Builder().body(json).build())
            val key = object : DeviceKey {
                override fun publicKeyDer(): ByteArray = byteArrayOf(1)
                override fun sign(data: ByteArray): ByteArray = byteArrayOf(2)
                override fun delete() = Unit
            }
            val session = SessionManager({ Pairing("alice", "phone", emptyList()) }, key)
            val api = NodApi(ComputeAccess(listOf(Endpoint(server.url("/"), OkHttpClient())), session))
            val url = runBlocking { api.open(requireNotNull(api.mine())) }
            assertEquals("one-use", url.queryParameter("t"))
            assertEquals("/api/v1/app/challenge", server.takeRequest(5, TimeUnit.SECONDS)?.url?.encodedPath)
            assertEquals("/api/v1/app/session", server.takeRequest(5, TimeUnit.SECONDS)?.url?.encodedPath)
            val mine = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            val enter = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("GET", mine.method)
            assertEquals("/api/v1/nod/mine", mine.url.encodedPath)
            assertEquals("POST", enter.method)
            assertEquals("/api/v1/apps/$app/window", enter.url.encodedPath)
            for (request in listOf(mine, enter)) {
                assertEquals("titanos=account-session", request.headers["Cookie"])
                assertNull(request.headers["Authorization"])
            }
        }
    }

    @Test
    fun dormantAccountDoesNotReceiveADestinationAndAccessDenialSurfaces() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("{}").build())
            server.enqueue(MockResponse.Builder().code(403).body("""{"error":{"code":"app_forbidden","message":"denied"}}""").build())
            val api = NodApi(ComputeAccess(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            assertNull(runBlocking { api.mine() })
            val error = assertThrows(ApiException::class.java) {
                runBlocking { api.open(NodStatus("running", app, origin)) }
            }
            assertEquals(403, error.status)
            assertEquals(2, server.requestCount)
        }
    }
}
