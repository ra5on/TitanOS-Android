package io.github.ra5on.titanos.agent.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.ra5on.titanos.agent.chat.AskRequest
import io.github.ra5on.titanos.net.*
import io.github.ra5on.titanos.ui.theme.TitanTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import mockwebserver3.*
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

// Captured from personalFixture at TitanOS 961219df with a deterministic model.
// Only the list of unrelated capabilities has been shortened.
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w390dp-h844dp", sdk = [35])
class PersonalEntryTest {
    @get:Rule val ui = createComposeRule()
    private fun sample(file: String) = javaClass.getResource("/titanos181/$file.json")!!.readText()

    @Test fun appsAgentOpensDraftSendsAndShowsServerAnswer() {
        val sent = CopyOnWriteArrayList<RecordedRequest>()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    sent.add(request)
                    val path = request.url.encodedPath.removePrefix("/api/v1/")
                    return MockResponse.Builder().body(when {
                        path == "system" -> """{"version":"1.81.0"}"""
                        path == "personal-agent/jobs" -> sample("job")
                        path.endsWith("/seen") -> sample("job")
                        path == "personal-agent/state" -> if (sent.any { it.method == "POST" }) sample("state")
                            else """{"chats":null,"jobs":null,"settings":{}}"""
                        else -> return MockResponse.Builder().code(404).build()
                    }).build()
                }
            }
            server.start()
            val api = PersonalAgent(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            val question = "Was ist 6 mal 7?"
            ui.setContent {
                TitanTheme(dark = true) {
                    AgentEntry(api, ask = AskRequest(text = question)) { error("Legacy agent on 1.81") }
                }
            }
            ui.waitUntil(15_000) { ui.onAllNodesWithText(question).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(sent.none { it.method == "POST" })
            ui.onNodeWithContentDescription("Senden").performClick()
            ui.waitUntil(15_000) { ui.onAllNodesWithText("Das sind 42.").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Das sind 42.").assertIsDisplayed()
            val post = sent.single { it.url.encodedPath.endsWith("/jobs") }
            val body = TitanJson.parseToJsonElement(post.body!!.utf8()).jsonObject
            assertEquals(question, body["prompt"]!!.jsonPrimitive.content)
            assertEquals("chat.ask", body["tool"]!!.jsonPrimitive.content)
            assertFalse(sent.any { "/v1/agent/" in it.url.encodedPath })
        }
    }

    @Test fun decisionUsesOnlyTheDisplayedRevision() = runBlocking {
        assertEquals(false, usesPersonalAgent("1.67.0"))
        assertEquals(true, usesPersonalAgent("v1.68"))
        assertNull(usesPersonalAgent("dev"))
        MockWebServer().use { server ->
            server.start()
            val api = PersonalAgent(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            val job = AgentJob("j", JobInput(), "waiting", preview = JobContent("Review"), token = "shown")
            assertTrue(runCatching { api.act(job.copy(preview = null), "approve") }.isFailure)
            server.enqueue(MockResponse.Builder().code(409).build())
            assertTrue(runCatching { api.act(job, "approve") }.isFailure)
            val request = server.takeRequest()
            assertEquals("/api/v1/personal-agent/jobs/j/approve", request.url.encodedPath)
            assertEquals("""{"token":"shown"}""", request.body!!.utf8())
            assertEquals(1, server.requestCount)
        }
    }
}
