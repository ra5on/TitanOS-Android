package io.github.ra5on.titanos.notes

import android.content.ContentResolver
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.notes.md.MarkdownView
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.theme.dangerInk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/** Notizen und private Textentwürfe des gekoppelten Kontos. */
@Composable
fun NotesRoot(connection: NasConnection, onClose: () -> Unit) {
    val api = remember(connection) { NotesApi(connection) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val journal = remember(connection.mediaScope) { NoteDraftStore(context, connection.mediaScope) }
    val restored = remember(journal) { journal.read() }
    var library by remember(api) { mutableStateOf<Library?>(null) }
    var folder by remember(api) { mutableStateOf(restored?.folder.orEmpty()) }
    var openId by remember(api) { mutableStateOf(restored?.original?.id) }
    var note by remember(api) { mutableStateOf(restored?.original) }
    var query by remember(api) { mutableStateOf("") }
    var draft by remember(api) { mutableStateOf(restored?.text) }
    var confirm by remember(api) { mutableStateOf(false) }
    var busy by remember(api) { mutableStateOf(true) }
    var problem by remember(api) { mutableStateOf<Int?>(null) }
    var fullSearch by remember(api) { mutableStateOf<Pair<String, List<SearchHit>>?>(null) }
    var searchError by remember(api) { mutableStateOf(false) }
    var downloadSelection by remember(api) { mutableStateOf<Pair<Note, Attachment>?>(null) }
    var downloaded by remember(api) { mutableStateOf(false) }
    val backLabel = stringResource(R.string.notes_back)

    fun error(e: Exception): Int = when ((e as? ApiException)?.code) {
        "notes_off" -> R.string.notes_unavailable
        "notes_conflict" -> R.string.notes_conflict
        "notes_read_only", "notes_owner_only" -> R.string.notes_readonly
        "cluster_local_only" -> R.string.notes_cluster
        else -> R.string.notes_error
    }

    fun runRequest(block: suspend () -> Unit) {
        busy = true
        problem = null
        downloaded = false
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { problem = error(e) }
            finally { busy = false }
        }
    }

    val saveAttachment = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val selection = downloadSelection
        downloadSelection = null
        if (uri != null && uri.scheme == ContentResolver.SCHEME_CONTENT && selection != null) {
            runRequest {
                api.download(selection.first, selection.second) {
                    checkNotNull(resolver.openOutputStream(uri, "wt"))
                }
                downloaded = true
            }
        }
    }

    fun reload() = runRequest {
        val id = openId
        if (id == null) {
            val current = api.list()
            library = current
            if (current.folders.none { it.id == folder }) folder = ""
        } else note = api.note(id)
    }

    fun open(id: String) {
        note = null
        openId = id
        reload()
    }

    fun change(text: String) {
        journal.write(NoteDraft(folder, note, text))
        draft = text
    }

    fun finishEdit() {
        journal.clear()
        draft = null
    }

    fun save(text: String, separate: Boolean = false) {
        val before = note
        runRequest {
            val after = if (before == null || separate) {
                val created = api.create(if (separate) "" else folder, text)
                // Keep the new NAS id if the verification request loses its connection.
                journal.write(NoteDraft(created.folder, created, text))
                openId = created.id
                note = created
                api.verify(created.id, text)
            } else if (before.text == text) api.verify(before.id, text) else api.sync(before, text)
            openId = after.id
            note = after
            finishEdit()
        }
    }

    fun back() {
        if (busy) return
        if (draft != null) {
            if (draft == note?.text || (note == null && draft.isNullOrEmpty())) finishEdit()
            else confirm = true
        } else if (openId != null) {
            openId = null
            note = null
            reload()
        } else if (query.isNotBlank()) query = ""
        else if (folder.isNotEmpty()) folder = library?.folders?.firstOrNull { it.id == folder }?.parent.orEmpty()
        else onClose()
    }

    LaunchedEffect(api) { if (restored == null) reload() else busy = false }
    LaunchedEffect(api, query) {
        fullSearch = null
        searchError = false
        val term = query.trim()
        if (term.isNotEmpty()) {
            delay(300)
            try { fullSearch = term to api.search(term) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { searchError = true }
        }
    }
    io.github.ra5on.titanos.ui.components.ProtectWindow(draft != null && draft != note?.text, busy && draft != null)
    BackHandler(onBack = ::back)

    val current = note
    val currentFolder = library?.folders?.firstOrNull { it.id == folder }
    val title = when {
        draft != null && current == null -> stringResource(R.string.notes_new)
        openId != null -> current?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.notes_title)
        else -> currentFolder?.name ?: stringResource(R.string.notes_title)
    }

    Page(topBar = { TopBar(title, onBack = ::back, backLabel = backLabel) }) {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (downloaded) Text(stringResource(R.string.notes_downloaded), color = Titan.colors.text)
            if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Titan.colors.accent)
            problem?.let {
                Text(stringResource(it), color = Titan.colors.dangerInk)
                if (draft == null) TitanButton(stringResource(R.string.notes_refresh), ::reload, enabled = !busy)
            }
            val text = draft
            when {
                text != null -> {
                    OutlinedTextField(text, ::change, Modifier.fillMaxWidth(), minLines = 6,
                        enabled = !busy, label = { Text(stringResource(R.string.notes_content)) })
                    Text(stringResource(R.string.notes_local_draft), color = Titan.colors.muted)
                    if (problem == R.string.notes_conflict) {
                        TitanButton(stringResource(R.string.notes_save_separate), { save(text, separate = true) }, enabled = !busy)
                    }
                    TitanButton(stringResource(R.string.notes_save), { save(text) }, kind = ButtonKind.Primary,
                        enabled = !busy && (current != null || text.isNotBlank()))
                }
                openId != null && current != null -> {
                    if (current.sharedBy.isNotEmpty()) Text(stringResource(R.string.notes_shared, current.sharedBy), color = Titan.colors.muted)
                    if (current.locked) {
                        Text(stringResource(R.string.notes_locked), color = Titan.colors.text)
                    } else {
                        val content = current.text
                        if (!current.readOnly && content != null && !hasRichBlocks(content)) {
                            TitanButton(stringResource(R.string.notes_edit), { change(content) }, enabled = !busy)
                        }
                        if (content != null) NoteContent(content, !current.readOnly && !busy) { index, checked ->
                            save(checkText(content, index, checked))
                        }
                        if (current.attachments.isNotEmpty()) {
                            Text(stringResource(R.string.notes_attachments), style = TitanType.rowTitle, color = Titan.colors.text)
                            current.attachments.forEach { attachment ->
                                if (attachment.encrypted) Text(attachment.name, color = Titan.colors.muted)
                                else TitanButton(attachment.name, {
                                    downloadSelection = current to attachment
                                    saveAttachment.launch(attachment.name.substringAfterLast('/').substringAfterLast('\\').ifBlank { "download" })
                                }, enabled = !busy && downloadSelection == null)
                            }
                        }
                    }
                }
                openId == null && library != null -> {
                    OutlinedTextField(query, { query = it.take(66) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.notes_search)) })
                    if (currentFolder?.readOnly != true && query.isBlank()) {
                        TitanButton(stringResource(R.string.notes_new), { change(""); problem = null },
                            kind = ButtonKind.Primary, enabled = !busy)
                    }
                    val data = library!!
                    val term = query.trim()
                    val folders = if (term.isBlank()) data.folders.filter { it.parent == folder } else data.folders.filter { it.name.contains(term, true) }
                    val hits = fullSearch?.takeIf { it.first == term }?.second
                    val notes = (if (term.isBlank()) data.notes.filter { it.folder == folder } else hits.orEmpty().map { it.note })
                        .sortedByDescending { it.pinned }
                    if (term.isNotBlank() && hits == null) {
                        if (searchError) Text(stringResource(R.string.notes_search_failed), color = Titan.colors.dangerInk)
                        else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = Titan.colors.accent)
                    }
                    folders.forEach { entry ->
                        Entry(entry.name, stringResource(R.string.notes_folder), enabled = !busy) { folder = entry.id; query = "" }
                    }
                    notes.forEach { entry ->
                        val subtitle = when {
                            entry.locked -> stringResource(R.string.notes_locked_short)
                            entry.sharedBy.isNotEmpty() -> stringResource(R.string.notes_shared, entry.sharedBy)
                            else -> hits?.firstOrNull { it.note.id == entry.id }?.line?.ifBlank { entry.excerpt } ?: entry.excerpt
                        }
                        Entry(entry.title.ifBlank { stringResource(R.string.notes_untitled) }, subtitle, !busy) { open(entry.id) }
                    }
                    if (folders.isEmpty() && notes.isEmpty() && (term.isBlank() || hits != null)) Text(stringResource(if (term.isBlank()) R.string.notes_empty else R.string.notes_no_results), color = Titan.colors.muted)
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.notes_discard)) },
        confirmButton = { TextButton({ finishEdit(); confirm = false }) { Text(stringResource(R.string.notes_discard_yes)) } },
        dismissButton = {
            Column {
                TextButton({ confirm = false; onClose() }) { Text(stringResource(R.string.notes_keep_local)) }
                TextButton({ confirm = false }) { Text(stringResource(R.string.notes_keep)) }
            }
        },
    )
}

