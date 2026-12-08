package io.github.ra5on.titanos.files

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import io.github.ra5on.titanos.ui.onSecondaryClick
import io.github.ra5on.titanos.model.FileEntry
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.components.Bar
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.Chip
import io.github.ra5on.titanos.ui.components.Divider
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.RadioMark
import io.github.ra5on.titanos.ui.components.RowIcon
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.theme.okInk
import io.github.ra5on.titanos.ui.components.SnackAction
import io.github.ra5on.titanos.ui.components.Snackbar
import io.github.ra5on.titanos.ui.components.SwipeAction
import io.github.ra5on.titanos.ui.components.SwipeRow
import io.github.ra5on.titanos.ui.generated.IconSquareColors

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.entryClicks(e: FileEntry, selecting: Boolean, on: FolderCallbacks): Modifier =
    (if (on.secondary) onSecondaryClick { on.entryMenu(e) } else this)
        .combinedClickable(
            onClick = { if (selecting) on.select(e) else on.open(e) },
            onLongClick = { on.select(e) },
        )

/** Ziehen (langes Drücken und Bewegen) und, für Ordner, Ablegen darauf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.entryDrag(e: FileEntry, on: FolderCallbacks, selected: Boolean, onHot: (Boolean) -> Unit): Modifier {
    var m = this
    // Ziehen: mit der Maus sofort, am Touchscreen markierter Einträge (langes Drücken markiert, dann ziehen).
    val now by androidx.compose.runtime.rememberUpdatedState(selected)
    on.drag?.let { d ->
        @Suppress("DEPRECATION")
        val block: suspend androidx.compose.foundation.draganddrop.DragAndDropSourceScope.() -> Unit = {
            val scope = this
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (down.type == androidx.compose.ui.input.pointer.PointerType.Mouse || now) {
                    // Eigene Schwelle im ersten Durchgang: Klick und Liste darunter sehen die Bewegung sonst zuerst.
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        if ((ch.position - down.position).getDistance() > slop) {
                            ch.consume()
                            d(e)?.let { scope.startTransfer(it) }
                            break
                        }
                    }
                }
            }
        }
        m = m.dragAndDropSource(drawDragDecoration = {}, block = block)
    }
    val drop = on.drop
    if (e.dir && drop != null) {
        val target = remember(e, drop) {
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent): Boolean { onHot(false); return drop(event, e) }
                override fun onEntered(event: DragAndDropEvent) = onHot(true)
                override fun onExited(event: DragAndDropEvent) = onHot(false)
                override fun onEnded(event: DragAndDropEvent) = onHot(false)
            }
        }
        m = m.dragAndDropTarget(shouldStartDragAndDrop = { DragDrop.accepts(it) }, target = target)
    }
    return m
}

/** Hervorhebung unter dem Mauszeiger, dem Tastaturfokus oder beim Ablegen. */
@Composable
private fun rowTint(selected: Boolean, cursor: Boolean, hot: Boolean, hovered: Boolean): androidx.compose.ui.graphics.Color {
    val c = Titan.colors
    return when {
        hot -> c.accent.copy(alpha = .30f)
        selected -> c.accent.copy(alpha = .16f)
        hovered || cursor -> c.chip
        else -> c.surface
    }
}

@Composable
private fun SelectMark(selected: Boolean) {
    val label = stringResource(if (selected) R.string.files_is_selected else R.string.files_not_selected)
    Box(Modifier.semantics { stateDescription = label }) { RadioMark(selected) }
}

