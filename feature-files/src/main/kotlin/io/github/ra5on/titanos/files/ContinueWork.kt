package io.github.ra5on.titanos.files

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.TitanApi
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.SectionHeader
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class ResumeFile(val root: String, val path: String, val draftId: String? = null)
private data class LocalHistory(val recent: List<ResumeFile> = emptyList(), val drafts: List<ResumeFile> = emptyList())

private fun history(context: Context, scope: String) = callbackFlow {
    val stores = listOf(Recents.prefs(context, scope), TextDrafts(context, scope).prefs)
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
    stores.forEach { it.registerOnSharedPreferenceChangeListener(listener) }
    trySend(Unit)
    awaitClose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(listener) } }
}.conflate().map {
    val drafts = TextDrafts(context, scope).list().map { ResumeFile(it.root.id, it.path, it.copyId) }
        .sortedWith(compareBy({ it.path }, { it.draftId }))
    val recent = Recents.list(context, scope).filterNot { item -> drafts.any { it.root == item.root && it.path == item.path } }
    LocalHistory(recent.take(5).map { ResumeFile(it.root, it.path) }, drafts)
}.flowOn(Dispatchers.IO)

internal fun FilesModel.pausedTransfers(scope: String) = transfers.items.filter {
    it.scope == scope && it.state == TransferState.Waiting && it.waiting != WaitReason.None
}

internal fun isOfflineFailure(error: Exception): Boolean = error is ConnectException || error is NoRouteToHostException ||
    error is UnknownHostException || error is SocketTimeoutException

/** The queue is local. Resolve each relevant NAS path again before exposing a transfer in the detail view. */
internal suspend fun accessibleWaiting(connection: NasConnection, waiting: List<Transfer>): Set<Long> {
    val candidates = waiting.filter { it.scope == connection.mediaScope && it.state == TransferState.Waiting &&
        it.waiting != WaitReason.None && it.direction != Direction.Share }
    if (candidates.isEmpty()) return emptySet()
    val roots = TitanApi(connection).roots().associateBy { it.id }
    val api = FilesApi(connection)
    val ids = mutableSetOf<Long>()
    for (item in candidates) {
        val root = roots[item.root] ?: continue
        val upload = item.direction == Direction.Upload
        if (upload && !root.writable) continue
        val path = if (upload) item.dir else listOf(item.dir, item.name).filter(String::isNotEmpty).joinToString("/")
        val rights = try {
            api.properties(root.id, path).access
        } catch (e: ApiException) {
            if (e.status == 403 || e.status == 404) continue
            throw e
        }
        if (rights.read && (!upload || rights.write)) ids += item.id
    }
    return ids
}

/** Resolve against the live account and file before constructing a route. Only a scoped local draft can open offline. */
internal suspend fun resumeFile(context: Context, connection: NasConnection, item: ResumeFile): FilesRoute? {
    val api = FilesApi(connection)
    val draft = item.draftId?.let { TextDrafts(context, api.mediaScope).get(item.root, item.path, it) }
    if (item.draftId != null && draft == null) return null
    val name = item.path.substringAfterLast('/')
    val dir = item.path.substringBeforeLast('/', "")
    val root = try {
        val share = TitanApi(connection).roots().firstOrNull { it.id == item.root } ?: return null
        val rights = api.properties(item.root, item.path).access
        if (!rights.read || (draft != null && (!share.writable || !rights.write))) return null
        share.copy(writable = share.writable && rights.write)
    } catch (e: Exception) {
        if (draft != null && isOfflineFailure(e)) return FilesRoute.Editor(Location(draft.root, dir), name, draft.copyId)
        throw e
    }
    val location = Location(root, dir)
    if (draft != null) return FilesRoute.Editor(location, name, draft.copyId)
    val entry = api.list(root.id, dir).firstOrNull { !it.dir && it.name == name } ?: return null
    val prefs = FilesSettings.get(context)
    val kind = Kinds.of(name)
    if ((kind == FileKind.Office && prefs.officeDefault) || (kind == FileKind.Pdf && prefs.pdfInOffice)) {
        OfficeChoice.any(name, api.webapps(), api.fileApps())?.let { return FilesRoute.Office(location, name, it) }
    }
    if (prefs.textOpensEditor && Kinds.editable(name) && root.writable) return FilesRoute.Editor(location, name)
    return FilesRoute.Viewer(location, listOf(entry), 0)
}

