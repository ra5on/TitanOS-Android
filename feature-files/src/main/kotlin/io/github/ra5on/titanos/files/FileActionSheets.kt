package io.github.ra5on.titanos.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.github.ra5on.titanos.model.FileEntry
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.RadioMark
import io.github.ra5on.titanos.ui.components.RowIcon
import io.github.ra5on.titanos.ui.components.Sheet
import io.github.ra5on.titanos.ui.components.Toggle
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.theme.dangerInk

/** Sortierung und Ansicht (Blatt). */
@Composable
fun BoxScope.SortSheet(
    view: FileView,
    sort: SortBy,
    descending: Boolean,
    showHidden: Boolean,
    remembered: Boolean,
    onChange: (FileView, SortBy, Boolean) -> Unit,
    onHidden: (Boolean) -> Unit,
    onRemember: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Titan.colors
    val on = stringResource(UiR.string.ui_on)
    val off = stringResource(UiR.string.ui_off)
    Sheet(onDismiss) {
        Text(stringResource(R.string.sort_title), style = TitanType.rowTitle, color = c.text, modifier = Modifier.padding(bottom = 10.dp))
        Card(background = c.bg) {
            SortBy.entries.forEachIndexed { i, s ->
                ListRow(
                    stringResource(
                        when (s) {
                            SortBy.Name -> R.string.sort_name
                            SortBy.Size -> R.string.sort_size
                            SortBy.Modified -> R.string.sort_modified
                            SortBy.Type -> R.string.sort_type
                        },
                    ),
                    right = { RadioMark(s == sort) },
                    divider = i > 0,
                    onClick = { onChange(view, s, descending) },
                )
            }
        }
        Card(background = c.bg, modifier = Modifier.padding(top = 10.dp)) {
            ListRow(stringResource(R.string.sort_ascending), right = { RadioMark(!descending) }, onClick = { onChange(view, sort, false) })
            ListRow(stringResource(R.string.sort_descending), right = { RadioMark(descending) }, divider = true, onClick = { onChange(view, sort, true) })
        }
        Text(stringResource(R.string.view_title), style = TitanType.rowTitle, color = c.text, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp))
        Card(background = c.bg) {
            FileView.entries.forEachIndexed { i, v ->
                ListRow(
                    stringResource(
                        when (v) {
                            FileView.List -> R.string.view_list
                            FileView.Small -> R.string.view_small
                            FileView.Large -> R.string.view_large
                        },
                    ),
                    icon = { RowIcon(if (v == FileView.List) TitanIcons.file else TitanIcons.grid) },
                    right = { RadioMark(v == view) },
                    divider = i > 0,
                    onClick = { onChange(v, sort, descending) },
                )
            }
        }
        Card(background = c.bg, modifier = Modifier.padding(top = 10.dp)) {
            ListRow(
                stringResource(R.string.view_hidden), sub = stringResource(R.string.view_hidden_text),
                right = { Toggle(showHidden, onHidden, on, off) }, onClick = { onHidden(!showHidden) },
            )
            ListRow(
                stringResource(R.string.view_remember), sub = stringResource(R.string.view_remember_text),
                right = { Toggle(remembered, onRemember, on, off) }, divider = true, onClick = { onRemember(!remembered) },
            )
        }
    }
}

/** „+“: Hochladen und Neues (wie MobileActions „Neu“ im Web). */
@Composable
fun BoxScope.AddSheet(
    canPaste: Boolean,
    onUpload: () -> Unit,
    onCamera: (() -> Unit)?,
    onFolder: () -> Unit,
    onFile: () -> Unit,
    onUrl: () -> Unit,
    onPaste: () -> Unit,
    onDismiss: () -> Unit,
    onFolderUpload: (() -> Unit)? = null,
) {
    val c = Titan.colors
    Sheet(onDismiss) {
        Card(background = c.bg) {
            onFolderUpload?.let { f -> ListRow(stringResource(R.string.add_folder_upload), sub = stringResource(R.string.add_folder_upload_text), icon = { RowIcon(TitanIcons.folder) }, onClick = { onDismiss(); f() }) }
            ListRow(stringResource(R.string.add_upload), sub = stringResource(R.string.add_upload_text), icon = { RowIcon(TitanIcons.upload) }, onClick = { onDismiss(); onUpload() })
            onCamera?.let { cam -> ListRow(stringResource(R.string.add_camera), icon = { RowIcon(TitanIcons.photo) }, divider = true, onClick = { onDismiss(); cam() }) }
            ListRow(stringResource(R.string.add_folder), icon = { RowIcon(TitanIcons.folder) }, divider = true, onClick = { onDismiss(); onFolder() })
            ListRow(stringResource(R.string.add_file), sub = stringResource(R.string.add_file_text), icon = { RowIcon(TitanIcons.edit) }, divider = true, onClick = { onDismiss(); onFile() })
            ListRow(stringResource(R.string.add_url), sub = stringResource(R.string.add_url_text), icon = { RowIcon(TitanIcons.globe) }, divider = true, onClick = { onDismiss(); onUrl() })
            if (canPaste) ListRow(stringResource(R.string.clip_paste), icon = { RowIcon(TitanIcons.file) }, divider = true, onClick = { onDismiss(); onPaste() })
        }
    }
}

