package io.github.ra5on.titanos

import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ra5on.titanos.agent.app.AgentRoot
import io.github.ra5on.titanos.agent.app.SharedDevicePrefs
import io.github.ra5on.titanos.agent.chat.AgentApi
import io.github.ra5on.titanos.agent.chat.AgentModel
import io.github.ra5on.titanos.agent.chat.ChatCache
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.notify.NotifyApi
import io.github.ra5on.titanos.notify.NotifyRuntime
import io.github.ra5on.titanos.ui.components.EmptyState
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.workspace.Program
import io.github.ra5on.titanos.workspace.Win
import io.github.ra5on.titanos.workspace.Workspace
import io.github.ra5on.titanos.workspace.WorkspaceSettings
import io.github.ra5on.titanos.workspace.WorkspaceState
import io.github.ra5on.titanos.workspace.showWorkspace
import java.io.File
import io.github.ra5on.titanos.settings.pages.hardware.NasPowerDialog
import kotlinx.coroutines.launch

/*
 * Arbeitsplatz wie im Web in der TitanOS-App (PLAN 116 F1): Einstellung
 * Automatisch/Immer/Nie (feature-workspace WorkspaceSettings), die Fenster
 * zeigen die Programme der App. AppRoot ruft nur [workspaceFirst].
 */

/** Programme, die es im Web nicht als eigenes Programm gibt, die App aber hat (Menü der Startseite). */
private val EXTRA = listOf(
    Triple("vpn", "shield", "green"),
    Triple("about", "overview", "grey"),
    Triple(PIM_SYNC, "calendar", "teal"),
)

/**
 * Zeigt den Arbeitsplatz, wenn er erscheinen soll, und sagt es zurück; sonst
 * zeichnet die App die Handy-Gestaltung wie bisher. Sind Fenster offen, bleibt
 * er auch in einem schmaleren Fenster (wie im Web).
 */
@Composable
internal fun workspaceFirst(graph: AppGraph): Boolean {
    val pairing = graph.pairing ?: return false
    val context = LocalContext.current
    val settings = remember { WorkspaceSettings.of(context) }
    val width = LocalConfiguration.current.screenWidthDp
    // Ein Kontext ohne Bildschirm (Robolectric, umgebaute Kontexte) wirft hier; dann gilt der eingebaute.
    val external = runCatching { context.display }.getOrNull()?.displayId?.let { it != Display.DEFAULT_DISPLAY } == true
    val state = remember(pairing) {
        WorkspaceState(
            ComputeAccess.forPairing(graph.shared, pairing, graph.sessions),
            settings,
            // Fenster, „Zuletzt“ und eigene Einrichtung je NAS: ein anderes NAS hat andere Programme
            // (beim Umschalten beginnt MainShell neu und lädt die Einrichtung des neuen NAS).
            graph.activeId + "/" + pairing.user,
            { graph.sessions.user?.role ?: "user" },
            graph.scope,
            directNas = pairing.node.isEmpty(),
        )
    }
    // Nur in dieser Sitzung gezeigt hält er sich (gemerkte Fenster vom letzten Mal halten ihn nicht am Handy fest).
    var shown by remember(pairing) { mutableStateOf(false) }
    if (!showWorkspace(settings.mode, width, external, holding = shown && state.wm.windows.isNotEmpty())) {
        shown = false
        return false
    }
    shown = true
    WorkspaceRoutes(graph, state)
    // Hauptmenü wie im Web: Sperren (die App, mit Fingerabdruck oder Geräte-PIN), Neustart und Herunterfahren des NAS.
    var power by remember { mutableStateOf<Boolean?>(null) }
    val env = rememberEnv(graph) { path -> openWebPath(context, graph, path) {} }
    state.onPower = if (env != null) { restart -> power = restart } else null
    // Mehrere NAS: Umschalten beginnt MainShell neu (key(nasEpoch)), der Arbeitsplatz lädt die Einrichtung des neuen NAS.
    // Gleiche Namen (zwei NAS „pc“): die Adresse dazu, sonst wäre Umschalten Raten.
    state.nasList = graph.profiles.map { p ->
        val twice = graph.profiles.count { it.name == p.name } > 1
        p.id to (if (twice) p.name + " · " + p.pairing.addresses.firstOrNull()?.server.orEmpty() else p.name)
    }
    state.activeNas = graph.activeId
    state.onSwitchNas = { id -> graph.switchTo(id) }
    state.onNasList = { state.open("app:naslist") }
    state.onLock = if (io.github.ra5on.titanos.ui.guard.Guard.available(context)) { { AppLockNow.requests++ } } else null
    // Eine Suche für alles: das Suchfeld der oberen Leiste öffnet „Schnell finden“ (Palette.kt) wie Strg/⌘+K.
    state.onSearch = { graph.openPalette = true }
    Workspace(
        state,
        program = { win, close ->
            val first = state.wm.windows.firstOrNull { it.app == "app:files" }?.id
            androidx.compose.runtime.CompositionLocalProvider(
                LocalFirstFilesWindow provides first,
                io.github.ra5on.titanos.agent.panel.LocalAgentOpener provides agentOpener(graph),
            ) { WorkspaceProgram(graph, win, close, state.programOf(win.app)) }
        },
        onAppearance = { state.open("app:settings", "/settings/appearance") },
        overlay = {
            val restart = power
            if (restart != null && env != null) NasPowerDialog(env, restart) { power = null }
        },
    )
    return true
}

