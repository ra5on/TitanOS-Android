package io.github.ra5on.titanos.photos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.model.FileRoot
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Note
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.components.SectionHeader
import io.github.ra5on.titanos.ui.components.TextInput
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.Toggle
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType

/** Foto-Sicherung: Einstellungen (Entwurf 31). */
@Composable
internal fun folderName(f: LocalFolder): String =
    if (f.path.trim('/') == "DCIM/Camera") stringResource(R.string.photos_camera) else f.name

private fun PhotoSettings.has(f: LocalFolder): Boolean = folders?.contains(f.path) ?: defaultFolder(f.path)

/** Schaltet einen Ordner um; aus „ab Werk die Kamera“ wird dabei eine feste Auswahl. */
internal fun PhotoSettings.toggled(f: LocalFolder, all: List<LocalFolder>): PhotoSettings {
    val current = folders ?: all.map { it.path }.filter(::defaultFolder).toSet()
    return copy(folders = if (f.path in current) current - f.path else current + f.path)
}

@Composable
internal fun FolderRow(f: LocalFolder, settings: PhotoSettings, onChange: (PhotoSettings) -> Unit, divider: Boolean, all: List<LocalFolder>) {
    val on = stringResource(UiR.string.ui_on)
    val off = stringResource(UiR.string.ui_off)
    ListRow(
        folderName(f),
        sub = pluralStringResource(R.plurals.photos_elements, f.count, count(f.count)),
        right = { Toggle(settings.has(f), { onChange(settings.toggled(f, all)) }, on, off) },
        divider = divider,
        onClick = { onChange(settings.toggled(f, all)) },
    )
}

