package io.github.ra5on.titanos.files

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.ra5on.titanos.model.FileRoot
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import java.net.ConnectException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContinueWorkTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val share = FileRoot("share/docs", "Docs", writable = true)
    private val rootBody = """[{"id":"share/docs","name":"Docs","writable":true}]"""
    private val readOnly = """{"access":{"read":true,"write":false}}"""
    private val denied = """{"access":{"read":false,"write":false}}"""
    private fun response(body: String) = MockResponse(body = body)

    @Test fun recentPathsBelongToOneAccountAndNode() {
        val scopes = listOf("owner/direct", "reader/direct", "owner/remote")
        context.getSharedPreferences("files-recents", 0).edit().putString("recent", "unassigned").commit()
        Recents.add(context, scopes.first(), share.id, "old.txt")
        Recents.add(context, scopes.first(), share.id, "new.txt")
        Recents.add(context, scopes.first(), share.id, "old.txt")
        assertEquals(listOf("old.txt", "new.txt"), Recents.list(context, scopes.first()).map { it.path })
        scopes.drop(1).forEach { assertTrue(Recents.list(context, it).isEmpty()) }
    }

    @Test fun reopeningRechecksRootFileAndFolder() = runTest {
        MockWebServer().use { server ->
            server.start()
            val connection = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null, "one")
            val file = ResumeFile(share.id, "path/a.txt")
            server.enqueue(response("[]"))
            assertNull(resumeFile(context, connection, file))
            server.enqueue(response(rootBody))
            server.enqueue(response(denied))
            assertNull(resumeFile(context, connection, file))
            server.enqueue(response(rootBody))
            server.enqueue(response(readOnly))
            server.enqueue(response("""[{"name":"a.txt"}]"""))
            val viewer = resumeFile(context, connection, file) as FilesRoute.Viewer
            assertFalse(viewer.location.root.writable)
            assertEquals(6, server.requestCount)
        }
    }

    @Test fun aDraftCanSurviveLossOfNetworkButCannotOverrideRevokedRights() = runTest {
        MockWebServer().use { server ->
            server.start()
            val connection = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null, "one")
            val draft = TextDrafts(context, "one").put(TextDraft(share, "a.txt", "old", "new", "v1"), null)
            val file = ResumeFile(share.id, draft.path, draft.copyId)
            val other = NasConnection(connection.endpoints, null, "other")
            assertNull(resumeFile(context, other, file))
            server.enqueue(response(rootBody))
            server.enqueue(response(readOnly))
            assertNull(resumeFile(context, connection, file))
            server.enqueue(MockResponse(code = 403, body = """{"error":{"code":"forbidden"}}"""))
            val failure = runCatching { resumeFile(context, connection, file) }.exceptionOrNull()
            assertEquals(403, (failure as ApiException).status)
            assertFalse(isOfflineFailure(SSLPeerUnverifiedException("fixture certificate")))
            val disconnected = OkHttpClient.Builder().addInterceptor { throw ConnectException("fixture offline") }.build()
            val offline = NasConnection(listOf(Endpoint(server.url("/"), disconnected)), null, "one")
            assertEquals(draft.copyId, (resumeFile(context, offline, file) as FilesRoute.Editor).draftId)
            assertEquals(draft, TextDrafts(context, "one").get(share.id, draft.path))
        }
    }

    @Test fun waitingDetailsRequireCurrentScopeAndFileOrDirectoryRights() = runTest {
        MockWebServer().use { server ->
            server.start()
            val connection = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null, "one")
            val upload = Transfer(1, "a.txt", Direction.Upload, "Docs", share.id, "folder", scope = "one", waiting = WaitReason.Network)
            val download = upload.copy(id = 2, direction = Direction.Download)
            val candidates = listOf(upload, download, upload.copy(id = 3, scope = "another"),
                upload.copy(id = 4, scope = null), upload.copy(id = 5, state = TransferState.Done))
            server.enqueue(response(rootBody))
            server.enqueue(response(readOnly))
            server.enqueue(response(readOnly))
            assertEquals(setOf(2L), accessibleWaiting(connection, candidates))
            server.takeRequest()
            assertEquals("folder", server.takeRequest().url.queryParameter("path"))
            assertEquals("folder/a.txt", server.takeRequest().url.queryParameter("path"))
            assertEquals(3, server.requestCount)
        }
    }
}