@Composable
fun ContinueWork(
    model: FilesModel,
    onOpen: (FilesRoute) -> Unit,
    noteDraft: Boolean = false,
    onNote: (suspend () -> Boolean)? = null,
) {
    val access = model.resumeAccess ?: return
    key(access.api.mediaScope) {
        ScopedContinueWork(model, access, onOpen, noteDraft, onNote)
    }
}

@Composable
private fun ScopedContinueWork(
    model: FilesModel,
    access: FilesAccess,
    onOpen: (FilesRoute) -> Unit,
    noteDraft: Boolean,
    onNote: (suspend () -> Boolean)?,
) {
    val context = LocalContext.current
    val scope = access.api.mediaScope
    val items by remember(scope) { history(context.applicationContext, scope) }.collectAsState(LocalHistory())
    val waiting = model.pausedTransfers(scope)
    if (items.recent.isEmpty() && items.drafts.isEmpty() && waiting.isEmpty() && !noteDraft) return
    var show by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val coroutine = rememberCoroutineScope()
    fun run(action: suspend () -> Boolean) {
        if (busy) return
        busy = true
        error = 0
        coroutine.launch {
            try {
                if (model.resumeAccess?.api?.mediaScope == scope && action()) show = false else error = R.string.continue_unavailable
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiException) {
                error = R.string.continue_unavailable
            } catch (_: Exception) {
                error = R.string.continue_offline
            } finally {
                busy = false
            }
        }
    }
    fun open(file: ResumeFile) = run {
        val route = resumeFile(context, access.connection, file)
        if (route == null || model.resumeAccess?.api?.mediaScope != scope) false else {
            onOpen(route)
            true
        }
    }
    TextButton(onClick = { error = 0; show = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.continue_work)) }
    if (show) AlertDialog(
        onDismissRequest = { if (!busy) show = false },
        title = { Text(stringResource(R.string.continue_work)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (busy) Text(stringResource(UiR.string.ui_loading))
                if (error != 0) Problem(stringResource(error))
                if (items.drafts.isNotEmpty() || noteDraft) SectionHeader(stringResource(R.string.continue_drafts))
                if (noteDraft && onNote != null) ListRow(stringResource(R.string.continue_note), onClick = { run(onNote) })
                for (file in items.drafts) {
                    val duplicate = items.drafts.count { it.root == file.root && it.path == file.path } > 1
                    val path = "${file.root}/${file.path}"
                    ListRow(if (duplicate) stringResource(R.string.edit_draft_copy, path, file.draftId.orEmpty().take(8)) else path, onClick = { open(file) })
                }
                if (items.recent.isNotEmpty()) SectionHeader(stringResource(R.string.continue_recent))
                for (file in items.recent) ListRow(file.path.substringAfterLast('/'), sub = "${file.root}/${file.path}", onClick = { open(file) })
                if (waiting.isNotEmpty()) ListRow(stringResource(R.string.continue_transfers, waiting.size), onClick = {
                    run {
                        val ids = accessibleWaiting(access.connection, waiting)
                        if (ids.isEmpty() || model.resumeAccess?.api?.mediaScope != scope) false else {
                            onOpen(FilesRoute.WaitingTransfers(scope, ids))
                            true
                        }
                    }
                })
            }
        },
        confirmButton = { TextButton(onClick = { show = false }, enabled = !busy) { Text(stringResource(UiR.string.ui_close)) } },
    )
}
