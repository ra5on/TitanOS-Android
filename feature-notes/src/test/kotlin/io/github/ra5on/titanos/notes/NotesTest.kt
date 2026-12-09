package io.github.ra5on.titanos.notes

import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class NotesTest {
    @Test fun listOpenSearchSaveAndDownloadUseExistingRoutes() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            fun reply(json: String, status: Int = 200) = server.enqueue(MockResponse.Builder().code(status).body(json).build())
            val api = NotesApi(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            reply("""{"folders":[{"id":"folder","name":"Projekt"}],"notes":[{"id":"abc","folder":"folder","title":"Einkauf","rev":2,"sharedBy":"anna"}]}""")
            assertEquals("anna", api.list().notes.single().sharedBy)
            assertEquals("/api/v1/notes", server.takeRequest().url.encodedPath)
            reply("""[{"note":{"id":"abc","title":"Einkauf"},"line":"Öl & Brot"}]""")
            assertEquals("Öl & Brot", api.search("Öl & Brot").single().line)
            assertEquals("Öl & Brot", server.takeRequest().url.queryParameter("q"))
            reply("""{"id":"abc","title":"Einkauf","text":"- [ ] Brot","rev":2,"attachments":[{"id":"jpg","name":"Bild.jpg"}]}""")
            val note = api.note("abc")
            assertEquals("/api/v1/notes/notes/abc", server.takeRequest().url.encodedPath)
            reply("binary")
            val out = ByteArrayOutputStream()
            api.download(note, note.attachments.single()) { out }
            assertEquals("binary", out.toString())
            assertEquals("/api/v1/notes/notes/abc/attachments/jpg", server.takeRequest().url.encodedPath)
            reply("""{"error":{"code":"notes_conflict","message":"changed"}}""", 409)
            val e = runCatching { api.save(note, "- [x] Brot") }.exceptionOrNull() as ApiException
            assertEquals("notes_conflict", e.code)
            val edit = server.takeRequest()
            assertEquals("PUT", edit.method)
            val body = Json.parseToJsonElement(edit.body!!.utf8()).jsonObject
            assertEquals("2", body.getValue("rev").jsonPrimitive.content)
            assertEquals("- [x] Brot", body.getValue("text").jsonPrimitive.content)
            reply("""{"id":"new","folder":"folder","text":"# Neu","rev":1}""", 201)
            assertEquals("new", api.create("folder", "# Neu").id)
            val create = server.takeRequest()
            assertEquals("POST", create.method)
            assertEquals("/api/v1/notes/notes", create.url.encodedPath)
            assertEquals("folder", Json.parseToJsonElement(create.body!!.utf8()).jsonObject.getValue("folder").jsonPrimitive.content)
        }
    }

    @Test fun conflictKeepsBothTextsAndLostReceiptCanBeVerified() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val api = NotesApi(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
            val original = Note("fixture", rev = 2, text = "vorher")
            val conflict = MockResponse.Builder().code(409).body("""{"error":{"code":"notes_conflict"}}""").build()
            server.enqueue(conflict)
            server.enqueue(MockResponse.Builder().body("""{"id":"fixture","rev":3,"text":"anderer Text"}""").build())
            assertEquals("notes_conflict", (runCatching { api.sync(original, "hier") }.exceptionOrNull() as ApiException).code)
            server.enqueue(conflict)
            server.enqueue(MockResponse.Builder().body("""{"id":"fixture","rev":4,"text":"hier"}""").build())
            assertEquals("hier", api.sync(original, "hier").text)
            assertEquals(listOf("PUT", "GET", "PUT", "GET"), List(4) { server.takeRequest().method })
        }
    }

    @Test fun refusesToWriteReadOnlyOrLockedNote() = runBlocking {
        val api = NotesApi(NasConnection(emptyList(), null))
        assertTrue(runCatching { api.save(Note("x", locked = true, rev = 1, text = "encrypted"), "change") }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { api.save(Note("x", readOnly = true, rev = 1, text = "text"), "change") }.exceptionOrNull() is IllegalArgumentException)
        Unit
    }

    @Test fun togglesOnlyTheChosenTaskPreservingCodeAndLineEndings() {
        val body = "# Header\r\n- [ ] Brot\r\n```md\r\n- [ ] Beispiel\r\n```\r\n- [X] Öl\r\n"
        assertEquals(listOf(1, 5), checklist(body).map { it.index })
        assertEquals(body.replace("[ ] Brot", "[x] Brot"), checkText(body, 1, true))
        assertEquals(body, checkText(body, 3, true))
    }

    @Test fun richBlocksStayOutOfTheTextView() {
        val body = "# Titel\n```titanos-note\n{\"kind\":\"draw\"}\n```\nWeiter."
        assertTrue(hasRichBlocks(body))
        assertFalse(withoutRichBlocks(body).contains("kind"))
        assertTrue(withoutRichBlocks(body).contains("Weiter."))
    }
}