/** Menü des Ordners (⋮). */
@Composable
fun BoxScope.FolderMenu(
    name: String,
    favorite: Boolean,
    offline: Boolean,
    hasTrash: Boolean,
    onFavorite: (Boolean) -> Unit,
    onOffline: (Boolean) -> Unit,
    onSelectAll: () -> Unit,
    onProperties: () -> Unit,
    onTrash: () -> Unit,
    onJobs: () -> Unit,
    onUsage: () -> Unit,
    onDuplicates: () -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
    onWindow: (() -> Unit)? = null,
    onCompare: (() -> Unit)? = null,
) {
    val c = Titan.colors
    val on = stringResource(UiR.string.ui_on)
    val off = stringResource(UiR.string.ui_off)
    Sheet(onDismiss) {
        Text(name, style = TitanType.rowTitle, color = c.text, modifier = Modifier.padding(bottom = 12.dp))
        Card(background = c.bg) {
            ListRow(stringResource(R.string.menu_favorite), sub = stringResource(R.string.menu_favorite_text), icon = { RowIcon(TitanIcons.pin) },
                right = { Toggle(favorite, onFavorite, on, off) }, onClick = { onFavorite(!favorite) })
            ListRow(stringResource(R.string.off_folder_toggle), sub = stringResource(R.string.off_folder_toggle_text), icon = { RowIcon(TitanIcons.offline) },
                right = { Toggle(offline, onOffline, on, off) }, divider = true, onClick = { onOffline(!offline) })
        }
        Card(background = c.bg, modifier = Modifier.padding(top = 10.dp)) {
            ListRow(stringResource(R.string.files_select_all), icon = { RowIcon(TitanIcons.check) }, onClick = { onDismiss(); onSelectAll() })
            ListRow(stringResource(R.string.files_properties), icon = { RowIcon(TitanIcons.info) }, divider = true, onClick = { onDismiss(); onProperties() })
            ListRow(stringResource(R.string.menu_reload), icon = { RowIcon(TitanIcons.restart) }, divider = true, onClick = { onDismiss(); onReload() })
            onWindow?.let { w -> ListRow(stringResource(R.string.window_open), icon = { RowIcon(TitanIcons.monitor) }, divider = true, onClick = { onDismiss(); w() }) }
            if (hasTrash) ListRow(stringResource(R.string.files_trash), icon = { RowIcon(TitanIcons.trash) }, chevron = true, divider = true, onClick = { onDismiss(); onTrash() })
            ListRow(stringResource(R.string.jobs_title), icon = { RowIcon(TitanIcons.sync) }, chevron = true, divider = true, onClick = { onDismiss(); onJobs() })
        }
        Card(background = c.bg, modifier = Modifier.padding(top = 10.dp)) {
            ListRow(stringResource(R.string.usage_title), sub = stringResource(R.string.usage_text), icon = { RowIcon(TitanIcons.hdd) }, chevron = true, onClick = { onDismiss(); onUsage() })
            ListRow(stringResource(R.string.dupes_title), sub = stringResource(R.string.dupes_text), icon = { RowIcon(TitanIcons.file) }, chevron = true, divider = true, onClick = { onDismiss(); onDuplicates() })
            onCompare?.let { cmp -> ListRow(stringResource(R.string.compare_title), sub = stringResource(R.string.compare_text), icon = { RowIcon(TitanIcons.nodes) }, chevron = true, divider = true, onClick = { onDismiss(); cmp() }) }
        }
    }
}

