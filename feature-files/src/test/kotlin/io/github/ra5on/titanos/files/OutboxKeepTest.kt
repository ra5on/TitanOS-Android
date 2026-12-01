package io.github.ra5on.titanos.files

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** F4 (App 1.04): gescheiterte, wiederholbare Uploads behalten ihre Kopie im Ausgang. */
@RunWith(RobolectricTestRunner::class)
class OutboxKeepTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun copy(outbox: File, n: String) = File(outbox, "$n/$n.pdf").apply { parentFile!!.mkdirs(); writeText(n) }

    private fun own(f: File, state: TransferState) =
        Transfer(0, f.name, Direction.Upload, "Docs", "r1", "", total = 1, state = state, source = Uri.fromFile(f).toString(), ownCopy = true, finishedAtMs = 0)

    @Test
    fun pruneKeepsCopiesOfFailedRetryableUploads() {
        val outbox = tmp.newFolder("outbox")
        val store = TransferStore(null)
        val failed = copy(outbox, "failed")
        val waiting = copy(outbox, "waiting")
        val done = copy(outbox, "done")
        val cancelled = copy(outbox, "cancelled")
        val orphan = copy(outbox, "orphan")
        val f = store.add(own(failed, TransferState.Failed))
        store.add(own(waiting, TransferState.Waiting))
        store.add(own(done, TransferState.Done))
        store.add(own(cancelled, TransferState.Cancelled))
        assertTrue(store.get(f.id)!!.retryable)

        Outbox.prune(outbox, store)

        assertTrue("„Erneut“ braucht die Kopie noch", failed.exists())
        assertTrue(waiting.exists())
        assertFalse(done.exists())
        assertFalse(cancelled.exists())
        assertFalse(orphan.exists())

        // Erst wenn der Auftrag weg ist, geht auch die Kopie.
        store.clearFinished()
        Outbox.prune(outbox, store)
        assertFalse(failed.exists())
    }

    @Test
    fun failedWithOwnCopyOutlivesTheAutomaticCleanup() {
        var now = 0L
        val store = TransferStore(null, clock = { now })
        val kept = store.add(own(File(tmp.root, "a.pdf"), TransferState.Failed))
        val plain = store.add(own(File(tmp.root, "b.pdf"), TransferState.Failed).copy(ownCopy = false))
        repeat(TransferStore.KEEP_DONE + 5) { i -> store.add(own(File(tmp.root, "d$i"), TransferState.Done)) }
        now = (TransferStore.KEEP_DAYS + 1) * 24 * 60 * 60 * 1000
        store.prune()
        assertNotNull(store.get(kept.id))
        assertEquals(null, store.get(plain.id))
    }
}
