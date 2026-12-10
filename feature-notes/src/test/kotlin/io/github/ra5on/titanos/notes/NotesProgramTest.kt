package io.github.ra5on.titanos.notes

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.ui.theme.TitanTheme
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-w390dp-h844dp-xhdpi")
class NotesProgramTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun resumeRechecksNoteOrFolderAndKeepsTheDraftWhenRightsChange() = kotlinx.coroutines.runBlocking {
        MockWebServer().use { server ->
            server.start()
            val connection = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null, "lab")
            val store = NoteDraftStore(ui.activity, connection.mediaScope)
            val note = NoteDraft("f", Note("a", text = "old", rev = 1), "mine")
            store.write(note)
            server.enqueue(MockResponse(body = """{"id":"a","readOnly":true}"""))
            assertFalse(ResumeNote.available(ui.activity, connection))
            assertEquals(note, store.read())
            server.enqueue(MockResponse(body = """{"id":"a","rev":2,"text":"edited"}"""))
            assertTrue(ResumeNote.available(ui.activity, connection))
            store.write(NoteDraft("private", null, "new"))
            server.enqueue(MockResponse(body = """{"folders":[]}"""))
            assertFalse(ResumeNote.available(ui.activity, connection))
            assertEquals("new", store.read()?.text)
        }
    }

    @Test fun localDraftReopensOnlyForTheOriginalNasAccount() {
        val note = Note("a", text = "NAS", rev = 7)
        val mine = NoteDraft("f", note, "offline")
        NoteDraftStore(ui.activity, "profile-a-user-a-node-a").write(mine)
        assertEquals(mine, NoteDraftStore(ui.activity, "profile-a-user-a-node-a").read())
        assertNull(NoteDraftStore(ui.activity, "profile-a-user-b-node-a").read())
        assertNull(NoteDraftStore(ui.activity, "profile-a-user-a-node-b").read())
    }

    @Test fun opensServerNoteAndSavesTheTappedCheckbox() {
        MockWebServer().use { server ->
            server.start()
            for (json in listOf(
                """{"folders":[],"notes":[{"id":"abc","title":"Einkauf","rev":2}]}""",
                """{"id":"abc","title":"Einkauf","text":"- [ ] Brot","rev":2}""",
                """{"id":"abc","title":"Einkauf","text":"- [x] Brot","rev":3}""",
                """{"id":"abc","title":"Einkauf","text":"- [x] Brot","rev":3}""",
            )) server.enqueue(MockResponse.Builder().body(json).build())
            val nas = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null)
            ui.setContent { TitanTheme(dark = false) { NotesRoot(nas, onClose = {}) } }
            ui.waitUntil(7_500) { ui.onAllNodesWithText("Einkauf").fetchSemanticsNodes().isNotEmpty() }
            ui.onAllNodesWithText("Einkauf").filterToOne(hasClickAction()).assertIsDisplayed().performClick()
            ui.waitUntil(7_500) { ui.onAllNodesWithText("Brot").fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(isToggleable()).assertIsDisplayed().performClick()
            assertEquals("/api/v1/notes", server.takeRequest(5, TimeUnit.SECONDS)?.url?.encodedPath)
            assertEquals("GET", server.takeRequest(5, TimeUnit.SECONDS)?.method)
            val write = requireNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("PUT", write.method)
            assertEquals("/api/v1/notes/notes/abc", write.url.encodedPath)
            assertTrue(write.body!!.utf8().contains("- [x] Brot"))
        }
    }
}