/** Was sonst die Handy-Gestaltung öffnet (Mitteilung, Widget, Kachel), öffnet hier ein Fenster. */
@Composable
private fun WorkspaceRoutes(graph: AppGraph, state: WorkspaceState) {
    val context = LocalContext.current
    val labels = mapOf(
        "vpn" to stringResource(io.github.ra5on.titanos.vpn.R.string.vpn_title),
        "about" to stringResource(io.github.ra5on.titanos.home.R.string.home_menu_about),
        PIM_SYNC to stringResource(io.github.ra5on.titanos.pim.R.string.sync_title),
    )
    LaunchedEffect(state.programs) {
        val extra = EXTRA.map { (id, glyph, gradient) -> Program("app:$id", labels.getValue(id), glyph, gradient, "android") }
        if (state.programs.isNotEmpty() && state.programs.none { it.key == "app:vpn" }) state.programs = state.programs + extra
    }
    // „Schnell finden“: die Programme der Startseite, die es hier gibt, und ein Treffer öffnet sein Fenster.
    LaunchedEffect(state.programs) {
        val home = io.github.ra5on.titanos.home.ALL_PROGRAMS.map { it.id }.toSet()
        graph.paletteProgramIds = state.programs.map { it.key.removePrefix("app:") }.filter { it in home }
    }
    LaunchedEffect(graph.paletteLink) {
        val link = graph.paletteLink ?: return@LaunchedEffect
        graph.paletteLink = null
        openPaletteEntry(context, graph, link, home = {}, later = {})
    }
    LaunchedEffect(graph.openProgram) {
        val id = graph.openProgram ?: return@LaunchedEffect
        state.open("app:$id", graph.programLink.orEmpty())
        graph.openProgram = null
        graph.programLink = null
    }
    // Reiter aus der Systemsteuerung (Dateien › Einstellungen, Mitteilungen): hier als Fenster.
    LaunchedEffect(graph.openTab) {
        when (graph.openTab) {
            "files" -> { state.open("app:files"); graph.files?.push(io.github.ra5on.titanos.files.FilesRoute.Settings) }
            "notifications" -> state.open("app:notifications")
            null -> return@LaunchedEffect
        }
        graph.openTab = null
    }
    LaunchedEffect(graph.openPhotos) { if (graph.openPhotos) { state.open("app:photos"); graph.openPhotos = false } }
    // Mitteilung einer Übertragung: Dateien mit der Seite „Übertragungen“.
    LaunchedEffect(graph.openTransfers) {
        if (graph.openTransfers) {
            state.open("app:files")
            graph.files?.let { f -> if (f.route != io.github.ra5on.titanos.files.FilesRoute.Transfers) f.push(io.github.ra5on.titanos.files.FilesRoute.Transfers) }
            graph.openTransfers = false
        }
    }
    LaunchedEffect(graph.openAbout) { if (graph.openAbout) { state.open("app:about"); graph.openAbout = false } }
    LaunchedEffect(graph.openVpn) { if (graph.openVpn) { state.open("app:vpn"); graph.openVpn = false } }
    // Startbildschirm und Dock der Handy-Gestaltung (PLAN 117): hier als Fenster; die App-Einstellungen gibt es nur am Handy.
    LaunchedEffect(graph.openHomeSettings) { if (graph.openHomeSettings) { state.open("app:homedock"); graph.openHomeSettings = false } }
    LaunchedEffect(graph.openAppSettings) { graph.openAppSettings = false }
    val openList by NotifyRuntime.openList.collectAsStateWithLifecycle()
    LaunchedEffect(openList) { if (openList) { state.open("app:notifications"); NotifyRuntime.listOpened() } }
    val openLink by NotifyRuntime.openLink.collectAsStateWithLifecycle()
    LaunchedEffect(openLink) {
        val link = openLink ?: return@LaunchedEffect
        // Über den Router (Links.kt): `/backups`, `/logs`, `/apps` heißen in der App anders.
        when (val target = linkTarget(link)) {
            is LinkTarget.Program -> state.open("app:${target.id}", target.link)
            else -> openLink(context, graph, link) {}
        }
        NotifyRuntime.linkOpened()
    }
    PimLive(graph)
    // Wie MainShell: beim Öffnen der App neue Mitteilungen holen und die Dauerverbindung prüfen.
    val resumeScope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        io.github.ra5on.titanos.notify.NotifyScheduler.arm(context)
        val job = resumeScope.launch { NotifyRuntime.fetch(context) }
        onPauseOrDispose { job.cancel() }
    }
}

