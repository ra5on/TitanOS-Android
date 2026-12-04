package io.github.ra5on.titanos.notify

import android.Manifest
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.SnackAction
import io.github.ra5on.titanos.ui.components.Snackbar
import io.github.ra5on.titanos.ui.theme.dangerInk
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.RowIcon
import io.github.ra5on.titanos.ui.components.Sheet
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons

/** Mitteilungen eingeschaltet und von Android erlaubt (Schalter beim Einrichten, Entwurf 04). */
fun notificationsOn(context: Context): Boolean = NotifySettingsStore(context).load().enabled && Poster.permitted(context)

/**
 * Schalter „Mitteilungen“ beim Einrichten: an schaltet Abruf und
 * Dauerverbindung ein (die Berechtigung fragt der Bildschirm selbst),
 * aus schaltet beides ab; die Liste füllt sich weiter alle 15 Minuten.
 */
fun setNotificationsOn(context: Context, on: Boolean) {
    val store = NotifySettingsStore(context)
    store.save(store.load().copy(enabled = on))
    NotifyScheduler.arm(context)
}

/** Reiter „Mitteilungen“: Liste (Entwurf 70) und Einstellungen (Entwurf 72). */
@Composable
fun NotifyTab(nav: @Composable () -> Unit) {
    val context = LocalContext.current
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var menu by remember { mutableStateOf(false) }
    val changes by NotifyRuntime.changes.collectAsStateWithLifecycle()
    val offline by NotifyRuntime.offline.collectAsStateWithLifecycle()
    val live by NotifyRuntime.live.collectAsStateWithLifecycle()
    // Neu lesen, wenn die App wieder sichtbar wird (Akku-Ausnahme, Berechtigung in den Android-Einstellungen).
    var resumed by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumed++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) { NotifyRuntime.fetch(context) }

    if (settingsOpen) {
        BackHandler { settingsOpen = false }
        var settings by remember { mutableStateOf(NotifySettingsStore(context).load()) }
        var asked by rememberSaveable { mutableStateOf(false) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            asked = true
            resumed++
            // Erlaubt: jetzt auch die Dauerverbindung, wenn sie an ist.
            NotifyScheduler.arm(context)
        }
        val permitted = remember(resumed) { Poster.permitted(context) }
        val exempt = remember(resumed) { NotifyScheduler.batteryExempt(context) }
        NotifySettingsScreen(
            settings,
            ConnectionView(live, exempt, if (permitted) true else if (asked) false else null),
            onChange = { s ->
                settings = s
                NotifySettingsStore(context).save(s)
                NotifyScheduler.arm(context)
            },
            onBattery = { NotifyScheduler.askBatteryExemption(context) },
            onPermission = {
                if (asked) {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } else {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onBack = { settingsOpen = false },
        )
        return
    }

    val nas = NotifyRuntime.active()
    val state = remember(changes, nas) { NotifyRuntime.inbox(context).snapshot() }
    // Was man in der Liste gesehen hat, gilt als gelesen; die Leiste wird leer.
    LaunchedEffect(changes) {
        if (Inbox.unread(state) > 0) {
            Poster.cancelAll(context)
        }
    }
    DisposableEffect(nas) {
        onDispose {
            val inbox = NotifyRuntime.inbox(context, nas)
            // Bewusst als ungelesen Markiertes bleibt ungelesen (Wischen, Entwurf 10).
            inbox.update { s -> Inbox.markSeen(s) to Unit }
            NotifyRuntime.changed()
            NotifyRuntime.syncBellSoon(context, nas)
        }
    }
    LaunchedEffect(nas, resumed, state.read) { NotifyRuntime.syncBell(context, nas) }
    var undo by remember { mutableStateOf<NoteUndo?>(null) }
    var actionsFor by remember { mutableStateOf<Note?>(null) }
    fun setRead(n: Note, read: Boolean) {
        NotifyRuntime.inbox(context).update { s -> (if (read) Inbox.markRead(s, listOf(n.id)) else Inbox.markUnread(s, listOf(n.id))) to Unit }
        if (read) Poster.cancel(context, Poster.tagOf(NotifyRuntime.active(), n))
        NotifyRuntime.changed()
        undo = NoteUndo(if (read) NoteUndo.Kind.Read else NoteUndo.Kind.Unread, listOf(n), if (read) emptySet() else setOf(n.id))
    }
    fun delete(n: Note) {
        NotifyRuntime.syncBellSoon(context, nas, 11000L)
        val before = NotifyRuntime.inbox(context).snapshot()
        NotifyRuntime.inbox(context).update { s -> Inbox.delete(s, listOf(n.id), System.currentTimeMillis()) to Unit }
        Poster.cancel(context, Poster.tagOf(NotifyRuntime.active(), n))
        NotifyRuntime.changed()
        undo = NoteUndo(NoteUndo.Kind.Deleted, listOf(n), before.read)
    }
    fun revert(u: NoteUndo) {
        NotifyRuntime.inbox(context).update { s ->
            when (u.kind) {
                NoteUndo.Kind.Deleted -> Inbox.restore(s, u.notes, u.read)
                NoteUndo.Kind.Read -> Inbox.markUnread(s, u.notes.map { it.id })
                NoteUndo.Kind.Unread -> Inbox.markRead(s, u.notes.map { it.id })
            } to Unit
        }
        NotifyRuntime.changed()
    }
    Box {
        NotificationsScreen(
            NotesView(state.items, state.read, offline),
            filter,
            onFilter = { filter = it },
            onNote = { n ->
                NotifyRuntime.inbox(context).update { Inbox.markRead(it, listOf(n.id)) to Unit }
                NotifyRuntime.changed()
                Poster.cancel(context, Poster.tagOf(NotifyRuntime.active(), n))
                // Auch Antworten des KI-Agenten: der Agent dieser App beim Chat (1.01, keine Agent-App mehr).
                NotifyRuntime.requestOpen(n.link)
            },
            onMenu = { menu = true },
            bottomBar = nav,
            onRead = ::setRead,
            onDelete = ::delete,
            onActions = { actionsFor = it },
            onRefresh = { NotifyRuntime.fetch(context) },
        ) {
            undo?.let { u ->
                Snackbar(
                    text = stringResource(
                        when (u.kind) {
                            NoteUndo.Kind.Deleted -> R.string.notify_deleted
                            NoteUndo.Kind.Read -> R.string.notify_marked_read
                            NoteUndo.Kind.Unread -> R.string.notify_marked_unread
                        },
                    ),
                    actions = listOf(SnackAction(stringResource(io.github.ra5on.titanos.ui.R.string.ui_undo)) { revert(u) }),
                    onDismiss = { if (undo == u) undo = null },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                )
            }
            actionsFor?.let { n ->
                val unreadNow = n.id !in state.read
                Sheet(onDismiss = { actionsFor = null }) {
                    Card(background = Titan.colors.bg) {
                        ListRow(stringResource(R.string.notify_open), icon = { RowIcon(TitanIcons.chev) }, onClick = {
                            actionsFor = null
                            NotifyRuntime.inbox(context).update { Inbox.markRead(it, listOf(n.id)) to Unit }
                            NotifyRuntime.changed()
                            NotifyRuntime.requestOpen(n.link)
                        })
                        ListRow(
                            stringResource(if (unreadNow) R.string.notify_mark_read else R.string.notify_mark_unread),
                            icon = { RowIcon(if (unreadNow) TitanIcons.check else TitanIcons.mail) },
                            divider = true,
                            onClick = { actionsFor = null; setRead(n, unreadNow) },
                        )
                        ListRow(
                            stringResource(R.string.notify_swipe_delete),
                            icon = { RowIcon(TitanIcons.trash, tint = Titan.colors.dangerInk) },
                            titleColor = Titan.colors.dangerInk,
                            divider = true,
                            onClick = { actionsFor = null; delete(n) },
                        )
                    }
                }
            }
            if (menu) {
                Sheet(onDismiss = { menu = false }) {
                    Card(background = Titan.colors.bg) {
                        ListRow(
                            stringResource(R.string.notify_menu_settings),
                            icon = { RowIcon(TitanIcons.gear) },
                            onClick = { menu = false; settingsOpen = true },
                        )
                        ListRow(
                            stringResource(R.string.notify_menu_read_all),
                            icon = { RowIcon(TitanIcons.check) },
                            divider = true,
                            onClick = {
                                menu = false
                                NotifyRuntime.inbox(context).update { s -> Inbox.markRead(s, s.items.map { it.id }) to Unit }
                                NotifyRuntime.changed()
                                Poster.cancelAll(context)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Was „Rückgängig“ zurücknimmt: gelöschte Mitteilungen (mit Gelesen-Stand) oder ein Wechsel gelesen/ungelesen. */
internal data class NoteUndo(val kind: Kind, val notes: List<Note>, val read: Set<String>) {
    enum class Kind { Deleted, Read, Unread }
}