/** Alle Ordner am Handy mit Aufnahmen. */
@Composable
fun FoldersScreen(settings: PhotoSettings, folders: List<LocalFolder>, onChange: (PhotoSettings) -> Unit, onBack: () -> Unit) {
    Page(topBar = { Box(Modifier.statusBarsPadding()) { TopBar(stringResource(R.string.photos_folders_title), onBack = onBack, backLabel = stringResource(UiR.string.ui_back)) } }) {
        Spacer(Modifier.height(12.dp))
        Card {
            folders.forEachIndexed { i, f -> FolderRow(f, settings, onChange, divider = i > 0, all = folders) }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun Radio(on: Boolean) {
    val c = Titan.colors
    Box(Modifier.size(26.dp).clip(CircleShape).border(2.dp, if (on) c.accent else c.muted, CircleShape), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size(12.dp).clip(CircleShape).background(c.accent))
    }
}

/**
 * Ziel wählen (1.09): Freigabe mit Schreibrecht, darin durch die Ordner
 * blättern und entscheiden, ob die Aufnahmen direkt in den gezeigten Ordner
 * kommen (z. B. einen vorhandenen „Fotos“-Ordner, auch die Freigabe selbst)
 * oder in einen neuen Ordner darin. [folders]: Unterordner von [pick].browse,
 * null solange sie laden.
 */
@Composable
fun TargetScreen(
    roots: List<FileRoot>?,
    failed: Boolean,
    root: String,
    pick: TargetPick,
    folders: List<String>?,
    foldersFailed: Boolean,
    invalid: Boolean,
    onRoot: (FileRoot) -> Unit,
    onPick: (TargetPick) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    title: String = stringResource(R.string.photos_target_title),
    note: String? = null,
    /** false, solange das gespeicherte Ziel am NAS gesucht wird: nichts übernehmen, was noch nicht stimmt. */
    ready: Boolean = true,
) {
    val c = Titan.colors
    val selected = stringResource(R.string.photos_selected)
    val notSelected = stringResource(R.string.photos_not_selected)
    val rootName = roots?.firstOrNull { it.id == root }?.name ?: root.substringAfter('/')
    val here = if (pick.browse.isEmpty()) rootName else pick.browse.substringAfterLast('/')
    Page(
        topBar = { Box(Modifier.statusBarsPadding()) { TopBar(title, onBack = onBack, backLabel = stringResource(UiR.string.ui_back)) } },
        bottomBar = {
            Box(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                TitanButton(stringResource(R.string.photos_target_save), onSave, Modifier.fillMaxWidth(), ButtonKind.Primary, enabled = ready && root.isNotEmpty() && (pick.mode == PlaceMode.Here || pick.newName.isNotBlank()))
            }
        },
    ) {
        SectionHeader(stringResource(R.string.photos_target_share))
        when {
            failed -> Problem(stringResource(R.string.photos_target_failed))
            roots == null -> Text(stringResource(R.string.photos_target_loading), style = TitanType.body, color = c.muted)
            roots.isEmpty() -> Note(stringResource(R.string.photos_target_no_shares))
            else -> Card {
                roots.forEachIndexed { i, r ->
                    val isOn = r.id == root
                    ListRow(
                        r.name,
                        modifier = Modifier.semantics { stateDescription = if (isOn) selected else notSelected },
                        icon = { Radio(isOn) },
                        divider = i > 0,
                        onClick = { onRoot(r) },
                    )
                }
            }
        }
        if (root.isNotEmpty() && !ready) Text(stringResource(R.string.pt_loading), style = TitanType.body, color = c.muted, modifier = Modifier.padding(top = 16.dp))
        else if (root.isNotEmpty()) TargetFolders(rootName, here, pick, folders, foldersFailed, invalid, onPick, selected, notSelected, note)
    }
}

@Composable
private fun TargetFolders(
    rootName: String,
    here: String,
    pick: TargetPick,
    folders: List<String>?,
    foldersFailed: Boolean,
    invalid: Boolean,
    onPick: (TargetPick) -> Unit,
    selected: String,
    notSelected: String,
    note: String?,
) {
    val c = Titan.colors
    Column {
        SectionHeader(stringResource(R.string.pt_folder))
        Card {
            Crumbs(rootName, pick.browse) { onPick(pick.open(it)) }
            when {
                foldersFailed -> Problem(stringResource(R.string.pt_failed), Modifier.padding(12.dp))
                folders == null -> Text(stringResource(R.string.pt_loading), style = TitanType.body, color = c.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                folders.isEmpty() -> Text(stringResource(R.string.pt_empty), style = TitanType.body, color = c.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                else -> folders.forEach { name ->
                    val open = stringResource(R.string.pt_open, name)
                    ListRow(
                        name,
                        modifier = Modifier.semantics { contentDescription = open },
                        icon = { Icon(TitanIcons.folder, null, tint = c.accent, modifier = Modifier.size(24.dp)) },
                        chevron = true,
                        divider = true,
                        onClick = { onPick(pick.open(if (pick.browse.isEmpty()) name else "${pick.browse}/$name")) },
                    )
                }
            }
        }
        SectionHeader(stringResource(R.string.pt_where))
        Card {
            val isHere = pick.mode == PlaceMode.Here
            ListRow(
                stringResource(R.string.pt_here, here),
                sub = stringResource(R.string.pt_here_sub),
                modifier = Modifier.semantics { stateDescription = if (isHere) selected else notSelected },
                icon = { Radio(isHere) },
                onClick = { onPick(pick.copy(mode = PlaceMode.Here)) },
            )
            ListRow(
                stringResource(R.string.pt_new, here),
                sub = stringResource(R.string.pt_new_sub),
                modifier = Modifier.semantics { stateDescription = if (!isHere) selected else notSelected },
                icon = { Radio(!isHere) },
                divider = true,
                onClick = { onPick(pick.copy(mode = PlaceMode.New)) },
            )
            if (!isHere) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                    TextInput(pick.newName, { onPick(pick.copy(newName = it)) }, stringResource(R.string.pt_new_name), leading = TitanIcons.plus)
                    if (folders?.any { it.equals(pick.newName.trim(), ignoreCase = true) } == true) {
                        Text(stringResource(R.string.pt_new_exists), style = TitanType.small, color = c.muted, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
                    }
                }
            }
        }
        if (invalid) Problem(stringResource(R.string.photos_target_invalid), Modifier.padding(top = 8.dp))
        val result = listOf(rootName, pick.dir).filter { it.isNotEmpty() }.joinToString(" › ") { it.replace("/", " › ") }
        Note(stringResource(R.string.pt_result, result), Modifier.padding(top = 12.dp), icon = TitanIcons.cloud)
        note?.let { Note(it, Modifier.padding(top = 8.dp)) }
    }
}

/** „Patrick › Fotos › 2024“: jede Stufe ist antippbar, die letzte ist der gezeigte Ordner. */
@Composable
private fun Crumbs(rootName: String, path: String, onOpen: (String) -> Unit) {
    val c = Titan.colors
    val all = crumbs(path)
    val scroll = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(path) { scroll.animateScrollTo(scroll.maxValue) }
    val label = stringResource(R.string.pt_path)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 8.dp, vertical = 6.dp).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (path.isNotEmpty()) {
            Icon(
                TitanIcons.back, stringResource(UiR.string.ui_back), tint = c.accent,
                modifier = Modifier.clip(CircleShape).clickable { onOpen(parentOf(path)) }.padding(10.dp).size(20.dp),
            )
        }
        all.forEachIndexed { i, p ->
            if (i > 0) Icon(TitanIcons.chev, null, tint = c.muted, modifier = Modifier.size(16.dp))
            val last = i == all.lastIndex
            Text(
                if (p.isEmpty()) rootName else p.substringAfterLast('/'),
                style = TitanType.body,
                color = if (last) c.text else c.accent,
                fontWeight = if (last) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !last) { onOpen(p) }.padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}

/** Ob ein Ordnername für das NAS taugt (files.CleanPath: nichts Verstecktes, kein ..). */
fun validDir(dir: String): Boolean {
    val d = dir.trim()
    if (d.isEmpty() || d.startsWith("/")) return false
    return d.trim('/').split('/').all { it.isNotEmpty() && !it.startsWith(".") && it.length <= 255 && '\u0000' !in it }
}

/** Was „Speicher freigeben“ gerade zeigt (Entwurf 33). */
sealed interface FreeState {
    data object Checking : FreeState
    data object Nothing : FreeState
    data object Failed : FreeState
    data object Done : FreeState
    data class Ready(val count: Int, val bytes: Long, val more: Boolean) : FreeState
}