/** Der Inhalt eines Fensters: das Programm der App zu [Win.app]. */
@Composable
internal fun WorkspaceProgram(graph: AppGraph, win: Win, close: () -> Unit, selected: Program? = null) {
    val id = win.app.removePrefix("app:")
    when {
        win.app.startsWith("docker:") || win.app.startsWith("webapp:") -> {
            if (selected == null) Later()
            else OwnedAppLauncher(
                graph,
                io.github.ra5on.titanos.home.OwnedApp(selected.key, selected.label, selected.image, selected.path),
                close,
            )
        }
        id == "files" -> FilesWindow(graph, win)
        id == "photos" -> graph.photos?.let { io.github.ra5on.titanos.photos.PhotosTab(it, {}, graph.files) }
        id == "notifications" -> io.github.ra5on.titanos.notify.NotifyTab(nav = {})
        id == "agent" -> AgentWindow(graph, win.href)
        id == "nod" -> NodProgram(graph, close)
        id in PROGRAMS || id == PIM_SYNC -> PimWindow(graph, id, win.href, close)
        // Links (Mitteilungen, Systemsteuerung, andere Programme) landen an ihrer Stelle (Links.kt, I1).
        id == "appcenter" -> ComputeProgramAt("docker", graph, win.href.ifEmpty { "/docker/catalog" }, close)
        id in ADMIN_PROGRAMS -> AdminProgramAt(id, graph, win.href.ifEmpty { null }, close)
        id in COMPUTE_PROGRAMS -> ComputeProgramAt(id, graph, win.href.ifEmpty { null }, close)
        id == "vpn" -> io.github.ra5on.titanos.vpn.VpnPage(onBack = close)
        id == "about" -> {
            var nasVersion by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) { nasVersion = runCatching { graph.api?.system()?.version }.getOrNull()?.takeIf { it.isNotBlank() } }
            io.github.ra5on.titanos.update.AboutScreen(nasVersion, onBack = close)
        }
        // Systemsteuerung und Konto (E); Sicherheit und Sicherung sind Seiten der Systemsteuerung wie im Web.
        id in SETTINGS_PROGRAMS -> SettingsProgram(graph, id, close, start = win.href.ifEmpty { null })
        id == "security" -> SettingsProgram(graph, "settings", close, start = win.href.ifEmpty { "/settings/firewall" })
        id == "backup" -> SettingsProgram(graph, "settings", close, start = win.href.ifEmpty { "/settings/backups" })
        id == WORKSPACE_SETTINGS -> io.github.ra5on.titanos.workspace.WorkspaceSettingsPage(close)
        id == "homedock" -> HomeDockSettingsHost(
            graph,
            rememberHomeStore(graph),
            io.github.ra5on.titanos.home.homePrograms(io.github.ra5on.titanos.home.ALL_PROGRAMS.filter { it.id in graph.paletteProgramIds }),
            onEdit = close,
            onBack = close,
        )
        id == "naslist" -> NasListPage(graph, onBack = close, onAdd = { close(); graph.beginAdd() }, onPhotos = { graph.openPhotos = true })
        else -> Later()
    }
}

@Composable
private fun Later() {
    Box(Modifier.fillMaxSize().background(Titan.colors.bg).padding(24.dp)) {
        EmptyState(stringResource(io.github.ra5on.titanos.workspace.R.string.ws_title), stringResource(R.string.app_later_toast))
    }
}

/**
 * Dateien in einem Fenster. Das erste Dateien-Fenster nimmt das Modell der App
 * (Systemsteuerung › Dateien, Teilen, Widgets führen dorthin); jedes weitere
 * hat ein eigenes Modell mit eigenem Ordner und eigener Auswahl.
 */
