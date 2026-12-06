package io.github.ra5on.titanos

import io.github.ra5on.titanos.ui.components.Snackbar
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ra5on.titanos.home.DOCK_FILES
import io.github.ra5on.titanos.home.DOCK_HOME
import io.github.ra5on.titanos.home.DOCK_NOTIFICATIONS
import io.github.ra5on.titanos.home.DOCK_PHOTOS
import io.github.ra5on.titanos.home.HOME_WIDGET_KINDS
import io.github.ra5on.titanos.home.HomeModel
import io.github.ra5on.titanos.home.HomeScreen
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.Program
import io.github.ra5on.titanos.home.WidgetItem
import io.github.ra5on.titanos.home.dockEntries
import io.github.ra5on.titanos.home.homePrograms
import io.github.ra5on.titanos.home.programIdOf
import io.github.ra5on.titanos.home.programKey
import io.github.ra5on.titanos.notify.Inbox
import io.github.ra5on.titanos.notify.NotifyRuntime
import io.github.ra5on.titanos.notify.NotifyScheduler
import io.github.ra5on.titanos.notify.NotifyTab
import io.github.ra5on.titanos.photos.PhotosTab
import io.github.ra5on.titanos.photos.homeTileText
import io.github.ra5on.titanos.photos.upToDate
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.components.wallpaper
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.widgets.redraw
import kotlinx.coroutines.launch
import io.github.ra5on.titanos.home.R as HomeR

/** Reiter der App; Apps und Konto seit 1.04 (Leiste wie im Web, PLAN §148 C11/C12). Neue Werte hinten (gespeichert als Name). */
internal enum class Tab { Home, Files, Photos, Notifications, Apps, Account }

/**
 * Was in der Handy-Gestaltung offen ist. Alles an einer Stelle, damit „Start“
 * im Dock alles auf einmal schließt (Entwurf 06: „statt viermal Zurück“).
 */
internal class Shell(tab: Tab = Tab.Home, admin: String? = null, compute: String? = null) {
    var tab by mutableStateOf(tab)
    var admin by mutableStateOf(admin)
    var compute by mutableStateOf(compute)
    var ownedApp by mutableStateOf<String?>(null)
    var watchPair by mutableStateOf(false)
    var drawer by mutableStateOf(false)

    /** Blatt des NAS-Knopfs auf der Startseite (1.02). */
    var nasSheet by mutableStateOf(false)

    /** Beim Ziehen von der Startseite ins Dock: Platzhalter an dieser Stelle (1.02). */
    var dockSlot by mutableStateOf<Int?>(null)
    var repairPin by mutableStateOf<String?>(null)
    var confirmUnpair by mutableStateOf(false)

    /** Startbildschirm im Bearbeiten (null: nicht). */
    var draft by mutableStateOf<PhonePrefs?>(null)

    /** Je Platz im Dock: ein zweites Tippen erhöht ihn, das Programm fängt an seinem Anfang neu an. */
    val epochs = mutableStateMapOf<String, Int>()
    var homeFirst by mutableIntStateOf(0)

    fun epoch(key: String): Int = epochs[key] ?: 0
    fun bump(key: String) {
        epochs[key] = epoch(key) + 1
    }

