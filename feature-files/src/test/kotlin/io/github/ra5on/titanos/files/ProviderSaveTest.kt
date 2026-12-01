package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.TitanApi
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** F1 (App 1.04): Speichern über die Dateiauswahl verliert nie still eine Änderung. */
class ProviderSaveTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private var nasUp = true
    private val paths = CopyOnWriteArrayList<String>()
    private val starts = CopyOnWriteArrayList<String>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                paths += request.method + " " + request.url.encodedPath
                if (!nasUp) return MockResponse.Builder().code(503).body("""{"error":{"code":"unavailable","message":"x"}}""").build()
                return when {
                    request.method == "POST" && request.url.encodedPath == "/api/v1/files/uploads" -> {
                        starts += request.body!!.utf8()
                        MockResponse.Builder().body("""{"id":"u1","offset":0,"size":5,"name":"a.txt"}""").build()
                    }
                    request.method == "PATCH" -> MockResponse.Builder().body("""{"id":"u1","offset":5,"size":5,"name":"a.txt"}""").build()
                    request.url.encodedPath.endsWith("/finish") -> MockResponse.Builder().body("""{"id":"u1","offset":5,"size":5,"name":"a.txt"}""").build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun api() = TitanApi(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))

    private fun written(text: String = "Hallo") = File(tmp.newFolder(), "doc-write-a.txt").apply { writeText(text) }

    @Test
    fun uploadsAndThenDeletesTheCopy() {
        val outbox = tmp.newFolder("outbox")
        val file = written()
        var queued: File? = null
        assertTrue(ProviderSave.save(outbox, api(), "share/Docs", "Briefe/a.txt", file, "replace") { queued = it })
        assertFalse(file.exists())
        assertNull(queued)
        assertTrue(starts.single().contains("\"conflict\":\"replace\""))
        assertTrue(paths.any { it.endsWith("/finish") })
    }

    @Test
    fun nasDownKeepsTheChangeAsAJob() {
        nasUp = false
        val outbox = tmp.newFolder("outbox")
        val file = written("geänderter Text")
        var queued: File? = null
        assertFalse(ProviderSave.save(outbox, api(), "share/Docs", "Briefe/a.txt", file, "replace") { queued = it })
        // Die Änderung liegt im Ausgang (dort liest der Auftrag), nicht mehr im Cache, und ist nicht verloren.
        val kept = queued!!
        assertEquals("geänderter Text", kept.readText())
        assertEquals("a.txt", kept.name)
        assertTrue(kept.canonicalPath.startsWith(outbox.canonicalPath + File.separator))
        assertFalse(file.exists())
    }

    @Test
    fun withoutConnectionTheChangeIsQueuedToo() {
        val outbox = tmp.newFolder("outbox")
        var queued: File? = null
        assertFalse(ProviderSave.save(outbox, null, "share/Docs", "a.txt", written(), "replace") { queued = it })
        assertEquals("Hallo", queued!!.readText())
        assertTrue(paths.isEmpty())
    }

    @Test
    fun freeNamesForNewDocuments() {
        assertEquals("a.txt", ProviderSave.freeName("a.txt", setOf("b.txt")))
        assertEquals("a (2).txt", ProviderSave.freeName("a.txt", setOf("a.txt")))
        assertEquals("a (3).txt", ProviderSave.freeName("a.txt", setOf("a.txt", "a (2).txt")))
        assertNull(ProviderSave.freeName("a.txt", (listOf("a.txt") + (2..120).map { "a ($it).txt" }).toSet()))
        assertEquals("Docs/Briefe/2026", ProviderSave.place("Docs", "Briefe/2026"))
        assertEquals("Docs", ProviderSave.place("Docs", ""))
    }
}
