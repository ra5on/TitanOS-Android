package io.github.ra5on.titanos.files

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import io.github.ra5on.titanos.model.FileEntry
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.Chip
import io.github.ra5on.titanos.ui.components.EmptyState
import io.github.ra5on.titanos.ui.components.Fab
import io.github.ra5on.titanos.ui.components.FileTypeIcon
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** Was die Ordneransicht zeigt; alles Weitere kommt über [FolderCallbacks]. */
data class FolderUi(
    val state: FolderState,
    val entries: List<FileEntry>,
    val view: FileView = FileView.List,
    val sort: SortBy = SortBy.Name,
    val descending: Boolean = false,
    val selected: Set<String> = emptySet(),
    val uploads: List<Transfer> = emptyList(),
    val clipboard: Clip? = null,
    val jobs: List<Job> = emptyList(),
    val undo: UndoOffer? = null,
    val offlinePaths: Set<String> = emptySet(),
    /** Zeile unter dem Tastaturfokus (Pfeiltasten). */
    val cursor: String? = null,
    /** Datei in der Vorschau daneben (ab Split). */
    val previewing: String? = null,
    /** Die neueste Übertragung je Datei dieses Ordners (Fortschritt in der Zeile, „in Downloads“). */
    val transfers: Map<String, Transfer> = emptyMap(),
    /** Alle laufenden Übertragungen (Ring oben) und wann die letzte fertig wurde. */
    val summary: TransferSummary = TransferSummary(0, 0, 0, 0, 0, null),
    val ringDoneAt: Long = 0,
) {
    val selecting: Boolean get() = selected.isNotEmpty()
    val writable: Boolean get() = state.location.root.writable
}

class FolderCallbacks(
    val back: () -> Unit,
    val crumb: (Int) -> Unit,
    val open: (FileEntry) -> Unit,
    val select: (FileEntry) -> Unit,
    val entryMenu: (FileEntry) -> Unit,
    val add: () -> Unit,
    val menu: () -> Unit,
    val search: () -> Unit,
    val sortMenu: () -> Unit,
    val clearSelection: () -> Unit = {},
    val selectAll: () -> Unit = {},
    val shareSelected: () -> Unit = {},
    val selectionMenu: () -> Unit = {},
    val paste: () -> Unit = {},
    val dropClipboard: () -> Unit = {},
    val jobs: () -> Unit = {},
    val undo: () -> Unit = {},
    val dismissUndo: () -> Unit = {},
    /** Was beim Ziehen eines Eintrags mitgeht; null: Ziehen aus. */
    val drag: ((FileEntry) -> DragAndDropTransferData?)? = null,
    /** Abgelegt auf einem Ordner (Eintrag) oder in den offenen Ordner (null). */
    val drop: ((DragAndDropEvent, FileEntry?) -> Boolean)? = null,
    /** Rechtsklick öffnet das Menü. */
    val secondary: Boolean = true,
    /** Ring oben: die Seite „Übertragungen“. */
    val transfers: () -> Unit = {},
    val cancelTransfer: (Long) -> Unit = {},
    /** Herunterziehen lädt neu (null: aus). */
    val refresh: (suspend () -> Unit)? = null,
    /** Wischen (Entwurf 11): nach links in den Papierkorb bzw. löschen, nach rechts teilen; null: aus. */
    val swipeTrash: ((FileEntry) -> Unit)? = null,
    val swipeShare: ((FileEntry) -> Unit)? = null,
    /** Ob ein Eintrag in den Papierkorb geht (sonst heißt die Aktion „Löschen“ und fragt). */
    val hasTrash: (FileEntry) -> Boolean = { true },
)

@Composable
private fun sortLabel(sort: SortBy, descending: Boolean): String {
    val name = stringResource(
        when (sort) {
            SortBy.Name -> R.string.sort_name
            SortBy.Size -> R.string.sort_size
            SortBy.Modified -> R.string.sort_modified
            SortBy.Type -> R.string.sort_type
        },
    )
    return "$name ${if (descending) "↓" else "↑"}"
}

/**
 * Ordner (Entwurf 21, wie routes/files im Web): Pfad als Chips, Sortierung
 * und Ansicht, Liste oder Raster mit Vorschaubildern, Mehrfachauswahl durch
 * langes Tippen, Einfügen aus der Zwischenablage, laufende Aufträge und
 * „Rückgängig“; „+“ für Hochladen und Neues.
 */