@Composable
private fun Entry(title: String, subtitle: String, enabled: Boolean, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onOpen).padding(vertical = 8.dp)) {
        Text(title, style = TitanType.rowTitle, color = Titan.colors.text)
        if (subtitle.isNotBlank()) Text(subtitle, style = TitanType.rowSub, color = Titan.colors.muted)
    }
}

@Composable
private fun NoteContent(source: String, writable: Boolean, onCheck: (Int, Boolean) -> Unit) {
    // Render task items in order; don't touch tasks shown inside code examples.
    val checks = remember(source) { checklist(source).associateBy { it.index } }
    val rich = remember(source) { hasRichBlocks(source) }
    val lines = remember(source) { source.lines() }
    var from = 0
    fun part(end: Int) = lines.subList(from, end).joinToString("\n")
    for ((index, check) in checks) {
        val before = part(index)
        if (before.isNotBlank()) NoteMarkdown(before)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(check.checked, onCheckedChange = { onCheck(index, it) }, enabled = writable)
            MarkdownView(check.label, Modifier.weight(1f))
        }
        from = index + 1
    }
    val tail = part(lines.size)
    if (tail.isNotBlank()) NoteMarkdown(tail)
    if (rich) Text(stringResource(R.string.notes_web_blocks), color = Titan.colors.muted)
}

@Composable
private fun NoteMarkdown(source: String) {
    // Never expose internal JSON as visible text or pass it through an editor.
    val plain = remember(source) { withoutRichBlocks(source) }
    if (plain.isNotBlank()) SelectionContainer { MarkdownView(plain) }
}
