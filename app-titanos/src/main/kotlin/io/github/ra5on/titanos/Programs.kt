package io.github.ra5on.titanos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.ra5on.titanos.mail.MailApp
import io.github.ra5on.titanos.pim.CalendarApp
import io.github.ra5on.titanos.pim.ContactsApp
import io.github.ra5on.titanos.notify.NotifyApi

/** Die Programme der Startseite, die die App in voller Größe zeigt (Kyce unter der Kennung `agent` wie im Web, PLAN 116 F1). */
internal val PROGRAMS = setOf("mail", "calendar", "contacts", KYCE_PROGRAM, "notes")

/**
 * Kyce (ab TitanOS 1.92) hat die Kennung des alten KI-Agenten (apps.ts im Web:
 * Docks und Plätze behalten es). Es öffnet die Kyce-App, ohne sie Einstellungen › Kyce.
 */
internal const val KYCE_PROGRAM = "agent"

/** Die Einstellung „Arbeitsplatz“ (Automatisch/Immer/Nie, eigene Einrichtung für Android). */
internal const val WORKSPACE_SETTINGS = "workspace"

/** Die Seite „Kontakte und Kalender“ (Abgleich mit den Apps des Handys). */
internal const val PIM_SYNC = "pimsync"

/**
 * Mail, Kalender oder Kontakte. Je Kopplung eine Verbindung für Anfragen und
 * eine mit langer Lesezeit für die Live-Ströme (`/mail/events`, `/calendar/stream`).
 */
@Composable
internal fun ProgramHost(graph: AppGraph, id: String, onClose: () -> Unit) {
    if (id in SETTINGS_PROGRAMS) return SettingsProgram(graph, id, onClose)
    // Links aus anderen Programmen (Links.kt): Ablage und Werkzeuge, Rechnen und Dateien an ihrer Stelle.
    if (id in ADMIN_PROGRAMS || id in COMPUTE_PROGRAMS || id == FILES_PROGRAM) return LinkedProgram(graph, id, onClose)
    val pairing = graph.pairing ?: return
    if (id == WORKSPACE_SETTINGS) {
        io.github.ra5on.titanos.workspace.WorkspaceSettingsPage(onClose)
        return
    }
    if (id == KYCE_PROGRAM) {
        KyceProgram(graph, onClose)
        return
    }
    val nas = remember(pairing) { graph.connection() } ?: return
    if (id == "notes") {
        io.github.ra5on.titanos.notes.NotesRoot(nas, onClose)
        return
    }
    val stream = remember(pairing) { graph.connection(NotifyApi.streamClient(graph.shared)) } ?: return
    // „Mit Kyce öffnen“ im Kopf von Mail, Kalender und Kontakte, wenn das Konto Kyce hat.
    androidx.compose.runtime.CompositionLocalProvider(io.github.ra5on.titanos.ui.LocalKyceOn provides rememberKyceOn(graph)) { ProgramBody(graph, id, nas, stream, onClose) }
}

/** Ob das Konto des gewählten NAS Kyce hat (`services.kyce`, TitanOS 1.92); false bis zur Antwort und bei älteren NAS. */
@Composable
internal fun rememberKyceOn(graph: AppGraph): Boolean {
    val pairing = graph.pairing
    val on = androidx.compose.runtime.produceState(false, pairing) {
        value = pairing != null && runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { graph.api?.services()?.get("kyce") == true }
        }.getOrDefault(false)
    }
    return on.value
}

/** Das Programm Kyce: die Kyce-App, wenn sie installiert ist, sonst Einstellungen › Kyce. */
@Composable
internal fun KyceProgram(graph: AppGraph, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var installed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(io.github.ra5on.titanos.ui.Kyce.installed(context)) }
    var failed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(context) {
        installed = io.github.ra5on.titanos.ui.Kyce.installed(context)
        if (installed) failed = false
        onPauseOrDispose { }
    }
    if (installed && !failed) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (io.github.ra5on.titanos.ui.Kyce.open(context)) onClose() else failed = true
        }
        return
    }
    val path = io.github.ra5on.titanos.model.SYSTEM_APPS.first { it.id == KYCE_PROGRAM }.href
    NasWebLauncher(graph, "Kyce", path, onClose)
}

@Composable
private fun ProgramBody(graph: AppGraph, id: String, nas: io.github.ra5on.titanos.net.NasConnection, stream: io.github.ra5on.titanos.net.NasConnection, onClose: () -> Unit) {
    when (id) {
        "mail" -> MailApp(nas, stream, onClose, start = graph.programLink?.let { io.github.ra5on.titanos.mail.MailStart.fromLink(it) } ?: io.github.ra5on.titanos.mail.MailStart.Boxes)
        "calendar" -> CalendarApp(nas, stream, onClose)
        "contacts" -> ContactsApp(nas, stream, onClose)
        PIM_SYNC -> io.github.ra5on.titanos.pim.sync.SyncScreen(nas, onClose)
        else -> onClose()
    }
}

/** Solange die App sichtbar ist: Änderungen am NAS stoßen den Abgleich mit Kontakte/Kalender an. */
@Composable
internal fun PimLive(graph: AppGraph) {
    val pairing = graph.pairing ?: return
    val stream = remember(pairing) { graph.connection(NotifyApi.streamClient(graph.shared)) } ?: return
    io.github.ra5on.titanos.pim.PimLiveSync(stream)
}
