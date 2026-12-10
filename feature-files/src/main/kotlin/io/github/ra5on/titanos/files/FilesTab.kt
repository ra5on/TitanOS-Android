package io.github.ra5on.titanos.files

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.ra5on.titanos.model.FileEntry
import io.github.ra5on.titanos.model.FileRoot
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Die Seiten im Reiter „Dateien“; der Stapel liegt im Modell und übersteht den Reiterwechsel. */
sealed interface FilesRoute {
    data object Roots : FilesRoute
    data class Folder(val location: Location) : FilesRoute
    data class WaitingTransfers(val scope: String, val ids: Set<Long>) : FilesRoute
    data object Transfers : FilesRoute
    data object Offline : FilesRoute
    data class OfflineFolder(val pin: OfflinePin) : FilesRoute
    data class Viewer(val location: Location, val files: List<FileEntry>, val index: Int) : FilesRoute
    data class Editor(val location: Location, val name: String, val draftId: String? = null) : FilesRoute
    data class Office(val location: Location, val name: String?, val app: WebApp) : FilesRoute
    data object TrashRoots : FilesRoute
    data class Trash(val root: FileRoot) : FilesRoute
    data class Search(val root: FileRoot?, val path: String) : FilesRoute
    data object Jobs : FilesRoute
    data class Usage(val location: Location) : FilesRoute
    data class Duplicates(val location: Location) : FilesRoute
    data class BatchRename(val location: Location, val names: List<String>) : FilesRoute
    data class Extract(val location: Location, val entry: FileEntry) : FilesRoute
    data object Settings : FilesRoute
    data object Usb : FilesRoute
    data class Partitions(val disk: Disk) : FilesRoute
    data class Compare(val location: Location) : FilesRoute
}

/** Ein Blatt oder Dialog über der Ordneransicht. */
internal sealed interface FolderOverlay {
    data object Add : FolderOverlay
    data object Menu : FolderOverlay
    data object Sort : FolderOverlay
    data class Entry(val entries: List<FileEntry>) : FolderOverlay
    data class Rename(val entry: FileEntry) : FolderOverlay
    data class Delete(val entries: List<FileEntry>) : FolderOverlay
    data object NewFolder : FolderOverlay
    data object NewFile : FolderOverlay
    data object Url : FolderOverlay
    data class Paste(val inspection: Inspection) : FolderOverlay
    data class Props(val name: String, val path: String) : FolderOverlay
    data class Docker(val name: String) : FolderOverlay
}

/**
 * Der Reiter „Dateien“ (wie routes/files im Web): Freigaben, Ordner,
 * Betrachter, Editor, Office, Papierkorb, Suche, Aufträge und Werkzeuge.
 */
