package io.github.ra5on.titanos.files

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.ra5on.titanos.model.FileEntry
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CancellationException

/** Was die Startseite eines Office-Programms in einem Ordner zeigt: Ordner, dann passende Dokumente. */
internal fun officeEntries(entries: List<FileEntry>, types: List<String>): List<FileEntry> {
    val visible = entries.filter { !it.name.startsWith(".") }
    val folders = visible.filter { it.dir }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    val docs = visible.filter { !it.dir && Kinds.ext(it.name) in types }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    return folders + docs
}

private fun officePrefs(c: Context) = c.getSharedPreferences("office-home", Context.MODE_PRIVATE)

/**
 * T-Word, T-Exel, T-PDF … vom Startbildschirm (1.09): statt in den Browser
 * führt die Kachel in die App. Man blättert durch die Freigaben, öffnet ein
 * passendes Dokument im eingebetteten Programm ([OfficeScreen], mit der
 * Sitzung der App) oder legt im gezeigten Ordner ein neues an. Der letzte
 * Ordner bleibt je Programm gemerkt. [fallback] zeigt den bisherigen Weg über
 * den Browser, wenn das NAS das Programm nicht als Office-Programm meldet.
 */
@Composable
fun OfficeHome(model: FilesModel, appId: String, onBrowser: () -> Unit, onClose: () -> Unit, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val preferenceKey = model.files?.mediaScope?.let { "$it/$appId" }
    var loaded by remember(model, appId) { mutableStateOf(false) }
    LaunchedEffect(model, appId) {
        if (model.roots.roots == null) model.loadRoots()
        if (model.webapps.none { it.id == appId }) model.loadWebapps()
        loaded = true
    }
    val app = model.webapps.firstOrNull { it.id == appId && it.ready && it.trusted == true }
    if (app == null) {
        if (loaded) fallback() else Loading(appId, onClose)
        return
    }
    if (app.types.isEmpty()) {
        // Standalone tools (e.g. T-Light) can run without requesting access to a NAS document.
        OfficeScreen(model, app, Location(io.github.ra5on.titanos.model.FileRoot("", "")), null, onClose)
        return
    }
    val roots = model.roots.roots
    var location by remember(roots, preferenceKey) {
        mutableStateOf(
            preferenceKey?.let { officePrefs(context).getString(it, null) }?.let { saved ->
                val rootId = saved.substringBefore('|')
                roots?.firstOrNull { it.id == rootId }?.let { Location(it, saved.substringAfter('|', "")) }
            },
        )
    }
    var editing by remember { mutableStateOf<Pair<Location, String?>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val open = editing
    if (open != null) {
        OfficeScreen(model, app, open.first, open.second, onClose = { editing = null; reload++ })
        return
    }
    fun go(to: Location?) {
        location = to
        preferenceKey?.let { key -> officePrefs(context).edit { if (to == null) remove(key) else putString(key, "${to.root.id}|${to.path}") } }
    }
    BackHandler {
        val l = location
        when {
            l == null -> onClose()
            l.path.isEmpty() -> go(null)
            else -> go(l.upTo(l.segments.size - 1))
        }
    }
    var entries by remember { mutableStateOf<List<FileEntry>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(location, reload) {
        val l = location ?: return@LaunchedEffect
        entries = null
        failed = false
        try {
            entries = officeEntries(model.files?.list(l.root.id, l.path).orEmpty(), app.types)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val c = Titan.colors
    val l = location
    Page(
        topBar = {
            Box(Modifier.statusBarsPadding()) {
                TopBar(
                    app.name.ifBlank { appId },
                    onBack = {
                        when {
                            l == null -> onClose()
                            l.path.isEmpty() -> go(null)
                            else -> go(l.upTo(l.segments.size - 1))
                        }
                    },
                    backLabel = stringResource(UiR.string.ui_back),
                    actions = { IconButton(TitanIcons.globe, stringResource(R.string.office_home_browser), onBrowser) },
                )
            }
        },
        // Neu anlegen nur, wo das Programm es kann (T-Word, T-Exel; nicht T-PDF) und das Konto schreiben darf.
        bottomBar = if (l != null && l.root.writable && (app.startNew == true || app.opensBlankWorkbook)) {
            {
                Box(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    TitanButton(stringResource(R.string.office_home_new), { editing = l to null }, Modifier.fillMaxWidth(), ButtonKind.Primary, icon = TitanIcons.plus)
                }
            }
        } else null,
    ) {
        Text(
            if (l == null) stringResource(R.string.office_home_intro) else l.place.replace("/", " › "),
            style = TitanType.body,
            color = c.muted,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 10.dp),
        )
        if (l == null) {
            val error = model.roots.error
            when {
                roots == null && error == null -> Text(stringResource(R.string.office_home_loading), style = TitanType.body, color = c.muted)
                roots == null -> Problem(stringResource(R.string.office_home_failed))
                else -> Card {
                    roots.forEachIndexed { i, r -> FolderLine(r.name, i > 0) { go(Location(r)) } }
                }
            }
        } else {
            val list = entries
            when {
                failed -> Problem(stringResource(R.string.office_home_failed))
                list == null -> Text(stringResource(R.string.office_home_loading), style = TitanType.body, color = c.muted)
                list.isEmpty() -> Text(stringResource(R.string.office_home_empty, app.types.joinToString(", ") { ".$it" }), style = TitanType.body, color = c.muted)
                else -> Card {
                    list.forEachIndexed { i, e ->
                        if (e.dir) FolderLine(e.name, i > 0) { go(l.child(e.name)) }
                        else ListRow(
                            e.name,
                            sub = Format.bytes(e.size),
                            icon = { Icon(if (Kinds.ext(e.name) == "pdf") TitanIcons.pdf else TitanIcons.file, null, tint = c.accent, modifier = Modifier.size(24.dp)) },
                            divider = i > 0,
                            onClick = { editing = l to e.name },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderLine(name: String, divider: Boolean, onClick: () -> Unit) {
    ListRow(
        name,
        icon = { Icon(TitanIcons.folder, null, tint = Titan.colors.accent, modifier = Modifier.size(24.dp)) },
        chevron = true,
        divider = divider,
        onClick = onClick,
    )
}

@Composable
private fun Loading(title: String, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    Page(topBar = { Box(Modifier.statusBarsPadding()) { TopBar(title, onBack = onClose, backLabel = stringResource(UiR.string.ui_back)) } }) {
        Text(stringResource(R.string.office_home_loading), style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(top = 16.dp))
    }
}
