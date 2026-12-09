package io.github.ra5on.titanos.files

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.TitanApi
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Eine Quelle, deren Leseerlaubnis weg ist. */
class DeniedProvider : ContentProvider() {
    override fun onCreate() = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = throw SecurityException("permission revoked")
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/**
 * Durchsicht F, Teil A („wahrscheinlich“, im Code bestätigt): eine
 * SecurityException der Quelle ließ den Auftrag für immer auf „Läuft“.
 */
@RunWith(RobolectricTestRunner::class)
class TransferAccessLostTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse.Builder().body("""{"id":"u1","offset":0,"size":5,"name":"a.pdf"}""").build()
        }
        server.start()
        Robolectric.setupContentProvider(DeniedProvider::class.java, "test.denied")
        val api = TitanApi(NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null))
        FilesRuntime.apiFor = { api }
    }

    @After
    fun tearDown() {
        server.close()
        FilesRuntime.store = null
        FilesRuntime.apiFor = { FilesRuntime.api() }
    }

    @Test fun legacyAndDifferentScopeNeverStartNetworkWork() = runBlocking {
        val store = TransferStore(null)
        FilesRuntime.store = store
        for (binding in listOf(null, "another-account-and-node")) {
            val t = store.add(Transfer(0, "test.txt", Direction.Upload, "Docs", "share/Docs", "",
                total = 5, scope = binding, source = "content://test.denied/a.pdf"))
            val worker = TestListenableWorkerBuilder<TransferWorker>(app)
                .setInputData(workDataOf(TransferWorker.KEY_ID to t.id)).build()
            assertTrue(worker.doWork() is ListenableWorker.Result.Failure)
            assertTrue(store.get(t.id)!!.retryable)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingReceiptAfterFinishDoesNotStartAnotherUpload() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse(code = 404, body = """{"error":{"code":"not_found"}}""")
        }
        val store = TransferStore(null)
        FilesRuntime.store = store
        val t = store.add(Transfer(0, "report.pdf", Direction.Upload, "Docs", "share/Docs", "",
            scope = requireNotNull(FilesRuntime.apiFor("")).transferScope, total = 5, source = "content://test.denied/report.pdf", uploadId = "completed", finishing = true))
        val worker = TestListenableWorkerBuilder<TransferWorker>(app).setInputData(workDataOf(TransferWorker.KEY_ID to t.id)).build()
        assertTrue(worker.doWork() is ListenableWorker.Result.Failure)
        assertEquals(app.getString(R.string.tr_finish_unknown), store.get(t.id)?.reason)
        assertEquals(1, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun lostReadAccessFailsTheJobInsteadOfRunningForever() = runBlocking {
        val store = TransferStore(null)
        FilesRuntime.store = store
        val t = store.add(Transfer(0, "a.pdf", Direction.Upload, "Docs", "share/Docs", "", scope = requireNotNull(FilesRuntime.apiFor("")).transferScope, total = 5, source = "content://test.denied/a.pdf"))
        val worker = TestListenableWorkerBuilder<TransferWorker>(app).setInputData(workDataOf(TransferWorker.KEY_ID to t.id)).build()
        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Failure)
        val after = store.get(t.id)!!
        assertEquals(TransferState.Failed, after.state)
        assertEquals("no access", after.reason)
        assertTrue("„Erneut“ bleibt möglich", after.retryable)
    }

    @Test
    fun readPermissionIsReturnedWhenNoJobNeedsItAnymore() {
        val store = TransferStore(null)
        val uri = Uri.parse("content://test.denied/b.pdf")
        app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val a = store.add(Transfer(0, "b.pdf", Direction.Upload, "Docs", "share/Docs", "", source = uri.toString(), state = TransferState.Done))
        store.add(Transfer(0, "b.pdf", Direction.Upload, "Docs", "share/Docs", "", source = uri.toString(), state = TransferState.Failed))
        // Ein gescheiterter Auftrag mit derselben Quelle braucht sie noch („Erneut“).
        TransferQueue.releaseSource(app, store, store.get(a.id)!!)
        assertEquals(1, app.contentResolver.persistedUriPermissions.size)
        store.clearFinished()
        TransferQueue.releaseSource(app, store, store.get(a.id) ?: a.copy(state = TransferState.Done))
        assertEquals(0, app.contentResolver.persistedUriPermissions.size)
    }
}
