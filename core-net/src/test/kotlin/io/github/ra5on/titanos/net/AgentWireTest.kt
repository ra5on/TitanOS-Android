package io.github.ra5on.titanos.net

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class AgentWireTest {
    @Test fun voiceConsentAndSessionIsolation() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = PersonalAgent(NasConnection(listOf(Endpoint(server.url("/"), NasConnection.sharedClient())), null))
            server.enqueue(MockResponse.Builder().code(403).addHeader("Set-Cookie", "session=hidden")
                .addHeader("Content-Type", "application/json").body("{}").build())
            val bytes = byteArrayOf(0, -1, 12)
            val r = api.workspaceRequest("POST", "/api/v1/personal-agent/voice?lang=de", "audio/wav", bytes, true, true)
            val posted = server.takeRequest()
            assertArrayEquals(bytes, posted.body!!.toByteArray())
            assertEquals("yes", posted.headers["X-TitanOS-Use-Recording"])
            assertNull(posted.headers["X-TitanOS-Play-Reply"])
            assertEquals(403, r.status)
            assertFalse(r.headers.containsKey("Set-Cookie"))
            assertEquals("{}", r.bytes.decodeToString())
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/api/v1/session").build())
            assertTrue(runCatching {
                api.workspaceRequest("GET", "/api/v1/personal-agent/state", "", byteArrayOf(), false, false)
            }.isFailure)
            assertEquals(2, server.requestCount)
        }
    }
}
