package io.github.ra5on.titanos.watch.data

import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalWatchTest {
    @Test fun approvesOnlyTheDisplayedPreview() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            fun reply(body: String) = server.enqueue(MockResponse.Builder().body(body).build())
            val waiting = """{"id":"job1","request":{"tool":"chat.ask","prompt":"test"},"status":"waiting","preview":{"text":"first"},"token":"first-token"}"""
            reply("""{"version":"1.81.0"}""")
            reply(waiting)
            reply(waiting.replace("first", "second"))
            reply("""{"id":"job1","request":{},"status":"done"}""")
            val api = WatchApi(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            val card = api.ask(null, "test")
            assertEquals("first", card.pending!!.summary)
            assertEquals("second", api.chat(card.id).pending!!.summary)
            api.decide(card.id, card.pending!!, true)
            assertEquals("/api/v1/system", server.takeRequest().url.encodedPath)
            assertEquals("/api/v1/personal-agent/jobs", server.takeRequest().url.encodedPath)
            assertEquals("/api/v1/personal-agent/jobs/job1", server.takeRequest().url.encodedPath)
            val approval = server.takeRequest()
            assertEquals("/api/v1/personal-agent/jobs/job1/approve", approval.url.encodedPath)
            assertEquals("""{"token":"first-token"}""", approval.body!!.utf8())
        }
    }
}