    companion object {
        val Saver = listSaver<Shell, String?>(
            save = { listOf(it.tab.name, it.admin, it.compute) },
            restore = { Shell(Tab.valueOf(it[0] ?: Tab.Home.name), it[1], it[2]) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MainShell(graph: AppGraph) {
    // Systemsteuerung: Darstellung des Kontos (auch am Arbeitsplatz).
    LaunchedEffect(graph.activeId) { graph.checkPublicCertificates() }
    AppearanceSync(graph)
    // Arbeitsplatz wie im Web (feature-workspace, WorkspaceHost.kt): am Monitor und in breiten Fenstern.
    if (workspaceFirst(graph)) return
    val context = LocalContext.current
    val shell = rememberSaveable(saver = Shell.Saver) { Shell() }
    val api = graph.api ?: return
    val files = graph.files ?: return
    val photos = graph.photos ?: return
    val pairing = graph.pairing ?: return
    // Je Kopplung (und Cluster-Knoten) ein eigenes Modell, sonst behielte es nach neuem Koppeln die alte Verbindung.
    val home: HomeModel = viewModel(key = "home-" + graph.activeId + "-" + pairing.device + "-" + pairing.node + "-" + pairing.addresses.hashCode()) {
        val compute = io.github.ra5on.titanos.compute.ComputeAccess.forPairing(graph.shared, pairing, graph.sessions)
        HomeModel(api, { graph.sessions.user?.role ?: "user" }, pairing.nodeName.ifBlank { pairing.hostname }, directNas = pairing.node.isEmpty(), ownApps = {
            ownApps(compute, direct = pairing.node.isEmpty())
        }) { kind ->
            // Widgets „Container“ und „VMs“ mit denselben Listen wie am Arbeitsplatz.
            val data = io.github.ra5on.titanos.workspace.DeskData(compute)
            if (kind == "docker") {
                data.dockerList()
                data.docker?.map { WidgetItem(it.key, it.label, it.running) }
            } else {
                data.vmList()
                data.vms?.map { WidgetItem(it.key, it.label, it.running) }
            }
        }
    }
    val store = rememberHomeStore(graph)
    val shown = store.shown
    val programs = homePrograms(home.state.programs)
    val programKeys = programs.map { programKey(it.id) }
    // Im Bearbeiten das Dock des Entwurfs (Ablegen von der Startseite gilt sofort, gespeichert mit „Fertig“).
    val entries = dockEntries((shell.draft ?: shown).dock, listOf(DOCK_NOTIFICATIONS) + programKeys)
    val dockGeometry = remember { io.github.ra5on.titanos.ui.components.DockGeometry() }
    val reach = with(androidx.compose.ui.platform.LocalDensity.current) { 32.dp.toPx() }
    val currentEntries by androidx.compose.runtime.rememberUpdatedState(entries)
    val dockDrop = remember(dockGeometry) {
        object : io.github.ra5on.titanos.home.DockDrop {
            override fun slotAt(window: androidx.compose.ui.geometry.Offset): Int? =
                if (currentEntries.size >= io.github.ra5on.titanos.home.DOCK_MAX) null else dockGeometry.slotAt(window, reach)
            override fun hover(slot: Int?) {
                shell.dockSlot = slot
            }
            override fun drop(key: String, slot: Int) {
                shell.dockSlot = null
                shell.draft?.let {
                    val updated = io.github.ra5on.titanos.home.dockInsert(it, currentEntries, key, slot)
                    if (updated != it) shell.draft = updated.copy(dock = updated.dock.copy(bar = io.github.ra5on.titanos.home.BAR_DOCK))
                }
            }
        }
    }

    // Widgets, deren Daten die Startseite holt (Container und VMs nur, wenn sie dort stehen).
    val kinds = (shell.draft ?: shown).widgets.map { it.kind }.toSet()
    LaunchedEffect(kinds) {
        if (home.widgetKinds != kinds) {
            home.widgetKinds = kinds
            home.refresh()
        }
    }

    fun saveDraft() {
        val d = shell.draft ?: return
        shell.draft = null
        saveHome(context, graph, store, io.github.ra5on.titanos.home.dropEmptyPages(d))
    }

    /** Schließt alles über der Startseite (Programme, Seiten der App, Seitenmenü). */
    fun closeAll() {
        saveDraft()
        shell.admin = null
        shell.compute = null
        shell.ownedApp = null
        shell.watchPair = false
        shell.drawer = false
        shell.nasSheet = false
        graph.openProgram = null
        graph.programLink = null
        graph.openNasList = false
        graph.openAbout = false
        graph.openVpn = false
        graph.openAppSettings = false
        graph.openHomeSettings = false
    }

    /** Dateien › Übertragungen (Seitenmenü, Mitteilung). */
    fun showTransfers() {
        closeAll()
        shell.tab = Tab.Files
        files.toRoot()
        files.push(io.github.ra5on.titanos.files.FilesRoute.Transfers)
    }
    LaunchedEffect(graph.openTransfers) {
        if (graph.openTransfers) {
            showTransfers()
            graph.openTransfers = false
        }
    }
    // Übertragungen › Lauf der Foto-Sicherung: der Reiter Fotos.
    LaunchedEffect(files) { files.openPhotos = { closeAll(); shell.tab = Tab.Photos } }

    val later = stringResource(R.string.app_later_toast)
    val toastLater = { Toast.makeText(context, later, Toast.LENGTH_SHORT).show() }

    /** Ein Programm wie von der Startseite öffnen. */
    fun openProgram(id: String) {
        if (programs.any { it.id == id && it.ownedApp != null }) {
            shell.ownedApp = id
            return
        }
        // Zuletzt geöffnete Programme als Kurzbefehle am App-Symbol.
        if (id in ADMIN_PROGRAMS || id in PROGRAMS || id in COMPUTE_PROGRAMS) Shortcuts.opened(context, id)
        when (id) {
            "files" -> shell.tab = Tab.Files
            "photos" -> shell.tab = Tab.Photos
            // Freigaben, Speicher, Benutzer, Plugins, Werkzeuge (Ablage und Werkzeuge) wie im Web.
            in ADMIN_PROGRAMS -> shell.admin = id
            // Mail, Kalender, Kontakte (feature-mail, feature-pim) in voller Größe.
            in PROGRAMS -> graph.openProgram = id
            in COMPUTE_PROGRAMS -> shell.compute = id
            in SETTINGS_PROGRAMS -> graph.openProgram = id
            // Sicherung wie apps.ts: die Sicherungen der Systemsteuerung (wie am Arbeitsplatz).
            "backup" -> openLink(context, graph, "/settings/backups", toastLater)
            "security" -> openLink(context, graph, "/settings/firewall", toastLater)
            else -> toastLater()
        }
    }

    // Welcher Platz im Dock gerade gilt (für den Punkt und das zweite Tippen). Beim Tippen neu gelesen:
    // die Rückrufe des Docks können aus einer früheren Komposition stammen.
    fun activeKey(): String? {
        val pageOpen = graph.openNasList || graph.openAbout || graph.openVpn || graph.openAppSettings || graph.openHomeSettings || shell.watchPair
        return when {
            pageOpen -> null
            shell.admin != null -> shell.admin?.let(::programKey)
            shell.compute != null -> shell.compute?.let(::programKey)
            shell.ownedApp != null -> shell.ownedApp
            graph.openProgram != null -> graph.openProgram?.let { if (it in PROGRAMS || it in SETTINGS_PROGRAMS) programKey(it) else null }
            else -> when (shell.tab) {
                Tab.Home -> DOCK_HOME
                Tab.Files -> DOCK_FILES
                Tab.Photos -> DOCK_PHOTOS
                Tab.Notifications -> DOCK_NOTIFICATIONS
                // Die Reiter der Leiste wie im Web haben keinen Platz im Dock.
                Tab.Apps, Tab.Account -> null
            }
        }
    }
    val active = activeKey()
    val onHome = active == DOCK_HOME

    fun onDock(key: String) {
        if (key == activeKey()) {
            // Zweites Tippen auf den gewählten Platz: an den Anfang dieses Programms.
            when (key) {
                DOCK_HOME -> shell.homeFirst++
                DOCK_FILES -> files.toRoot()
                else -> {
                    graph.programLink = null
                    shell.bump(key)
                }
            }
            return
        }
        closeAll()
        when (key) {
            DOCK_HOME -> {
                shell.tab = Tab.Home
                shell.homeFirst++
            }
            DOCK_FILES -> shell.tab = Tab.Files
            DOCK_PHOTOS -> shell.tab = Tab.Photos
            DOCK_NOTIFICATIONS -> shell.tab = Tab.Notifications
            else -> (programIdOf(key) ?: programs.firstOrNull { it.ownedApp?.key == key }?.id)?.let { openProgram(it) }
        }
    }

    // Ungelesene Mitteilungen als Zahl am Platz „Mitteilungen“.
    val changes by NotifyRuntime.changes.collectAsStateWithLifecycle()
    LifecycleResumeEffect(graph.activeId, home.state.notificationsLatest) {
        if (home.state.notificationsLatest > 0) NotifyRuntime.syncBellSoon(context, graph.activeId)
        onPauseOrDispose { }
    }
    val unread = remember(changes, graph.activeId) { runCatching { Inbox.unread(NotifyRuntime.inbox(context).snapshot()) }.getOrDefault(0) }
    val choices = dockChoices(programs, graph).associateBy { it.key }
    val dockItems = entries.mapNotNull { k -> choices[k]?.let { DockItem(k, it.label, it.icon, if (k == DOCK_NOTIFICATIONS) unread else 0, it.appIcon) } }
    val editDock: (() -> Unit)? = if (store.loaded && home.state.problem == null) ({
        if (shell.draft == null) {
            closeAll()
            shell.tab = Tab.Home
            if (shown.useWeb) graph.openHomeSettings = true else startEditing(shell, store, home)
        }
    }) else null
    val dock = @Composable {
        DockBar(dockItems, active, shown.dock.labels, ::onDock, dropSlot = shell.dockSlot, geometry = dockGeometry,
            opacity = (shell.draft ?: shown).dock.opacity, editing = shell.draft != null, onEdit = editDock,
            onReorder = { key, position ->
                val slot = dockGeometry.slotAt(position, reach)
                val before = currentEntries.indexOf(key)
                if (before >= 0 && slot != null) {
                    val target = slot.coerceAtMost(currentEntries.lastIndex)
                    if (before != target) shell.draft?.let { shell.draft = io.github.ra5on.titanos.home.dockInsert(it, currentEntries, key, target) }
                }
            },
            onRemove = { key ->
                shell.draft?.let { shell.draft = io.github.ra5on.titanos.home.dockRemove(it, currentEntries, key) }
            },
            style = dockStyle((shell.draft ?: shown).dock),
        )
    }

    // 1.04 (PLAN §148 C11, Inhaber 01.12.2026: „wie im Web“): die Leiste Start · Apps · Dateien · Konto,
    // schwebend; im Querformat links (B3). Das eigene Dock bleibt in den Einstellungen wählbar.
    val webBar = shown.dock.bar == io.github.ra5on.titanos.home.BAR_WEB && shell.draft == null
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = conf.screenWidthDp > conf.screenHeightDp && conf.screenHeightDp < 600

    /** Welcher Reiter der Leiste gilt: Programme gehören zu „Apps“, Seiten der App und des Kontos zu „Konto“. */
    fun barKey(): String? = when {
        graph.openNasList || graph.openAbout || graph.openVpn || graph.openAppSettings || graph.openHomeSettings || shell.watchPair -> BAR_ACCOUNT
        shell.admin != null || shell.compute != null -> BAR_APPS
        graph.openProgram != null -> if (graph.openProgram in SETTINGS_PROGRAMS) BAR_ACCOUNT else BAR_APPS
        else -> when (shell.tab) {
            Tab.Home -> BAR_START
            Tab.Apps, Tab.Photos -> BAR_APPS
            Tab.Files -> BAR_FILES
            Tab.Account -> BAR_ACCOUNT
            Tab.Notifications -> null
        }
    }

    fun onBar(key: String) {
        val current = barKey()
        val inside = shell.admin != null || shell.compute != null || shell.ownedApp != null || graph.openProgram != null ||
            graph.openNasList || graph.openAbout || graph.openVpn || graph.openAppSettings || graph.openHomeSettings || shell.watchPair
        if (key == current && !inside) {
            // Zweites Tippen: an den Anfang (Startseite Seite 1, Dateien oben).
            when (key) {
                BAR_START -> shell.homeFirst++
                BAR_FILES -> files.toRoot()
            }
            return
        }
        closeAll()
        shell.tab = when (key) {
            BAR_START -> Tab.Home.also { shell.homeFirst++ }
            BAR_APPS -> Tab.Apps
            BAR_FILES -> Tab.Files
            else -> Tab.Account
        }
    }
    val updateNote = io.github.ra5on.titanos.update.UpdateHint.version?.let { stringResource(R.string.update_menu_sub, it) }
    val barItems = listOf(
        io.github.ra5on.titanos.ui.components.TabItem(BAR_START, stringResource(UiR.string.ui_nav_home), io.github.ra5on.titanos.ui.theme.TitanIcons.home),
        io.github.ra5on.titanos.ui.components.TabItem(BAR_APPS, stringResource(UiR.string.ui_nav_apps), io.github.ra5on.titanos.ui.theme.TitanIcons.grid),
        io.github.ra5on.titanos.ui.components.TabItem(BAR_FILES, stringResource(UiR.string.ui_nav_files), io.github.ra5on.titanos.ui.theme.TitanIcons.folder),
        io.github.ra5on.titanos.ui.components.TabItem(BAR_ACCOUNT, stringResource(UiR.string.ui_nav_account), io.github.ra5on.titanos.ui.theme.TitanIcons.user, note = updateNote),
    )
    val tabBar = @Composable { io.github.ra5on.titanos.ui.components.TabBar(barItems, barKey(), ::onBar, vertical = landscape) }

    // Dock immer (ab Werk) auch in Programmen; aus: nur auf der Startseite, und wie in 1.00 auf den
    // ersten Seiten von Dateien, Fotos und Mitteilungen (die zeichnen es dann selbst).
    val ime = WindowInsets.isImeVisible
    val shellDock = graph.openProgram != "agent" && shell.compute == null && !ime && (webBar || shown.dock.always || onHome)
    val tabNav: @Composable () -> Unit = if (webBar || shown.dock.always) ({}) else dock
    val content = @Composable {
        androidx.compose.runtime.CompositionLocalProvider(io.github.ra5on.titanos.home.LocalOwnAppIcon provides
            { app, size -> PhoneOwnAppIcon(graph, app, size) }) {
            ShellContent(graph, shell, home, store, files, photos, tabNav, ::openProgram, ::closeAll, toastLater, dockDrop, showMenu = !webBar, onTransfers = ::showTransfers)
        }
    }

    Box(Modifier.fillMaxSize().then(if (onHome) Modifier.wallpaper(Titan.colors.dark) else Modifier.background(Titan.colors.bg))) {
        // Keep ShellContent at the same composition path across rotations.
        // Moving it between branches changes the keys of nested rememberSaveable state.
        val rail = webBar && landscape
        Row(Modifier.fillMaxSize()) {
            if (shellDock && rail) tabBar()
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val bottom = shellDock && !rail
                Box(Modifier.weight(1f).fillMaxWidth().then(if (bottom) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
                    content()
                }
                if (bottom) if (webBar) tabBar() else dock()
            }
        }
        if (shell.nasSheet) NasSheet(graph) { shell.nasSheet = false }
        if (shell.drawer) {
            SideMenu(
                graph,
                onDismiss = { shell.drawer = false },
                onSettings = { closeAll(); graph.openAppSettings = true },
                onTransfers = ::showTransfers,
                onAbout = { closeAll(); graph.openAbout = true },
            )
        }
        // Fertig geladen, während die App vorn ist (Entwurf 21): „In Downloads gespeichert“ mit Öffnen und Zeigen.
        files.saved?.let { t ->
            val noApp = stringResource(io.github.ra5on.titanos.files.R.string.tr_open_failed)
            Snackbar(
                text = t.name,
                sub = stringResource(io.github.ra5on.titanos.files.R.string.tr_saved),
                done = true,
                actions = listOf(
                    io.github.ra5on.titanos.ui.components.SnackAction(stringResource(io.github.ra5on.titanos.files.R.string.tr_open)) {
                        if (!files.openDownloaded(t)) Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show()
                    },
                    io.github.ra5on.titanos.ui.components.SnackAction(stringResource(io.github.ra5on.titanos.files.R.string.tr_show_short)) { files.showDownloads() },
                ),
                onDismiss = { if (files.saved == t) files.saved = null },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (shellDock) 88.dp else 16.dp),
            )
        }
        shell.repairPin?.let { pin ->
            val fingerprint = io.github.ra5on.titanos.net.Spki.decode(pin)?.let {
                io.github.ra5on.titanos.net.Spki.displayLines(it).joinToString("\n")
            } ?: pin
            ConfirmDialog(
                title = stringResource(HomeR.string.home_repair),
                text = stringResource(HomeR.string.home_check_pin, fingerprint),
                actions = listOf(
                    DialogAction(stringResource(HomeR.string.home_pair_again)) { shell.repairPin = null; graph.beginAdd() },
                    DialogAction(stringResource(UiR.string.ui_cancel)) { shell.repairPin = null },
                ),
                onDismiss = { shell.repairPin = null },
            )
        }
        if (shell.confirmUnpair) {
            ConfirmDialog(
                title = stringResource(HomeR.string.home_menu_unpair),
                text = stringResource(HomeR.string.home_menu_unpair_text),
                actions = listOf(
                    DialogAction(stringResource(R.string.app_unpair_do), danger = true) { shell.confirmUnpair = false; graph.forget() },
                    DialogAction(stringResource(UiR.string.ui_cancel)) { shell.confirmUnpair = false },
                ),
                onDismiss = { shell.confirmUnpair = false },
            )
        }
    }
}

/** Der Inhalt über dem Dock: Startseite, Reiter, Programme und Seiten der App. */
@Composable
private fun ShellContent(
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
    val onHomeTab = shell.tab == Tab.Home && shell.compute == null && shell.admin == null && shell.ownedApp == null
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
    // Die Programme der Startseite (nach Rolle und Diensten) kennt auch die Palette.
    LaunchedEffect(home.state.programs) { graph.paletteProgramIds = home.state.programs.map { it.id } }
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
        val app = home.state.programs.firstOrNull { it.ownedApp?.key == key }?.ownedApp
        if (app != null) {
            key(shell.epoch(key)) { OwnedAppLauncher(graph, app) { shell.ownedApp = null } }
            return
        } else {
            LaunchedEffect(key) { shell.ownedApp = null }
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
                banner = io.github.ra5on.titanos.update.UpdateHint.version?.takeIf { io.github.ra5on.titanos.update.UpdateHint.banner(context) }?.let { v ->
                    {
                        UpdateBanner(
                            v,
                            onUpdate = {
                                io.github.ra5on.titanos.update.UpdateHint.install(context, graph.scope)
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
            AppsTab(
                programs = programs,
                docker = data.docker?.map { AppsEntry(it.key, it.label, it.running) },
                vms = data.vms?.map { AppsEntry(it.key, it.label, it.running) },
                canCompute = (role == "owner" || role == "admin") && programs.any { it.id == "docker" || it.id == "vms" },
                onProgram = openProgram,
                onDocker = { app -> openLink(context, graph, "/docker/apps/" + android.net.Uri.encode(app), toastLater) },
                onVm = { vm -> openLink(context, graph, "/vms?vm=" + android.net.Uri.encode(vm), toastLater) },
                load = {
                    data.dockerList()
                    data.vmList()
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

/** „Bearbeiten“ aus den App-Einstellungen: die Startseite im Bearbeiten (die Einrichtung des Webs fragt dort erst). */
private fun startEditing(shell: Shell, store: io.github.ra5on.titanos.home.HomeLayoutStore, home: HomeModel) {
    if (store.shown.useWeb) return
    val keys = homePrograms(home.state.programs).map { programKey(it.id) }
    val shown = io.github.ra5on.titanos.home.phoneLayout(store.own, keys, 10_000)
    shell.draft = io.github.ra5on.titanos.home.ownLayout(store.own, shown, keys)
}

private const val BAR_START = "start"
private const val BAR_APPS = "apps"
private const val BAR_FILES = "files"
private const val BAR_ACCOUNT = "account"

/** Aussehen des Docks aus den Einstellungen (1.08). */
internal fun dockStyle(d: io.github.ra5on.titanos.home.PhoneDock) = io.github.ra5on.titanos.ui.components.DockStyle(
    scroll = d.scroll == io.github.ra5on.titanos.home.DOCK_SCROLL,
    perView = d.perView,
    iconScale = when (d.size) {
        "s" -> 0.85f
        "l" -> 1.2f
        else -> 1f
    },
    selectedLabelOnly = d.labelMode == io.github.ra5on.titanos.home.LABELS_SELECTED,
    pinFirst = d.pinHome,
)