@Composable
internal fun EntryListRow(
    api: FilesApi?,
    location: Location,
    e: FileEntry,
    transfer: Transfer?,
    selected: Boolean,
    selecting: Boolean,
    offline: Boolean,
    on: FolderCallbacks,
    first: Boolean,
    cursor: Boolean = false,
) {
    val c = Titan.colors
    val date = entryDate(e.modified)
    val active = transfer?.takeIf { it.active }
    // Fertig geladen bzw. offline am Handy: grüner Vermerk mit Haken statt des Datums (Entwurf 20/21).
    val mark = when {
        active != null -> null
        transfer?.openable == true -> stringResource(R.string.tr_mark_downloads)
        offline -> stringResource(R.string.tr_mark_phone)
        else -> null
    }
    val sub = listOfNotNull(if (e.dir) null else Format.bytes(e.size), if (mark == null) date else null).joinToString(" · ")
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var hot by remember { mutableStateOf(false) }
    val tint = rowTint(selected, cursor, hot, hovered)
    val trash = on.swipeTrash?.takeIf { location.root.writable }?.let { f ->
        val bin = on.hasTrash(e)
        SwipeAction(stringResource(if (bin) R.string.files_swipe_trash else R.string.files_swipe_delete), TitanIcons.trash, IconSquareColors.red) { f(e) }
    }
    val share = on.swipeShare?.takeIf { !e.dir }?.let { f -> SwipeAction(stringResource(R.string.files_share), TitanIcons.share, IconSquareColors.blue) { f(e) } }
    Column(Modifier.fillMaxWidth()) {
        if (!first) Divider()
        SwipeRow(start = share, end = trash, enabled = !selecting && active == null, background = tint) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(tint)
                    .then(if (cursor) Modifier.border(2.dp, c.accent, RoundedCornerShape(10.dp)) else Modifier)
                    .hoverable(hover)
                    .entryDrag(e, on, selected) { hot = it }
                    .semantics { this.selected = selected },
            ) {
                Row(
                    Modifier.fillMaxWidth().entryClicks(e, selecting, on).heightIn(min = 60.dp).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (selecting) SelectMark(selected)
                    if (!e.dir && Kinds.hasThumb(e.name)) {
                        NasThumb(api, location.root.id, location.full(e.name), e.modified, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), size = 160) { EntryIcon(e) }
                    } else {
                        EntryIcon(e)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = TitanType.rowTitle, color = c.text)
                        if (active != null) {
                            val (done, total) = Format.bytes(active.done) to Format.bytes(maxOf(active.total, e.size))
                            val line = when {
                                active.state == TransferState.Waiting -> stringResource(R.string.tr_row_waiting, stringResource(if (active.waiting == WaitReason.Network) R.string.tr_wait_network else R.string.tr_waiting_start))
                                active.direction == Direction.Upload -> stringResource(R.string.tr_row_uploading, done, total)
                                else -> stringResource(R.string.tr_row_downloading, done, total)
                            }
                            Text(line, style = TitanType.rowSub, color = c.muted, modifier = Modifier.padding(top = 2.dp))
                            Bar(active.fraction, Modifier.padding(top = 8.dp, end = 8.dp))
                        } else {
                            FlowRow(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                                if (sub.isNotEmpty()) Text(sub + if (mark != null) " · " else "", style = TitanType.rowSub, color = c.muted)
                                if (mark != null) {
                                    Icon(TitanIcons.check, null, tint = c.okInk, modifier = Modifier.size(14.dp))
                                    Text(" $mark", style = TitanType.rowSub, color = c.okInk)
                                }
                            }
                        }
                    }
                    when {
                        active != null -> IconButton(TitanIcons.x, stringResource(R.string.tr_cancel_named, e.name), { on.cancelTransfer(active.id) }, size = 20.dp, tint = c.muted)
                        !selecting -> IconButton(TitanIcons.more, stringResource(R.string.files_actions, e.name), { on.entryMenu(e) }, size = 20.dp, tint = c.muted)
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryTile(api: FilesApi?, location: Location, e: FileEntry, selected: Boolean, selecting: Boolean, large: Boolean, on: FolderCallbacks, cursor: Boolean = false) {
    val c = Titan.colors
    val shape = RoundedCornerShape(12.dp)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var hot by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(rowTint(selected, cursor, hot, hovered))
            .border(if (cursor) 2.dp else 1.dp, if (selected || cursor) c.accent else c.border, shape)
            .hoverable(hover)
            .entryDrag(e, on, selected) { hot = it }
            .entryClicks(e, selecting, on).semantics { this.selected = selected }.padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).background(c.bg), contentAlignment = Alignment.Center) {
            if (!e.dir && Kinds.hasThumb(e.name)) {
                NasThumb(api, location.root.id, location.full(e.name), e.modified, Modifier.fillMaxSize()) {
                    EntryIcon(e, if (large) 64.dp else 44.dp)
                }
            } else {
                EntryIcon(e, if (large) 64.dp else 44.dp)
            }
            if (selecting) Box(Modifier.align(Alignment.TopStart).padding(6.dp)) { SelectMark(selected) }
        }
        Text(
            e.name,
            style = if (large) TitanType.body else TitanType.small,
            color = c.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
        if (large) {
            val sub = listOfNotNull(if (e.dir) null else Format.bytes(e.size), entryDate(e.modified)).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = TitanType.small, color = c.muted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun ClipboardBar(clip: Clip, writable: Boolean, onPaste: () -> Unit, onDrop: () -> Unit) {
    val c = Titan.colors
    Card(Modifier.padding(bottom = 10.dp)) {
        ListRow(
            pluralStringResource(if (clip.move) R.plurals.clip_cut else R.plurals.clip_copied, clip.names.size, clip.names.size),
            sub = stringResource(R.string.clip_from, clip.from.place),
            icon = { RowIcon(if (clip.move) TitanIcons.move else TitanIcons.file) },
            right = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (writable) Chip(stringResource(R.string.clip_paste), on = true, onClick = onPaste)
                    IconButton(TitanIcons.x, stringResource(R.string.clip_drop), onDrop, size = 20.dp, tint = c.muted)
                }
            },
        )
    }
}

@Composable
internal fun JobBar(job: Job, running: Int, onClick: () -> Unit) {
    Card(Modifier.padding(bottom = 10.dp)) {
        ListRow(
            jobTitle(job),
            sub = jobProgress(job) + if (running > 1) " · " + pluralStringResource(R.plurals.jobs_more, running - 1, running - 1) else "",
            icon = { RowIcon(TitanIcons.sync) },
            chevron = true,
            onClick = onClick,
            bottom = { Bar(job.fraction, Modifier.padding(top = 8.dp)) },
        )
    }
}

/** „Rückgängig“ nach Papierkorb, Verschieben, Umbenennen (Entwurf 11), als Meldung unten. */
@Composable
internal fun BoxScope.UndoBar(u: UndoOffer, onUndo: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) {
    Snackbar(
        text = when (u.kind) {
            UndoKind.Trash -> pluralStringResource(R.plurals.undo_trash, u.count, u.count)
            UndoKind.Move -> pluralStringResource(R.plurals.undo_move, u.count, u.count)
            UndoKind.Rename -> stringResource(R.string.undo_rename)
        },
        actions = listOf(SnackAction(stringResource(R.string.undo_do), onUndo)),
        onDismiss = onDismiss,
        modifier = modifier,
        key = u,
        startedAt = u.at,
    )
}

/** Herunterziehen lädt neu (Entwurf 11). */
@Composable
internal fun RefreshBox(refresh: (suspend () -> Unit)?, content: @Composable () -> Unit) =
    io.github.ra5on.titanos.ui.components.PullRefresh(refresh, Modifier.fillMaxSize(), content)

/** Titel eines Auftrags in Worten. */
@Composable
fun jobTitle(j: Job): String {
    val what = j.names?.let { if (it.size == 1) it[0] else pluralStringResource(R.plurals.jobs_items, it.size, it.size) } ?: j.dir
    return when (j.operation) {
        "download" -> stringResource(R.string.jobs_download, what)
        "extract" -> stringResource(R.string.jobs_extract, what)
        else -> stringResource(if (j.move) R.string.jobs_move else R.string.jobs_copy, what)
    }
}

@Composable
fun jobProgress(j: Job): String = when {
    j.paused -> stringResource(R.string.jobs_paused)
    j.planning -> stringResource(R.string.jobs_planning)
    j.state == "done" -> if (j.failed > 0) stringResource(R.string.jobs_done_problems, j.failed) else stringResource(R.string.jobs_state_done)
    j.state == "failed" -> stringResource(R.string.jobs_state_failed, j.error.ifEmpty { j.errorCode })
    j.state == "cancelled" -> stringResource(R.string.jobs_state_cancelled)
    j.bytes > 0 -> stringResource(R.string.jobs_bytes, Format.bytes(j.copied), Format.bytes(j.bytes), Format.percent(j.fraction.toDouble()))
    else -> stringResource(R.string.jobs_files, j.done, j.files)
}