@Composable
private fun FilesWindow(graph: AppGraph, win: Win) {
    val context = LocalContext.current
    val workspaceFirstFiles = LocalFirstFilesWindow.current
    val shared = graph.files ?: return
    val api = graph.api ?: return
    val model = if (workspaceFirstFiles == win.id) shared else remember(win.id, api) {
        io.github.ra5on.titanos.files.FilesModel(context.applicationContext, api, graph.transfers, graph.scope, graph.offline)
    }
    // `/files?root=…&path=…` aus einem Link: diesen Ordner zeigen.
    LaunchedEffect(model, win.href) {
        val root = queryValue(win.href, "root")
        if (root != null) model.openAt(root, queryValue(win.href, "path").orEmpty())
    }
    if (model !== shared) androidx.compose.runtime.DisposableEffect(model) { onDispose { model.dispose() } }
    io.github.ra5on.titanos.files.FilesTab(model, nav = {})
}

/** Kennung des ersten (ältesten) Dateien-Fensters. */
internal val LocalFirstFilesWindow = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

/** Mail, Kalender, Kontakte und der Abgleich in einem Fenster; [href] ist die Stelle (`/mail?…`). */
@Composable
private fun PimWindow(graph: AppGraph, id: String, href: String, close: () -> Unit) {
    val pairing = graph.pairing ?: return
    val nas = remember(pairing) { graph.connection() } ?: return
    if (id == "notes") {
        io.github.ra5on.titanos.notes.NotesRoot(nas, close)
        return
    }
    val stream = remember(pairing) { graph.connection(NotifyApi.streamClient(graph.shared)) } ?: return
    when (id) {
        "mail" -> io.github.ra5on.titanos.mail.MailApp(nas, stream, close, start = href.takeIf { it.isNotEmpty() }?.let { io.github.ra5on.titanos.mail.MailStart.fromLink(it) } ?: io.github.ra5on.titanos.mail.MailStart.Boxes)
        "calendar" -> io.github.ra5on.titanos.pim.CalendarApp(nas, stream, close)
        "contacts" -> io.github.ra5on.titanos.pim.ContactsApp(nas, stream, close)
        else -> io.github.ra5on.titanos.pim.sync.SyncScreen(nas, close)
    }
}

/** Das Modell des Agenten für eine Kopplung (AppGraph.agentModel). */
internal fun agentModelFor(app: android.app.Application, nasId: String, pairing: io.github.ra5on.titanos.net.Pairing, shared: okhttp3.OkHttpClient, sessions: io.github.ra5on.titanos.net.SessionManager, scope: kotlinx.coroutines.CoroutineScope): AgentModel {
    val stream = AgentApi.streamClient(shared)
    return AgentModel(
        AgentApi(NasConnection.toPairedNas(shared, pairing, sessions), NasConnection.toPairedNas(stream, pairing, sessions)),
        ChatCache(File(app.filesDir, "agent-titanos-$nasId.json")),
        scope,
        prefs = SharedDevicePrefs(app),
    )
}

/** Öffnet den Agenten in dieser App (Assistent, Notizen, Mitteilung einer Antwort). */
internal fun openAgentIn(context: android.content.Context, chatId: String?) {
    context.startActivity(
        android.content.Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_AGENT_CHAT, chatId.orEmpty())
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
}

/** Extra: einen Chat des Agenten öffnen ("" ein neuer). Die Mitteilung einer Antwort nennt ihn `chat`. */
internal const val EXTRA_AGENT_CHAT = "chat"

/**
 * Der KI-Agent in der TitanOS-App wie das Agent-Fenster im Web (feature-agent),
 * über die Kopplung dieser App. Seit 1.01 der einzige Ort des Agenten am Handy;
 * die Agent-App wird nicht weiterentwickelt. [href] `/agent?chat=<id>` öffnet einen Chat.
 */
@Composable
internal fun AgentWindow(graph: AppGraph, href: String = "", onClose: (() -> Unit)? = null) {
    val pairing = graph.pairing ?: return
    val context = LocalContext.current
    val model = remember(pairing) { graph.agentModel() } ?: return
    var open by remember(href) { mutableStateOf(if (href.contains("chat=")) href.substringAfter("chat=").substringBefore('&') else null) }
    io.github.ra5on.titanos.agent.app.AgentEntry(model.api.personal, ask = graph.pendingAsk,
        href = href, navigate = { openLink(context, graph, it) { graph.paletteLink = it } },
        close = onClose, taken = { graph.pendingAsk = null }, open = open, opened = { open = null }, jobId = android.net.Uri.parse(href).getQueryParameter("job")) {
    AgentRoot(
        model,
        // „Agent fragen“ von außen (Teilen, Widget, Kurzbefehl): nur ins Eingabefeld eines neuen Chats.
        ask = graph.pendingAsk,
        onAskTaken = { graph.pendingAsk = null },
        open = open,
        onOpenTaken = { open = null },
        versionName = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }.getOrDefault(""),
        hostname = pairing.hostname,
        user = pairing.user,
        onUnpair = { graph.forget() },
    )
    }
}
