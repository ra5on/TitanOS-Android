package io.github.ra5on.titanos

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ra5on.titanos.home.DOCK_NOTIFICATIONS
import io.github.ra5on.titanos.home.DOCK_PHOTOS
import io.github.ra5on.titanos.home.HOME_WIDGET_KINDS
import io.github.ra5on.titanos.home.HomeModel
import io.github.ra5on.titanos.home.HomeScreen
import io.github.ra5on.titanos.home.Program
import io.github.ra5on.titanos.home.homePrograms
import io.github.ra5on.titanos.home.programKey
import io.github.ra5on.titanos.notify.Inbox
import io.github.ra5on.titanos.notify.NotifyRuntime
import io.github.ra5on.titanos.notify.NotifyScheduler
import io.github.ra5on.titanos.notify.NotifyTab
import io.github.ra5on.titanos.photos.PhotosTab
import io.github.ra5on.titanos.photos.homeTileText
import io.github.ra5on.titanos.photos.upToDate
import io.github.ra5on.titanos.widgets.redraw
import kotlinx.coroutines.launch

/** Der Inhalt über dem Dock: Startseite, Reiter, Programme und Seiten der App. */
@Composable
internal fun ShellContent(
    graph: AppGraph,
    shell: Shell,
    home: HomeModel,
    store: io.github.ra5on.titanos.home.HomeLayoutStore,
    files: io.github.ra5on.titanos.files.FilesModel,
    photos: io.github.ra5on.titanos.photos.PhotosModel,
    nav: @Composable () -> Unit,
    openProgram: (String) -> Unit,
    closeAll: () -> Unit,
    toastLater: () -> Unit,
    dockDrop: io.github.ra5on.titanos.home.DockDrop? = null,
    showMenu: Boolean = true,
    onTransfers: () -> Unit = {},
) {
    val context = LocalContext.current
    // Systemsteuerung: Reiter, die sie öffnet.
    LaunchedEffect(graph.openTab) {
        when (graph.openTab) {
            "files" -> { shell.tab = Tab.Files; files.push(io.github.ra5on.titanos.files.FilesRoute.Settings) }
            "notifications" -> shell.tab = Tab.Notifications
        }
        graph.openTab = null
    }
    // Widget „Fotos“: den Stand, den die Startseite zeigt, auch dort.
    val photoLine = homeTileText(photos.view)
    LaunchedEffect(photoLine, photos.view.upToDate, photos.view.settings.enabled) {
        val snap = io.github.ra5on.titanos.widgets.PhotosSnapshot(
            enabled = photos.view.settings.enabled,
            line = photoLine,
            upToDate = photos.view.upToDate,
            atMs = System.currentTimeMillis(),
        )
        if (io.github.ra5on.titanos.widgets.WidgetStore.savePhotos(context, snap)) {
            runCatching { io.github.ra5on.titanos.widgets.PhotosWidget().redraw(context) }
        }
    }
    // Tippen auf das Widget „Fotos“ öffnet den Reiter.
    LaunchedEffect(graph.openPhotos) {
        if (graph.openPhotos) {
            shell.tab = Tab.Photos
            graph.openPhotos = false
        }
    }
    // Ein NAS aus einem Link ist dazugekommen, aber nicht gewählt: sagen, wo man es findet.
    val quiet = graph.addedQuietly
    if (quiet != null) {
        val text = stringResource(R.string.nas_link_added, quiet)
        LaunchedEffect(quiet) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            graph.addedQuietly = null
        }
    }
    // Ein NAS hat die Kopplung beendet, andere sind noch da: sagen, welches.
    val ended = graph.endedByNas
    if (ended != null) {
        val text = stringResource(R.string.nas_ended, ended)
        LaunchedEffect(ended) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            graph.endedByNas = null
        }
    }
    val onHomeTab = shell.tab == Tab.Home && shell.compute == null && shell.admin == null && shell.ownedApp == null &&
        graph.openProgram == null && !graph.openAbout && !graph.openVpn && !graph.openNasList &&
        !graph.openAppSettings && !graph.openHomeSettings && !shell.watchPair
    io.github.ra5on.titanos.home.HomePolling(home, onHomeTab) { photos.refresh() }
    // Beim Öffnen der App: neue Mitteilungen holen und die Dauerverbindung prüfen
    // (Android kann sie beendet haben; eine Berechtigung kam vielleicht später).
    // Dazu den Startbildschirm neu lesen (im Web oder auf einem zweiten Gerät geändert).
    val resumeScope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        NotifyScheduler.arm(context)
        val job = resumeScope.launch { NotifyRuntime.fetch(context) }
        val layout = resumeScope.launch { if (shell.draft == null) store.load() }
        onPauseOrDispose {
            job.cancel()
            layout.cancel()
        }
    }
    // Getippte Mitteilung: zur Liste. Eine getippte Mitteilung schließt, was offen ist; sonst läge ihr Ziel dahinter.
    val openList by NotifyRuntime.openList.collectAsStateWithLifecycle()
    LaunchedEffect(openList) {
        if (openList) {
            closeAll()
            shell.tab = Tab.Notifications
            NotifyRuntime.listOpened()
        }
    }
    // Mitteilung mit Link: das Programm an dieser Stelle öffnen, über den Router wie jeder Link (Links.kt).
    val openLink by NotifyRuntime.openLink.collectAsStateWithLifecycle()
    LaunchedEffect(openLink) {
        val link = openLink ?: return@LaunchedEffect
        closeAll()
        openLink(context, graph, link) { shell.tab = Tab.Notifications }
        NotifyRuntime.linkOpened()
    }
    // Ein Treffer aus „Schnell finden“: was offen ist, schließt; dann über den Router (Palette.kt, Links.kt).
    LaunchedEffect(graph.paletteLink) {
        val link = graph.paletteLink ?: return@LaunchedEffect
        graph.paletteLink = null
        closeAll()
        openPaletteEntry(context, graph, link, home = { shell.tab = Tab.Home }, later = toastLater)
    }
    // Die Programme der Startseite (nach Rolle und Diensten) kennt auch die Palette (ohne eigene Docker-/Web-Apps, die sonst auf „Systemsteuerung“ fallen).
    LaunchedEffect(home.state.programs) { graph.paletteProgramIds = home.state.programs.filter { it.ownedApp == null }.map { it.id } }
    // Kurzbefehl „zuletzt geöffnet“: das Programm wie von der Startseite.
    LaunchedEffect(graph.openShortcut) {
        val id = graph.openShortcut ?: return@LaunchedEffect
        graph.openShortcut = null
        closeAll()
        openProgram(id)
    }
    // Innere Seiten (Ordner, Übertragungen) haben eigene Zurück-Handler, die zuerst greifen.
    if (shell.tab != Tab.Home) BackHandler { shell.tab = Tab.Home }
    shell.ownedApp?.let { key ->
        val current = home.state.programs.firstOrNull { it.ownedApp?.key == key }?.ownedApp
        // Preserve the running editor on a failed refresh. All NAS operations use its scoped connection.
        var last by remember(graph.pairing, key) { mutableStateOf(current) }
        androidx.compose.runtime.SideEffect { if (current != null) last = current }
        val app = current ?: last?.takeIf { home.state.loading || (home.state.catalog.incomplete && !home.state.catalog.denied) }
        if (app != null) {
            key(shell.epoch(key)) { OwnedAppLauncher(graph, app) { shell.ownedApp = null } }
            return
        } else if (!home.state.loading) {
            BackHandler { shell.ownedApp = null }
            io.github.ra5on.titanos.ui.components.TitanButton(stringResource(R.string.own_app_unreachable),
                { shell.ownedApp = null })
            return
        }
    }
    // Ablage und Werkzeuge (Speicher, Freigaben, Benutzer, Plugins, Werkzeuge): eigene Seiten über der Leiste (Admin.kt).
    shell.admin?.let { id ->
        key(shell.epoch(programKey(id))) { AdminProgram(id, graph) { shell.admin = null } }
        return
    }
    // „Startbildschirm und Dock“ (Entwurf 07), aus den App-Einstellungen oder „Schnell finden“.
    if (graph.openHomeSettings) {
        HomeDockSettingsHost(
            graph,
            store,
            homePrograms(home.state.programs),
            onEdit = {
                graph.openHomeSettings = false
                graph.openAppSettings = false
                shell.tab = Tab.Home
                startEditing(shell, store, home)
            },
            onBack = { graph.openHomeSettings = false },
        )
        return
    }
    // „NAS und Konten“: eigene Seite über der Leiste.
    if (graph.openNasList) {
        BackHandler { graph.openNasList = false }
        NasListPage(
            graph,
            onBack = { graph.openNasList = false },
            onAdd = { graph.openNasList = false; graph.beginAdd() },
            onPhotos = { graph.openNasList = false; graph.openPhotos = true },
        )
        return
    }
    // „Über die App“ mit Selbst-Update; die Mitteilung „Version … ist da“ öffnet es direkt.
    if (graph.openAbout) {
        BackHandler { graph.openAbout = false }
        var nasVersion by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { nasVersion = runCatching { graph.api?.system()?.version }.getOrNull()?.takeIf { it.isNotBlank() } }
        io.github.ra5on.titanos.update.AboutScreen(nasVersion, onBack = { graph.openAbout = false })
        return
    }
    // Eigenes VPN (feature-vpn): Seite über der Leiste.
    if (graph.openVpn) {
        // Android erlaubt nur ein VPN gleichzeitig: es gehört einem NAS; mit mehreren NAS steht dabei, welchem.
        val several = graph.profiles.size > 1
        val owner = graph.vpnOwner()
        val access = remember { runCatching { io.github.ra5on.titanos.vpn.VpnRuntime.store.profile() != null }.getOrDefault(false) }
        BackHandler { graph.openVpn = false }
        io.github.ra5on.titanos.vpn.VpnPage(
            onBack = { graph.openVpn = false },
            ownerNas = if (several && access && owner != null && owner.id != graph.activeId) owner.name else "",
            forNas = if (several) (owner ?: graph.activeProfile)?.name.orEmpty() else "",
        )
        return
    }
    PimLive(graph)
    graph.openProgram?.let { id ->
        key(shell.epoch(programKey(id))) { ProgramHost(graph, id) { graph.openProgram = null; graph.programLink = null } }
        return
    }
    // „Uhr koppeln“ (Paket G): die Uhr zeigt sechs Ziffern, diese App bestätigt sie.
    if (shell.watchPair) {
        BackHandler { shell.watchPair = false }
        io.github.ra5on.titanos.pairing.WatchPairScreen(
            addresses = graph.pairing?.addresses?.map { it.server }.orEmpty(),
            nas = remember(graph.pairing) { graph.connection() },
            onBack = { shell.watchPair = false },
        )
        return
    }
    // App-Einstellungen: unter den Seiten, die sie öffnet (Zurück dort führt hierher zurück).
    if (graph.openAppSettings) {
        AppSettingsPage(
            onBack = { graph.openAppSettings = false },
            onHome = { graph.openHomeSettings = true },
            onNasList = { graph.openNasList = true },
            onPim = { graph.programLink = null; graph.openProgram = PIM_SYNC },
            onVpn = { graph.openVpn = true },
            onWorkspace = { graph.programLink = null; graph.openProgram = WORKSPACE_SETTINGS },
            onWatch = { shell.watchPair = true },
            onUnpair = { shell.confirmUnpair = true },
        )
        return
    }
    // Rechnen (Docker, VMs, LXC, NVR, Terminal): eigene Seiten über der Leiste (Compute.kt).
    shell.compute?.let { id ->
        BackHandler { shell.compute = null }
        key(shell.epoch(programKey(id))) { ComputeProgram(id, graph) { shell.compute = null } }
        return
    }
    when (shell.tab) {
        Tab.Home -> {
            val programs = homePrograms(home.state.programs)
            val allowed = HOME_WIDGET_KINDS.filter { kind ->
                when (kind) {
                    "volumes" -> programs.any { it.id == "storage" }
                    "docker" -> programs.any { it.id == "docker" }
                    "vms" -> programs.any { it.id == "vms" }
                    else -> true
                }
            }
            HomeScreen(
                home.state,
                store.shown,
                draft = shell.draft,
                onDraft = { shell.draft = it },
                onDone = { d ->
                    shell.draft = null
                    saveHome(context, graph, store, d)
                },
                onProgram = { p: Program -> openProgram(p.id) },
                onSearch = { graph.openPalette = true },
                onNotifications = { closeAll(); shell.tab = Tab.Notifications },
                onMenu = { shell.drawer = true },
                showMenu = showMenu,
                onNas = { shell.nasSheet = true },
                onRepair = { shell.repairPin = home.state.changedPin },
                // Ins Dock nur, wenn es unter der Startseite steht.
                dockDrop = dockDrop,
                menuBadge = io.github.ra5on.titanos.update.UpdateHint.version != null,
                bellBadge = remember(NotifyRuntime.changes.collectAsStateWithLifecycle().value, graph.activeId) {
                    Inbox.unread(NotifyRuntime.inbox(context).snapshot()) > 0
                },
                continueWork = {
                    val connection = graph.connection()
                    io.github.ra5on.titanos.files.ContinueWork(
                        files,
                        onOpen = { route -> files.push(route); shell.tab = Tab.Files },
                        noteDraft = connection != null && io.github.ra5on.titanos.notes.ResumeNote.exists(context, connection.mediaScope),
                        onNote = {
                            if (connection != null && io.github.ra5on.titanos.notes.ResumeNote.available(context, connection) &&
                                graph.connection()?.mediaScope == connection.mediaScope) {
                                openProgram("notes")
                                true
                            } else false
                        },
                    )
                },
                banner = io.github.ra5on.titanos.update.UpdateHint.version?.takeIf { io.github.ra5on.titanos.update.UpdateHint.banner(context) }?.let { v ->
                    {
                        UpdateBanner(
                            v,
                            onUpdate = {
                                io.github.ra5on.titanos.update.UpdateHint.install(context)
                                // Fortschritt und Rückfragen zeigt „Über die App“.
                                closeAll()
                                graph.openAbout = true
                            },
                            onLater = { io.github.ra5on.titanos.update.UpdateHint.dismiss(context) },
                        )
                    }
                },
                title = homeNasTitle(graph, home.state.hostname),
                node = graph.pairing?.nodeName?.takeIf { it.isNotBlank() && graph.pairing?.node?.isNotEmpty() == true },
                photos = homeTileText(photos.view),
                onPhotos = { shell.tab = Tab.Photos },
                widgetsAllowed = allowed,
                wiggle = !reduceMotion(context),
                firstPage = shell.homeFirst,
                canEdit = store.loaded && home.state.programs.isNotEmpty(),
            )
        }
        Tab.Apps -> {
            // Reiter „Apps“ (1.04): Programme, Docker-Apps und VMs mit Zustand wie im Web.
            val pairing = graph.pairing
            val compute = remember(graph.activeId, pairing) {
                pairing?.let { io.github.ra5on.titanos.compute.ComputeAccess.forPairing(graph.shared, it, graph.sessions) }
            }
            val data = remember(compute) { io.github.ra5on.titanos.workspace.DeskData(compute) }
            val role = graph.sessions.user?.role
            val programs = homePrograms(home.state.programs)
            val admin = role == "owner" || role == "admin"
            val canDocker = admin && programs.any { it.id == "docker" }
            val canVms = admin && programs.any { it.id == "vms" }
            AppsTab(
                onChooseNas = { graph.openNasList = true },
                catalog = home.state.catalog,
                disabled = home.state.disabled,
                programs = programs,
                docker = data.docker?.map { AppsEntry(it.key, it.label, it.running) },
                vms = data.vms?.map { AppsEntry(it.key, it.label, it.running) },
                canDocker = canDocker, canVms = canVms,
                onProgram = openProgram,
                onDocker = { app -> openLink(context, graph, "/docker/apps/" + android.net.Uri.encode(app), toastLater) },
                onVm = { vm -> openLink(context, graph, "/vms?vm=" + android.net.Uri.encode(vm), toastLater) },
                load = {
                    home.load()
                    val dockerOk = !canDocker || data.dockerList()?.isSuccess == true
                    val vmsOk = !canVms || data.vmList()?.isSuccess == true
                    dockerOk to vmsOk
                },
            )
        }
        Tab.Account -> AccountTab(
            graph,
            onProgram = openProgram,
            onAppSettings = { closeAll(); graph.openAppSettings = true },
            onHomeSettings = { closeAll(); graph.openHomeSettings = true },
            onTransfers = onTransfers,
            onAbout = { closeAll(); graph.openAbout = true },
            onUnpair = { shell.confirmUnpair = true },
        )
        Tab.Files -> io.github.ra5on.titanos.files.FilesTab(files, nav)
        Tab.Photos -> key(shell.epoch(DOCK_PHOTOS)) { PhotosTab(photos, nav, files) }
        Tab.Notifications -> key(shell.epoch(DOCK_NOTIFICATIONS)) { NotifyTab(nav) }
    }
}
