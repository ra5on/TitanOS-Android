package io.github.ra5on.titanos

import io.github.ra5on.titanos.ui.components.CloseProtection
import io.github.ra5on.titanos.ui.components.LocalWindowCloseGuard
import io.github.ra5on.titanos.ui.components.WindowCloseGuard
import io.github.ra5on.titanos.ui.components.Snackbar
import android.widget.Toast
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ra5on.titanos.home.DOCK_FILES
import io.github.ra5on.titanos.home.DOCK_HOME
import io.github.ra5on.titanos.home.DOCK_NOTIFICATIONS
import io.github.ra5on.titanos.home.DOCK_PHOTOS
import io.github.ra5on.titanos.home.HomeModel
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.dockEntries
import io.github.ra5on.titanos.home.homePrograms
import io.github.ra5on.titanos.home.programIdOf
import io.github.ra5on.titanos.home.programKey
import io.github.ra5on.titanos.notify.Inbox
import io.github.ra5on.titanos.notify.NotifyRuntime
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.components.wallpaper
import io.github.ra5on.titanos.ui.theme.Titan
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
            save = { listOf(it.tab.name, it.admin, it.compute, it.ownedApp) },
            restore = { Shell(Tab.valueOf(it[0] ?: Tab.Home.name), it[1], it[2]).apply { ownedApp = it.getOrNull(3) } },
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
    val context = LocalContext.current
    val shell = rememberSaveable(saver = Shell.Saver) { Shell() }
    val phoneInUse = shell.tab != Tab.Home || shell.draft != null || shell.ownedApp != null ||
        shell.admin != null || shell.compute != null || graph.openProgram != null || shell.watchPair
    if (workspaceFirst(graph, phoneInUse)) return
    val api = graph.api ?: return
    val files = graph.files ?: return
    val photos = graph.photos ?: return
    val pairing = graph.pairing ?: return
    val home = homeModel(graph, api, pairing)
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
            "plugins" -> openLink(context, graph, "/apps", toastLater)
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
            graph.openProgram != null -> graph.openProgram?.let {
                when {
                    it == FILES_PROGRAM -> DOCK_FILES
                    it in PROGRAMS || it in SETTINGS_PROGRAMS || it in ADMIN_PROGRAMS || it in COMPUTE_PROGRAMS -> programKey(it)
                    else -> null
                }
            }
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

    val guard = remember(shell) { WindowCloseGuard() }
    var leave by remember(shell) { mutableStateOf<(() -> Unit)?>(null) }
    fun navigate(action: () -> Unit) {
        when (guard.status()) {
            CloseProtection.Clean -> action()
            CloseProtection.Unsaved -> leave = action
            CloseProtection.Busy -> Unit
        }
    }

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
    val dockItems = entries.mapNotNull { k -> choices[k]?.let { DockItem(k, it.label, it.icon, if (k == DOCK_NOTIFICATIONS) unread else 0, it.appIcon, it.scaledAppIcon) } }
    val editDock: (() -> Unit)? = if (store.loaded && home.state.problem == null) ({
        if (shell.draft == null) {
            closeAll()
            shell.tab = Tab.Home
            if (shown.useWeb) graph.openHomeSettings = true else startEditing(shell, store, home)
        }
    }) else null
    val dock = @Composable {
        DockBar(dockItems, active, shown.dock.labels, { id -> navigate { onDock(id) } }, dropSlot = shell.dockSlot, geometry = dockGeometry,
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
        shell.admin != null || shell.compute != null || shell.ownedApp != null -> BAR_APPS
        graph.openProgram != null -> when (graph.openProgram) {
            FILES_PROGRAM -> BAR_FILES
            in SETTINGS_PROGRAMS -> BAR_ACCOUNT
            else -> BAR_APPS
        }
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
        val inside = shell.tab == Tab.Photos || shell.admin != null || shell.compute != null || shell.ownedApp != null || graph.openProgram != null ||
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
    val tabBar = @Composable { io.github.ra5on.titanos.ui.components.TabBar(barItems, barKey(), { id -> navigate { onBar(id) } }, vertical = landscape) }

    // Dock immer (ab Werk) auch in Programmen; aus: nur auf der Startseite, und wie in 1.00 auf den
    // ersten Seiten von Dateien, Fotos und Mitteilungen (die zeichnen es dann selbst).
    val ime = WindowInsets.isImeVisible
    val computeOpen = shell.compute != null || graph.openProgram in COMPUTE_PROGRAMS
    val shellDock = !computeOpen && !ime && (webBar || shown.dock.always || onHome)
    val tabNav: @Composable () -> Unit = if (webBar || shown.dock.always) ({}) else dock
    val content = @Composable {
        androidx.compose.runtime.CompositionLocalProvider(LocalWindowCloseGuard provides guard, io.github.ra5on.titanos.home.LocalOwnAppIcon provides
            { app, size -> PhoneOwnAppIcon(graph, app, size) }) {
            ShellContent(graph, shell, home, store, files, photos, tabNav, ::openProgram, ::closeAll, toastLater, dockDrop, showMenu = !webBar, onTransfers = ::showTransfers)
        }
    }

    Box(Modifier.fillMaxSize().then(if (onHome) Modifier.wallpaper(Titan.colors.dark) else Modifier.background(Titan.colors.bg))) {
        // Keep ShellContent at the same composition path across rotations.
        // Moving it between branches changes the keys of nested rememberSaveable state.
        val rail = webBar && landscape
        val bottom = shellDock && !rail
        Row(Modifier.fillMaxSize()) {
            if (shellDock && rail) tabBar()
            Column(Modifier.weight(1f).fillMaxHeight()) {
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
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (bottom) 88.dp else 16.dp),
            )
        }
        leave?.let { action ->
            ConfirmDialog(
                title = stringResource(R.string.app_leave_edit),
                text = stringResource(R.string.app_leave_unsaved),
                actions = listOf(
                    DialogAction(stringResource(UiR.string.ui_cancel)) { leave = null },
                    DialogAction(stringResource(R.string.app_leave_confirm), danger = true) {
                        leave = null
                        action()
                    },
                ),
                onDismiss = { leave = null },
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

/** „Bearbeiten“ aus den App-Einstellungen: die Startseite im Bearbeiten (die Einrichtung des Webs fragt dort erst). */
internal fun startEditing(shell: Shell, store: io.github.ra5on.titanos.home.HomeLayoutStore, home: HomeModel) {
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