@Composable
fun FilesTab(model: FilesModel, nav: @Composable () -> Unit) {
    val route = model.route
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        NasImages.trim(context, FilesSettings.get(context).cacheMb * 1024L * 1024)
        model.loadPrefs()
        model.loadOffice()
        model.watchJobs()
    }
    model.notice?.let { n ->
        val text = stringResource(n.text)
        LaunchedEffect(n) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            model.notice = null
        }
    }
    val chooser = stringResource(R.string.files_share_chooser)
    val openWith = stringResource(R.string.off_open_with)
    when (route) {
        FilesRoute.Roots -> {
            LaunchedEffect(Unit) { model.loadRoots() }
            FilesHomeScreen(
                model.roots,
                continueWork = { ContinueWork(model, onOpen = model::push) },
                running = model.transfers.running,
                finished = model.transfers.finished,
                offlineSummary = offlineSummary(model.offline, remember(model.files) {
                    model.files?.let { TextDrafts(context, it.mediaScope).list().size } ?: 0
                }),
                onRoot = { r -> model.openFolder(Location(r)) },
                onTransfers = { model.push(FilesRoute.Transfers) },
                onOffline = { model.push(FilesRoute.Offline) },
                onSearch = { model.push(FilesRoute.Search(model.roots.roots?.firstOrNull(), "")) },
                onTrash = { model.push(FilesRoute.TrashRoots) },
                onJobs = { model.push(FilesRoute.Jobs) },
                bottomBar = nav,
                favorites = model.prefs.favorites,
                onFavorite = { f -> model.roots.roots?.firstOrNull { it.id == f.root }?.let { model.openFolder(Location(it, f.path)) } },
                jobsRunning = model.nasJobs.count { it.running },
                onSettings = { model.push(FilesRoute.Settings) },
                onUsb = if (model.isAdmin) { { model.push(FilesRoute.Usb) } } else null,
                summary = model.transfers.summary(),
                ringDoneAt = model.ringDoneAt,
            )
        }
        is FilesRoute.WaitingTransfers -> {
            BackHandler { model.pop() }
            val items = if (model.resumeAccess?.api?.mediaScope == route.scope) model.pausedTransfers(route.scope).filter { it.id in route.ids } else emptyList()
            TransfersScreen(items, onBack = model::pop, onCancel = { id ->
                if (model.resumeAccess?.api?.mediaScope == route.scope && id in route.ids && model.pausedTransfers(route.scope).any { it.id == id }) model.cancel(id)
            })
        }
        FilesRoute.Transfers -> {
            BackHandler { model.pop() }
            LaunchedEffect(Unit) { model.transfers.prune() }
            val noApp = stringResource(R.string.tr_open_failed)
            val confirmation = remember { androidx.compose.runtime.mutableStateOf<TransferQueue.LegacyTarget?>(null) }
            val wrongTarget = stringResource(R.string.tr_scope_changed)
            Box(Modifier.fillMaxSize()) {
                TransfersScreen(
                    model.transfers.items,
                    onBack = { model.pop() },
                    onCancel = model::cancel,
                    onRetry = { id ->
                        val t = model.transfers.get(id)
                        if (t?.scope != null) model.retry(id)
                        else if (t != null) {
                            confirmation.value = TransferQueue.legacyTarget(t)
                            if (confirmation.value == null) Toast.makeText(context, wrongTarget, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onClear = { model.transfers.clearFinished() },
                    onOpen = { t -> if (!model.openDownloaded(t)) Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show() },
                    onBackup = model.openPhotos?.let { open -> { _: Transfer -> open() } },
                )
                confirmation.value?.let { target ->
                    ConfirmDialog(
                        title = stringResource(R.string.tr_legacy_title),
                        text = stringResource(R.string.tr_legacy_target, target.label),
                        actions = listOf(
                            DialogAction(stringResource(R.string.tr_retry_short)) {
                                confirmation.value = null
                                TransferQueue.confirmLegacy(context, target)
                            },
                            DialogAction(stringResource(io.github.ra5on.titanos.ui.R.string.ui_cancel)) {
                                confirmation.value = null
                            },
                        ),
                        onDismiss = { confirmation.value = null },
                    )
                }
            }
        }
        FilesRoute.Offline -> {
            BackHandler { model.pop() }
            val notYet = stringResource(R.string.off_open_failed)
            val drafts = remember(model.files) { model.files?.let { TextDrafts(context, it.mediaScope).list() }.orEmpty() }
            OfflineScreen(
                drafts = drafts.map { d ->
                    val path = d.root.name + "/" + d.path
                    if (drafts.count { it.root.id == d.root.id && it.path == d.path } > 1)
                        stringResource(R.string.edit_draft_copy, path, d.copyId.take(8))
                    else path
                },
                onDraft = { index ->
                    val d = drafts[index]
                    model.push(FilesRoute.Editor(Location(d.root, d.path.substringBeforeLast('/', "")), d.path.substringAfterLast('/'), d.copyId))
                },
                store = model.offline,
                onBack = { model.pop() },
                onPin = { p ->
                    if (p.dir) model.push(FilesRoute.OfflineFolder(p))
                    else if (!model.openOffline(p.root, p.path, openWith)) Toast.makeText(context, notYet, Toast.LENGTH_SHORT).show()
                },
                onRemove = { p -> model.offline.unpin(p.root, p.path) },
                onSyncNow = model::syncOfflineNow,
                onWifiOnly = model::setOfflineWifiOnly,
                bottomBar = nav,
            )
        }
        is FilesRoute.OfflineFolder -> {
            BackHandler { model.pop() }
            val notYet = stringResource(R.string.off_open_failed)
            OfflineFolderScreen(
                route.pin,
                model.offline.copiesFor(route.pin),
                onBack = { model.pop() },
                onOpen = { cp -> if (!model.openOffline(cp.root, cp.path, openWith)) Toast.makeText(context, notYet, Toast.LENGTH_SHORT).show() },
                bottomBar = nav,
            )
        }
        is FilesRoute.Folder -> FolderRoute(model, route.location, nav, chooser, openWith)
        is FilesRoute.Viewer -> {
            BackHandler { model.pop() }
            val loc = route.location
            var deleting by remember { mutableStateOf<FileEntry?>(null) }
            Box(Modifier.fillMaxSize()) {
                ViewerScreen(
                    model.files,
                    loc,
                    route.files,
                    route.index,
                    viewerActions(model, loc, chooser, openWith) { deleting = it },
                    onBack = { model.pop() },
                    onPage = { i -> model.replaceTop(route.copy(index = i)) },
                )
                deleting?.let { e ->
                    DeleteDialog(e.name, model.hasTrash(loc, e.name), onDo = {
                        deleting = null
                        scope.launch { if (model.delete(loc, e)) model.pop() }
                    }, onDismiss = { deleting = null })
                }
                model.showProperties?.let { (n, p) -> ViewerProps(model, loc, n, p) { model.showProperties = null } }
            }
        }
        is FilesRoute.Editor -> {
            val api = model.files
            if (api == null) model.pop() else EditorScreen(api, route.location, route.name, route.draftId) { scope.launch { model.reload() }; model.pop() }
        }
        is FilesRoute.Office -> OfficeScreen(model, route.app, route.location, route.name, onClose = { scope.launch { model.reload() }; model.pop() })
        FilesRoute.TrashRoots -> {
            BackHandler { model.pop() }
            LaunchedEffect(Unit) { model.loadRoots() }
            TrashRootsScreen(model.roots.roots.orEmpty(), onRoot = { model.push(FilesRoute.Trash(it)) }, onBack = { model.pop() })
        }
        is FilesRoute.Trash -> TrashRoute(model, route.root)
        is FilesRoute.Search -> SearchRoute(model, route)
        FilesRoute.Jobs -> {
            BackHandler { model.pop() }
            LaunchedEffect(Unit) { model.watchJobs(force = true) }
            JobsScreen(
                model.nasJobs, model.actionError,
                onBack = { model.pop() },
                onCancel = { j -> scope.launch { model.cancelJob(j.id) } },
                onPause = { j, p -> scope.launch { model.pauseJob(j.id, p) } },
                onRetry = { j -> scope.launch { model.retryJob(j.id) } },
            )
        }
        is FilesRoute.Usage -> {
            BackHandler { model.pop() }
            UsageScreen(model, route.location, onOpen = { path, dir ->
                val target = if (dir) path else path.substringBeforeLast('/', "")
                model.openFolder(Location(route.location.root, target))
            }, onBack = { model.pop() })
        }
        is FilesRoute.Duplicates -> {
            BackHandler { model.pop() }
            var confirm by remember { mutableStateOf<List<String>?>(null) }
            Box {
                DuplicatesScreen(model, route.location, onDelete = { confirm = it }, onBack = { model.pop() })
                confirm?.let { paths ->
                    val loc = Location(route.location.root)
                    val trash = paths.all { model.hasTrash(loc, it) }
                    DeleteDialog(paths.first(), trash, onDo = {
                        confirm = null
                        scope.launch { model.deletePaths(route.location.root, paths, trash); model.pop() }
                    }, onDismiss = { confirm = null }, count = paths.size)
                }
            }
        }
        is FilesRoute.BatchRename -> {
            BackHandler { model.pop() }
            BatchRenameScreen(model, route.location, route.names, onDone = { model.pop() }, onBack = { model.pop() })
        }
        FilesRoute.Usb -> {
            BackHandler { model.pop() }
            UsbScreen(model, onOpen = { r -> model.openFolder(Location(r)) }, onPartitions = { model.push(FilesRoute.Partitions(it)) }, onBack = { model.pop() })
        }
        is FilesRoute.Partitions -> {
            BackHandler { model.pop() }
            PartitionsScreen(model, route.disk, onBack = { model.pop() })
        }
        is FilesRoute.Compare -> {
            BackHandler { model.pop() }
            CompareScreen(model, route.location, onOpen = { model.openFolder(it) }, onBack = { model.pop() })
        }
        FilesRoute.Settings -> {
            BackHandler { model.pop() }
            val ctx = LocalContext.current
            var cache by remember { mutableStateOf(FilesSettings.cacheBytes(ctx)) }
            FilesSettingsScreen(
                FilesSettings.get(ctx), cache,
                onChange = { FilesSettings.save(ctx, it); NasImages.trim(ctx, it.cacheMb * 1024L * 1024) ; cache = FilesSettings.cacheBytes(ctx) },
                onClearCache = { NasImages.trim(ctx, 0); cache = FilesSettings.cacheBytes(ctx) },
                onBack = { model.pop() },
            )
        }
        is FilesRoute.Extract -> {
            BackHandler { model.pop() }
            ExtractScreen(model, route.location, route.entry, onStarted = { model.pop() }, onBack = { model.pop() })
        }
    }
}

@Composable
private fun BoxScope.ViewerProps(model: FilesModel, location: Location, name: String, path: String, onDismiss: () -> Unit) {
    var props by remember { mutableStateOf<Properties?>(null) }
    var error by remember { mutableStateOf<FilesError?>(null) }
    var hashing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(path) {
        try {
            props = model.files?.properties(location.root.id, path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = model.errorOf(e)
        }
    }
    PropertiesSheet(
        name, (listOf(location.root.name) + path.split('/').filter { it.isNotEmpty() }).joinToString(" › "), props, error, hashing,
        onChecksum = {
            hashing = true
            scope.launch {
                try {
                    props = model.files?.properties(location.root.id, path, checksum = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = model.errorOf(e)
                } finally {
                    hashing = false
                }
            }
        },
        onDismiss = onDismiss,
    )
}

/** Aktionen des Betrachters für eine Datei in [loc]. */
internal fun viewerActions(model: FilesModel, loc: Location, chooser: String, openWith: String, onDelete: (FileEntry) -> Unit) = ViewerActions(
    share = { model.share(loc, it, chooser) },
    openWith = { model.openWith(loc, it, openWith) },
    download = { model.saveToDownloads(loc, it) },
    info = { model.showProperties = it.name to loc.full(it.name) },
    edit = if (loc.root.writable) { e -> model.push(FilesRoute.Editor(loc, e.name)) } else null,
    delete = if (loc.root.writable) onDelete else null,
    officeName = { e -> model.officeFor(e.name)?.name },
    office = { e -> model.officeFor(e.name)?.let { model.push(FilesRoute.Office(loc, e.name, it)) } },
    window = { e -> FilesWindow.open(model.appContext, loc, e.name) },
)

@Composable
private fun TrashRoute(model: FilesModel, root: FileRoot) {
    val scope = rememberCoroutineScope()
    var ui by remember(root.id) { mutableStateOf(TrashUi(root)) }
    var confirm by remember { mutableStateOf<List<String>?>(null) }
    suspend fun load() {
        ui = try {
            ui.copy(entries = model.files!!.trash(root.id, model.userName.orEmpty()).sortedByDescending { it.modified }, error = null, selected = emptySet())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val err = model.errorOf(e)
            // Noch nie etwas gelöscht: der eigene Ordner im Papierkorb fehlt.
            if (err == FilesError.NotFound) ui.copy(entries = emptyList(), error = null) else ui.copy(error = err)
        }
    }
    LaunchedEffect(root.id) { load() }
    BackHandler { model.pop() }
    fun run(block: suspend () -> Unit) {
        ui = ui.copy(busy = true)
        scope.launch {
            try {
                block()
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = ui.copy(error = model.errorOf(e))
            } finally {
                ui = ui.copy(busy = false)
            }
        }
    }
    TrashScreen(
        ui,
        onBack = { model.pop() },
        onToggle = { e -> ui = ui.copy(selected = if (e.path in ui.selected) ui.selected - e.path else ui.selected + e.path) },
        onRestore = { run { model.files!!.restore(root.id, ui.selected.toList()); model.notice = Notice(R.string.trash_restored) } },
        onDelete = { confirm = ui.selected.toList() },
        onEmpty = { confirm = ui.entries.orEmpty().map { it.path } },
        onSelectAll = { ui = ui.copy(selected = ui.entries.orEmpty().map { it.path }.toSet()) },
    ) {
        confirm?.let { paths ->
            androidx.compose.runtime.key(paths) {
                ConfirmDialog(
                    title = androidx.compose.ui.res.pluralStringResource(R.plurals.trash_delete_confirm, paths.size, paths.size),
                    text = stringResource(R.string.trash_delete_text),
                    actions = listOf(
                        DialogAction(stringResource(R.string.files_delete_forever), danger = true) {
                            confirm = null
                            run { paths.chunked(1000).forEach { model.files!!.deleteFromTrash(root.id, it) } }
                        },
                        DialogAction(stringResource(io.github.ra5on.titanos.ui.R.string.ui_cancel)) { confirm = null },
                    ),
                    onDismiss = { confirm = null },
                )
            }
        }
    }
}

@Composable
private fun SearchRoute(model: FilesModel, route: FilesRoute.Search) {
    val scope = rememberCoroutineScope()
    BackHandler { model.pop() }
    LaunchedEffect(Unit) { if (model.roots.roots == null) model.loadRoots() }
    var ui by remember { mutableStateOf(SearchUi(model.roots.roots.orEmpty(), route.root, route.path, showHidden = model.prefs.showHidden)) }
    LaunchedEffect(model.roots.roots) {
        val roots = model.roots.roots.orEmpty()
        ui = ui.copy(roots = roots, root = ui.root ?: roots.firstOrNull())
    }
    SearchScreen(
        ui,
        onChange = { ui = it },
        onSearch = {
            val root = ui.root ?: return@SearchScreen
            ui = ui.copy(running = true, error = null)
            scope.launch {
                ui = try {
                    val after = if (ui.days > 0) java.time.Instant.now().minus(java.time.Duration.ofDays(ui.days.toLong())).toString() else null
                    val r = model.files!!.search(
                        SearchRequest(
                            root.id, ui.path, ui.query.trim(), ui.content, ui.showHidden,
                            extension = ui.extension.ifBlank { null },
                            minSize = ui.minMb.toLongOrNull()?.times(1024 * 1024),
                            maxSize = ui.maxMb.toLongOrNull()?.times(1024 * 1024),
                            after = after,
                        ),
                    )
                    ui.copy(running = false, result = r)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ui.copy(running = false, error = model.errorOf(e))
                }
            }
        },
        onResult = { f ->
            val root = ui.root ?: return@SearchScreen
            if (f.dir) {
                model.openFolder(Location(root, f.path))
            } else {
                val dir = Location(root, f.path.substringBeforeLast('/', ""))
                val entry = FileEntry(f.name, false, f.size, f.modified)
                val settings = FilesSettings.get(model.appContext)
                val office = if (OfficeChoice.useCatalog(f.name, settings)) model.officeFor(f.name) else null
                if (office != null) {
                    model.push(FilesRoute.Office(dir, f.name, office))
                } else {
                    model.rememberDocument(dir, entry)
                    if (settings.textOpensEditor && Kinds.editable(f.name) && root.writable) model.push(FilesRoute.Editor(dir, f.name))
                    else model.push(FilesRoute.Viewer(dir, listOf(entry), 0))
                }
            }
        },
        onBack = { model.pop() },
    )
}
