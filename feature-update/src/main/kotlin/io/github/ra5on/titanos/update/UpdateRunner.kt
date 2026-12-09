package io.github.ra5on.titanos.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Laden und Installieren eines Updates, unabhängig von der Seite, die es
 * startet: Wer „Über die App“ verlässt, bricht es nicht mehr ab. Läuft schon
 * eines, startet kein zweites. Ein Fehler landet in [UpdateState].
 */
internal object UpdateRunner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var current: Job? = null

    /** Startet [block]; null, wenn schon eine Installation läuft. */
    @Synchronized
    fun start(block: suspend () -> Unit): Job? {
        if (current?.isActive == true || UpdateState.installInProgress) return null
        return scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateState.step = UpdateStep.Failed(e.message ?: e.javaClass.simpleName)
            }
        }.also { current = it }
    }
}