/** Aktionen einer Datei oder eines Ordners (Entwurf 22) – auch für die Auswahl. */
@Composable
fun BoxScope.EntrySheet(
    entries: List<FileEntry>,
    withTrash: Boolean,
    writable: Boolean,
    offline: Boolean?,
    officeName: String?,
    onOffline: (Boolean) -> Unit,
    onOpen: (() -> Unit)?,
    onOffice: () -> Unit,
    onOpenWith: (() -> Unit)?,
    onShare: () -> Unit,
    onDownload: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: (() -> Unit)?,
    onBatchRename: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onExtract: (() -> Unit)?,
    onProperties: (() -> Unit)?,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onWindow: (() -> Unit)? = null,
    onDocker: (() -> Unit)? = null,
) {
    val c = Titan.colors
    val single = entries.singleOrNull()
    val files = entries.filter { !it.dir }
    Sheet(onDismiss) {
        Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (single != null) EntryIcon(single) else RowIcon(TitanIcons.check, size = 32.dp)
            Column(Modifier.weight(1f)) {
                Text(single?.name ?: pluralStringResource(R.plurals.files_selected, entries.size, entries.size), style = TitanType.rowTitle, color = c.text)
                val size = Format.bytes(files.sumOf { it.size })
                val date = single?.let { s -> Format.instant(s.modified)?.let { Format.longDate(it) } }
                Text(
                    when {
                        single?.dir == true -> date ?: ""
                        date != null -> stringResource(R.string.files_changed, size, date)
                        else -> size
                    },
                    style = TitanType.rowSub,
                    color = c.muted,
                )
            }
        }
        fun go(f: () -> Unit) { onDismiss(); f() }
        Card(background = c.bg) {
            var divider = false
            @Composable
            fun row(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, sub: String? = null, danger: Boolean = false, action: () -> Unit) {
                ListRow(
                    title, sub = sub, icon = { RowIcon(icon, tint = if (danger) c.dangerInk else c.muted) },
                    titleColor = if (danger) c.dangerInk else c.text, divider = divider, onClick = { go(action) },
                )
                divider = true
            }
            onOpen?.let { row(stringResource(R.string.entry_open), TitanIcons.file, action = it) }
            onWindow?.let { row(stringResource(R.string.window_open), TitanIcons.monitor, action = it) }
            officeName?.let { row(stringResource(R.string.view_open_in, it), TitanIcons.edit, action = onOffice) }
            onEdit?.let { row(stringResource(R.string.view_edit), TitanIcons.edit, action = it) }
            onOpenWith?.let { row(stringResource(R.string.view_open_with), TitanIcons.box, stringResource(R.string.view_open_with_text), action = it) }
            onDocker?.let { row(stringResource(R.string.docker_title), TitanIcons.docker, action = it) }
            if (files.isNotEmpty()) row(stringResource(R.string.files_share), TitanIcons.share, stringResource(R.string.files_share_text), action = onShare)
            row(
                stringResource(R.string.files_download), TitanIcons.download,
                if (entries.size > 1 || single?.dir == true) stringResource(R.string.download_zip_text) else null, action = onDownload,
            )
            if (offline != null) {
                ListRow(
                    stringResource(R.string.files_offline),
                    sub = stringResource(R.string.files_offline_text),
                    icon = { RowIcon(TitanIcons.offline) },
                    right = { Toggle(offline, onOffline, stringResource(UiR.string.ui_on), stringResource(UiR.string.ui_off)) },
                    divider = divider,
                )
                divider = true
            }
            row(stringResource(R.string.entry_copy), TitanIcons.file, stringResource(R.string.entry_copy_text), action = onCopy)
            if (writable) {
                row(stringResource(R.string.entry_cut), TitanIcons.move, stringResource(R.string.entry_cut_text), action = onCut)
                onRename?.let { row(stringResource(R.string.files_rename), TitanIcons.edit, action = it) }
                onBatchRename?.let { row(stringResource(R.string.batch_title), TitanIcons.edit, stringResource(R.string.batch_text), action = it) }
                onExtract?.let { row(stringResource(R.string.extract_title), TitanIcons.archive, action = it) }
            }
            onProperties?.let { row(stringResource(R.string.files_properties), TitanIcons.info, action = it) }
            if (writable) {
                row(stringResource(if (withTrash) R.string.files_to_trash else R.string.files_delete_forever), TitanIcons.trash, danger = true, action = onDelete)
            }
        }
    }
}