@Composable
fun FolderScreen(
    ui: FolderUi,
    api: FilesApi?,
    on: FolderCallbacks,
    bottomBar: @Composable () -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val c = Titan.colors
    val location = ui.state.location
    val title = location.segments.lastOrNull() ?: location.root.name
    var hotFolder by remember { mutableStateOf(false) }
    val folderDrop = on.drop?.let { drop ->
        remember(drop) {
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent): Boolean { hotFolder = false; return drop(event, null) }
                override fun onEntered(event: DragAndDropEvent) { hotFolder = true }
                override fun onExited(event: DragAndDropEvent) { hotFolder = false }
                override fun onEnded(event: DragAndDropEvent) { hotFolder = false }
            }
        }
    }
    Box(
        (if (folderDrop != null) Modifier.dragAndDropTarget(shouldStartDragAndDrop = { DragDrop.accepts(it) }, target = folderDrop) else Modifier)
            .then(if (hotFolder) Modifier.border(3.dp, c.accent) else Modifier),
    ) {
        Page(
            scroll = false,
            topBar = {
                Box(Modifier.statusBarsPadding()) {
                    if (ui.selecting) {
                        TopBar(
                            pluralStringResource(R.plurals.files_selected, ui.selected.size, ui.selected.size),
                            onBack = on.clearSelection,
                            backLabel = stringResource(R.string.files_selection_clear),
                            actions = {
                                IconButton(TitanIcons.check, stringResource(R.string.files_select_all), on.selectAll)
                                IconButton(TitanIcons.share, stringResource(R.string.files_share), on.shareSelected)
                                IconButton(TitanIcons.more, stringResource(R.string.files_selection_more), on.selectionMenu)
                            },
                        )
                    } else {
                        TopBar(title, onBack = on.back, backLabel = stringResource(UiR.string.ui_back), actions = {
                            TransferRing(ui.summary, ui.ringDoneAt, on.transfers)
                            IconButton(TitanIcons.search, stringResource(UiR.string.ui_search), on.search)
                            IconButton(TitanIcons.more, stringResource(UiR.string.ui_more), on.menu)
                        })
                    }
                }
            },
            bottomBar = bottomBar,
            overlay = {
                if (ui.writable && !ui.selecting) {
                    Fab(TitanIcons.plus, stringResource(R.string.files_add), on.add, Modifier.align(Alignment.BottomEnd).padding(18.dp))
                }
                overlay()
            },
        ) {
            val header: @Composable () -> Unit = {
                Column {
                    val crumbs = listOf(location.root.name) + location.segments
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 12.dp).semantics { contentDescription = crumbs.joinToString(" › ") },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        crumbs.forEachIndexed { i, name ->
                            if (i > 0) Icon(TitanIcons.chev, null, tint = c.muted, modifier = Modifier.size(16.dp))
                            Chip(name, on = i == crumbs.lastIndex, onClick = { on.crumb(i) })
                        }
                    }
                    FlowRow(
                        Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Chip(sortLabel(ui.sort, ui.descending), onClick = on.sortMenu)
                        Chip(
                            stringResource(
                                when (ui.view) {
                                    FileView.List -> R.string.view_list
                                    FileView.Small -> R.string.view_small
                                    FileView.Large -> R.string.view_large
                                },
                            ),
                            onClick = on.sortMenu,
                        )
                        if (!location.root.writable) Chip(stringResource(R.string.files_read_only))
                    }
                    ui.clipboard?.let { clip -> ClipboardBar(clip, ui.writable, on.paste, on.dropClipboard) }
                    ui.jobs.firstOrNull { it.running }?.let { j -> JobBar(j, ui.jobs.count { it.running }, on.jobs) }
                    ui.state.error?.let { Problem(errorText(it), Modifier.padding(bottom = 12.dp)) }
                }
            }
            val entries = ui.entries
            val extraUploads = ui.uploads.filter { u -> entries.none { it.name == u.name } }
            RefreshBox(on.refresh) {
            // Auch ohne Einträge scrollbar, damit Herunterziehen neu lädt.
            val still = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            when {
                ui.state.entries == null && ui.state.error == null -> Column(still) {
                    header()
                    Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = c.muted)
                }
                ui.state.entries == null -> Column(still) { header() }
                entries.isEmpty() && extraUploads.isEmpty() -> Column(still) {
                    header()
                    EmptyState(stringResource(R.string.files_empty), if (ui.writable) stringResource(R.string.files_empty_text) else "")
                }
                ui.view == FileView.List -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    item(key = "_header") { header() }
                    items(entries, key = { "e:" + it.name }) { e ->
                        EntryListRow(api, location, e, ui.transfers[e.name], e.name in ui.selected, ui.selecting, location.full(e.name) in ui.offlinePaths, on, first = e == entries.first(), cursor = ui.cursor == e.name || ui.previewing == e.name)
                    }
                    items(extraUploads, key = { "u:" + it.id }) { u -> UploadRow(u) }
                }
                else -> {
                    val min = if (ui.view == FileView.Small) 104.dp else 168.dp
                    LazyVerticalGrid(GridCells.Adaptive(min), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "_header", span = { GridItemSpan(maxLineSpan) }) { header() }
                        items(entries, key = { "e:" + it.name }) { e ->
                            EntryTile(api, location, e, e.name in ui.selected, ui.selecting, ui.view == FileView.Large, on, cursor = ui.cursor == e.name || ui.previewing == e.name)
                        }
                        items(extraUploads, key = { "u:" + it.id }, span = { GridItemSpan(maxLineSpan) }) { u -> UploadRow(u) }
                    }
                }
            }
            }
        }
        ui.undo?.let { u -> UndoBar(u, on.undo, on.dismissUndo, Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp)) }
    }
}

@Composable
private fun UploadRow(u: Transfer) {
    ListRow(
        title = u.name,
        sub = Format.bytes(u.total),
        icon = { FileTypeIcon(iconFor(u.name)) },
        right = { Text(stringResource(R.string.files_uploading, Format.percent(u.fraction.toDouble())), style = TitanType.small, color = Titan.colors.muted) },
        divider = true,
    )
}
