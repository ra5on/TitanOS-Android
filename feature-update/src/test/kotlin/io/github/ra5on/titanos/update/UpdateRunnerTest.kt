package io.github.ra5on.titanos.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** „Über die App“ verlassen bricht ein Update nicht mehr ab (Durchsicht F, Teil A). */
class UpdateRunnerTest {
    @Test
    fun leavingThePageDoesNotCancelTheInstall() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var finished = false
        var job: Job? = null
        // Die Seite startet und wird dann verlassen (ihr Scope endet).
        val page = CoroutineScope(Job())
        page.launch { job = UpdateRunner.start { gate.await(); finished = true } }.join()
        page.cancel()
        // Solange es läuft, startet kein zweites.
        assertNull(UpdateRunner.start { })
        gate.complete(Unit)
        withTimeout(5_000) { job!!.join() }
        assertTrue(finished)
    }

    @Test
    fun failureIsReported() = runBlocking {
        val job = UpdateRunner.start { throw IOException("checksum") }!!
        withTimeout(5_000) { job.join() }
        assertEquals(UpdateStep.Failed("checksum"), UpdateState.step)
        UpdateState.step = UpdateStep.Idle
    }
}
