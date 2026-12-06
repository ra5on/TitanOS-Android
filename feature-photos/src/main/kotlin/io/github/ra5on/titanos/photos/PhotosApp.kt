package io.github.ra5on.titanos.photos

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.DockBar
import io.github.ra5on.titanos.ui.components.DockItem
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.Note
import io.github.ra5on.titanos.ui.components.TextInput
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as DateStyle

private enum class AppTab { Library, Albums, Backup }

/**
 * „TitanOS Fotos“ (1.08): die Foto-App mit eigenem Symbol. Drei Reiter:
 * Fotos (alle Aufnahmen am Handy als Zeitleiste, zwei Finger ändern die
 * Spalten, lange drücken und ziehen wählt aus), Alben (Ordner, Favoriten,
 * Videos, Papierkorb, „Auf dem NAS“) und Sicherung (wie der Reiter „Fotos“
 * der TitanOS-App mit allen Einstellungen).
 */
@Composable
fun PhotosApp(
    model: PhotosModel?,
    library: PhotoLibrary,
    files: io.github.ra5on.titanos.files.FilesModel?,
    /** Ohne Kopplung: zur TitanOS-App, um ein NAS zu koppeln (die Galerie geht auch ohne). */
    onPair: () -> Unit = {},
) {
    val context = LocalContext.current
    DisposableEffect(library) {
        library.start()
        onDispose { library.stop() }
    }
    var tab by rememberSaveable { mutableStateOf(AppTab.Library) }
    var shelfKey by rememberSaveable { mutableStateOf<String?>(null) }
    var gallery by rememberSaveable { mutableStateOf(false) }
    var viewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var viewList by remember { mutableStateOf<List<Long>>(emptyList()) }
    var viewTrash by rememberSaveable { mutableStateOf(false) }
    var lastViewed by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(viewing) { if (viewing != null) lastViewed = viewing }
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        library.refresh()
        model?.accessChanged()
    }
    val allowAccess = {
        if (asked && MediaAccess.access(context) == Access.None) context.startActivity(appSettingsIntent(context.packageName))
        else ask.launch(MediaAccess.PERMISSIONS)
    }
    val tabs = listOf(
        DockItem(AppTab.Library.name, stringResource(R.string.lib_tab_photos), TitanIcons.photo),
        DockItem(AppTab.Albums.name, stringResource(R.string.lib_tab_albums), TitanIcons.album),
        DockItem(AppTab.Backup.name, stringResource(R.string.lib_tab_backup), TitanIcons.cloud),
    )
    val bar = @Composable {
        DockBar(tabs, tab.name, labels = true, onSelect = { k ->
            val next = AppTab.valueOf(k)
            // Ein zweites Tippen auf den gewählten Reiter führt an seinen Anfang.
            if (next == tab) { shelfKey = null; gallery = false }
            tab = next
        })
    }
    val open: (List<LibItem>, Long, Boolean) -> Unit = { list, id, trash ->
        viewList = list.map { it.id }
        viewTrash = trash
        viewing = id
    }
    val still = io.github.ra5on.titanos.ui.components.reduceMotion()
    Box(Modifier.fillMaxSize().background(Titan.colors.bg)) {
        when (tab) {
            AppTab.Library -> LibraryPage(library, allowAccess, bar) { list, id -> open(list, id, false) }
            AppTab.Albums -> {
                val shelf = shelfKey?.let(Shelf::of)
                when {
                    gallery && model != null -> {
                        BackHandler { gallery = false }
                        GalleryRoute(model, files) { gallery = false }
                    }
                    shelf != null -> {
                        BackHandler { shelfKey = null }
                        ShelfPage(library, shelf, bar, onBack = { shelfKey = null }) { list, id -> open(list, id, shelf == Shelf.Trash) }
                    }
                    else -> AlbumsPage(library, model?.settings?.hasTarget == true, bar, onShelf = { shelfKey = it.key() }, onGallery = { gallery = true })
                }
            }
            AppTab.Backup -> if (model != null) PhotosTab(model, bar, files) else NotPairedPage(bar, onPair)
        }
        // Die Fotoansicht wächst aus dem Raster heraus und schrumpft beim Schließen zurück.
        AnimatedVisibility(
            viewing != null,
            enter = if (still) fadeIn(tween(0)) else fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 500f), initialScale = 0.88f),
            exit = if (still) fadeOut(tween(0)) else fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.92f),
        ) {
            val list = (if (viewTrash) library.trash else library.items).associateBy { it.id }
            val ids = viewList.ifEmpty { library.items.map { it.id } }
            val tiles = ids.mapNotNull { list[it] }.map { it.tile(library.saved) }
            // Beim Schließen blendet die zuletzt offene Aufnahme aus (nicht die erste der Liste).
            val id = viewing ?: lastViewed
            val start = tiles.indexOfFirst { it.id == id }.coerceAtLeast(0)
            LaunchedEffect(tiles.isEmpty()) { if (tiles.isEmpty()) viewing = null }
            if (tiles.isNotEmpty()) {
                MediaViewer(library::item, tiles, start, onClose = { viewing = null }, thumb = { t, m -> LibThumb(library.item(t.id), m) }, library = library, inTrash = viewTrash)
            }
        }
    }
}

/** Sicherung ohne Kopplung: kurz erklären und zur TitanOS-App. */
@Composable
private fun NotPairedPage(bar: @Composable () -> Unit, onPair: () -> Unit) {
    val c = Titan.colors
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.statusBarsPadding()) { TopBar(stringResource(R.string.lib_tab_backup)) }
        Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
            Note(stringResource(R.string.lib_not_paired))
            TitanButton(stringResource(R.string.lib_pair), onPair, Modifier.fillMaxWidth().padding(top = 12.dp), ButtonKind.Primary)
        }
        bar()
    }
}

internal fun LibItem.tile(saved: Set<Long>) = Tile(id, media.kind, id in saved, media.taken)

/** Vorschaubild einer Aufnahme in der Größe der Kachel (Plattencache führt Android). */
@Composable
fun LibThumb(item: MediaItem?, modifier: Modifier) {
    val context = LocalContext.current
    BoxWithConstraints(modifier) {
        val edge = maxOf(
            constraints.maxWidth.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: 0,
            constraints.maxHeight.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: 0,
        )
        val size = io.github.ra5on.titanos.files.ThumbSizes.local(if (edge > 0) edge else 240)
        val key = "${item?.id}@$size"
        val bitmap by produceState(thumbs.get(key), key) {
            if (value == null && item != null) {
                value = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.loadThumbnail(item.uri, Size(size, size), null) }.getOrNull()?.also { thumbs.put(key, it) }
                }
            }
        }
        val b: Bitmap? = bitmap
        // Weich einblenden, sobald das Bild da ist (nicht bei Bildern aus dem Cache).
        val alpha by animateFloatAsState(if (b != null) 1f else 0f, tween(if (thumbs.get(key) != null) 0 else 160), label = "thumb")
        Box(Modifier.matchParentSize().background(Titan.colors.chip))
        if (b != null) Image(b.asImageBitmap(), null, Modifier.matchParentSize().graphicsLayer { this.alpha = alpha }, contentScale = ContentScale.Crop)
    }
}

/** Monatsnamen der eingestellten Sprache für die Suche („März“). */
@Composable
private fun monthNames(): List<String> {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return remember(locale) { java.time.Month.entries.map { it.getDisplayName(DateStyle.FULL_STANDALONE, locale) } }
}

@Composable
private fun LibraryPage(library: PhotoLibrary, onAllow: () -> Unit, bar: @Composable () -> Unit, onOpen: (List<LibItem>, Long) -> Unit) {
    val c = Titan.colors
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val months = monthNames()
    val shown = remember(library.items, query, months) { searchLibrary(library.items, query, months) }
    val today = LocalDate.now()
    val back = remember(library.items) { memories(library.items, today) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.statusBarsPadding()) {
            if (selected.isNotEmpty()) {
                SelectionBar(library, selected.toSet(), trash = false, onDone = { selected = emptyList() })
            } else {
                TopBar(stringResource(R.string.lib_title), actions = {
                    IconButton(TitanIcons.search, stringResource(R.string.lib_search), { searching = !searching; if (!searching) query = "" })
                })
            }
        }
        if (searching && selected.isEmpty()) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            TextInput(
                query, { query = it }, stringResource(R.string.lib_search),
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
                leading = TitanIcons.search, placeholder = stringResource(R.string.lib_search_hint),
            )
            // Beim Öffnen gleich tippen können.
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                MediaAccess.access(LocalContext.current) == Access.None -> Column(Modifier.padding(16.dp)) {
                    Note(stringResource(R.string.lib_no_access))
                    TitanButton(stringResource(R.string.lib_allow), onAllow, Modifier.fillMaxWidth().padding(top = 12.dp), ButtonKind.Primary)
                }
                library.loading -> Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = c.muted, modifier = Modifier.padding(16.dp))
                library.items.isEmpty() -> Text(stringResource(R.string.lib_empty), style = TitanType.body, color = c.muted, modifier = Modifier.padding(16.dp))
                shown.isEmpty() -> Text(stringResource(R.string.lib_search_none), style = TitanType.body, color = c.muted, modifier = Modifier.padding(16.dp))
                else -> MediaGrid(
                    shown, library.saved, library.columns, library::changeColumns,
                    selected.toSet(), { selected = it.toList() }, { id -> onOpen(shown, id) },
                    top = {
                        if (back.isNotEmpty() && query.isBlank()) {
                            item(key = "memories", span = { GridItemSpan(maxLineSpan) }, contentType = "memories") {
                                Memories(back) { list, id -> onOpen(list, id) }
                            }
                        }
                    },
                )
            }
        }
        if (selected.isEmpty()) bar()
    }
    BackHandler(selected.isNotEmpty()) { selected = emptyList() }
    // Zurück schließt erst die Suche, nicht die App.
    BackHandler(searching && selected.isEmpty()) { searching = false; query = "" }
}

/** „Heute vor 3 Jahren“: je Jahr eine Reihe zum Wischen. */
@Composable
private fun Memories(groups: List<Pair<Int, List<LibItem>>>, onOpen: (List<LibItem>, Long) -> Unit) {
    val c = Titan.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        for ((years, list) in groups.take(3)) {
            Text(
                pluralStringResource(R.plurals.lib_memories, years, years),
                style = TitanType.title, color = c.text,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp).semantics { heading() },
            )
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list.size, key = { list[it].id }) { i ->
                    val li = list[i]
                    val label = stringResource(R.string.photos_view_open)
                    Box(
                        Modifier.size(132.dp, 176.dp).clip(RoundedCornerShape(14.dp))
                            .clickable(onClickLabel = label, role = Role.Image) { onOpen(list, li.id) },
                    ) {
                        LibThumb(li.item, Modifier.fillMaxSize())
                        if (li.media.kind == Kind.Video) {
                            Icon(TitanIcons.play, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(28.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Kopfzeile bei Auswahl: Anzahl, Teilen, Favorit, aufs NAS, Papierkorb (bzw. Wiederherstellen/Löschen). */
@Composable
private fun SelectionBar(library: PhotoLibrary, selected: Set<Long>, trash: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            library.refresh()
            onDone()
        }
    }
    fun launch(s: android.content.IntentSender?) { s?.let { ask.launch(IntentSenderRequest.Builder(it).build()) } }
    val items = selected.mapNotNull { library.item(it) }
    TopBar(
        pluralStringResource(R.plurals.lib_selected, selected.size, selected.size),
        onBack = onDone,
        backLabel = stringResource(R.string.lib_select_end),
        actions = {
            if (trash) {
                IconButton(TitanIcons.restart, stringResource(R.string.lib_restore), { launch(library.trashRequest(selected, false)) })
                IconButton(TitanIcons.trash, stringResource(R.string.lib_delete_forever), { launch(library.deleteRequest(selected)) })
            } else {
                IconButton(TitanIcons.share, stringResource(R.string.photos_view_share), { shareItems(context, items) })
                val allFav = selected.all { library.lib(it)?.favorite == true }
                IconButton(if (allFav) TitanIcons.heartFill else TitanIcons.heart, stringResource(if (allFav) R.string.lib_unfavorite else R.string.lib_favorite), {
                    launch(library.favoriteRequest(selected, !allFav))
                })
                IconButton(TitanIcons.upload, stringResource(R.string.lib_to_nas), {
                    toNas(context, items)
                    onDone()
                })
                IconButton(TitanIcons.trash, stringResource(R.string.lib_trash), { launch(library.trashRequest(selected, true)) })
            }
        },
    )
}

/** „Aufs NAS“: die gewählten Aufnahmen an „Auf TitanOS speichern“ (dort Freigabe und Ordner wählen). */
private fun toNas(context: android.content.Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setClassName(context.packageName, "io.github.ra5on.titanos.ShareActivity")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri }))
        .setType("*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(send) }
}

/**
 * Raster der Aufnahmen mit Tagen als Überschrift (1.08). Zwei Finger
 * auseinander/zusammen: weniger/mehr Spalten, die Kacheln gleiten an ihren
 * neuen Platz. Lange drücken wählt aus, weiter ziehen wählt einen Bereich,
 * am Rand scrollt es mit. In der Auswahl schaltet Tippen um.
 */
@Composable
private fun MediaGrid(
    items: List<LibItem>,
    saved: Set<Long>,
    columns: Int,
    onColumns: (Int) -> Unit,
    selected: Set<Long>,
    onSelected: (Set<Long>) -> Unit,
    onOpen: (Long) -> Unit,
    top: LazyGridScope.() -> Unit = {},
    badges: Boolean = true,
) {
    val c = Titan.colors
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val zone = ZoneId.systemDefault()
    val groups = remember(items) { items.groupBy { it.media.taken.atZone(zone).toLocalDate() } }
    val ids = remember(items) { items.map { it.id } }
    val index = remember(items) { ids.withIndex().associate { it.value to it.index } }
    val sel by rememberUpdatedState(selected)
    val pick by rememberUpdatedState(onSelected)
    val openNow by rememberUpdatedState(onOpen)
    val cols by rememberUpdatedState(columns)
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val today = LocalDate.now(zone)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun hit(pos: androidx.compose.ui.geometry.Offset): Long? = state.layoutInfo.visibleItemsInfo.firstOrNull { info ->
        pos.x >= info.offset.x && pos.x < info.offset.x + info.size.width && pos.y >= info.offset.y && pos.y < info.offset.y + info.size.height
    }?.key as? Long
    LazyVerticalGrid(
        androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns),
        state = state,
        modifier = Modifier.fillMaxSize()
            // Zwei Finger: Spalten ändern; ein Finger bleibt beim Scrollen.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zoom = 1f
                    var changed = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break
                        if (pressed >= 2) {
                            zoom *= event.calculateZoom()
                            event.changes.forEach { it.consume() }
                            if (!changed) {
                                val next = columnsAfterZoom(cols, zoom)
                                if (next != cols) {
                                    onColumns(next)
                                    changed = true
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(items) {
                detectTapGestures(
                    onTap = { pos ->
                        val id = hit(pos) ?: return@detectTapGestures
                        if (sel.isNotEmpty()) pick(if (id in sel) sel - id else sel + id) else openNow(id)
                    },
                )
            }
            // Lange drücken wählt aus; ohne loszulassen weiterziehen wählt einen Bereich. Vor dem Scrollen
            // des Rasters (Initial), sonst nähme das Raster die Bewegung.
            .pointerInput(items) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = e.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                            if (!ch.pressed || e.changes.count { it.pressed } > 1) return@withTimeoutOrNull true
                            if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull true
                        }
                        @Suppress("UNREACHABLE_CODE")
                        true
                    }
                    if (early != null) return@awaitEachGesture
                    val id = hit(down.position) ?: return@awaitEachGesture
                    val from = index[id] ?: return@awaitEachGesture
                    val base = sel - id
                    pick(sel + id)
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                        ch.consume()
                        if (!ch.pressed) break
                        val to = hit(ch.position)?.let { index[it] }
                        if (to != null) pick(base + rangeIds(ids, from, to))
                        // Am oberen/unteren Rand mitscrollen.
                        val y = ch.position.y
                        val h = size.height
                        if (y < edge) scope.launch { state.scrollBy(-(edge - y) / 3f) }
                        else if (y > h - edge) scope.launch { state.scrollBy((y - (h - edge)) / 3f) }
                    }
                }
            },
        contentPadding = PaddingValues(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        top()
        for ((day, list) in groups) {
            item(key = "d$day", span = { GridItemSpan(maxLineSpan) }, contentType = "day") {
                val title = when (day) {
                    today -> stringResource(R.string.photos_today)
                    today.minusDays(1) -> stringResource(R.string.photos_yesterday)
                    else -> Format.longDate(list.first().media.taken)
                }
                val dayIds = list.map { it.id }
                val all = selected.isNotEmpty() && dayIds.all { it in selected }
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = TitanType.section, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
                    if (selected.isNotEmpty()) {
                        IconButton(if (all) TitanIcons.check else TitanIcons.select, stringResource(if (all) R.string.lib_day_unselect else R.string.lib_day_select, title), {
                            onSelected(if (all) selected - dayIds.toSet() else selected + dayIds)
                        })
                    }
                }
            }
            items(list, key = { it.id }, contentType = { "media" }) { li ->
                MediaTile(li, li.id in saved, li.id in selected, selected.isNotEmpty(), badges, Modifier.animateItem(), onOpen = { onOpen(li.id) }, onToggle = {
                    onSelected(if (li.id in selected) selected - li.id else selected + li.id)
                })
            }
        }
    }
}

@Composable
private fun MediaTile(li: LibItem, saved: Boolean, chosen: Boolean, selecting: Boolean, badges: Boolean, modifier: Modifier, onOpen: () -> Unit, onToggle: () -> Unit) {
    val c = Titan.colors
    val shrink by animateFloatAsState(if (chosen) 0.86f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "chosen")
    val openLabel = stringResource(R.string.photos_view_open)
    val selectLabel = stringResource(R.string.lib_select)
    val desc = listOfNotNull(
        stringResource(if (li.media.kind == Kind.Video) R.string.gallery_video else R.string.gallery_photo, li.media.name),
        Format.longDate(li.media.taken),
        if (li.favorite) stringResource(R.string.lib_favorite_state) else null,
    ).joinToString(", ")
    val state = stringResource(if (saved) R.string.photos_saved_badge else R.string.photos_waiting_badge)
    Box(
        modifier.aspectRatio(1f)
            .semantics(mergeDescendants = true) {
                contentDescription = desc
                stateDescription = state
                role = Role.Image
                if (selecting) selected = chosen
                onClick(if (selecting) selectLabel else openLabel) { if (selecting) onToggle() else onOpen(); true }
                customActions = listOf(CustomAccessibilityAction(selectLabel) { onToggle(); true })
            },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = shrink; scaleY = shrink }.clip(RoundedCornerShape(if (chosen) 10.dp else 2.dp))) {
            LibThumb(li.item, Modifier.fillMaxSize())
            if (li.media.kind == Kind.Video) {
                Icon(TitanIcons.play, null, tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(16.dp))
            }
            if (li.favorite) {
                Icon(TitanIcons.heartFill, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomStart).padding(5.dp).size(15.dp))
            }
            if (badges && !selecting) {
                Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = .5f)), contentAlignment = Alignment.Center) {
                    Icon(if (saved) TitanIcons.check else TitanIcons.cloud, null, tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
        if (selecting) {
            Box(
                Modifier.align(Alignment.TopStart).padding(6.dp).size(24.dp).clip(CircleShape)
                    .background(if (chosen) c.accent else Color.Black.copy(alpha = .3f)).border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (chosen) Icon(TitanIcons.check, null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }
    }
}

/** Alben: Favoriten, Videos, Papierkorb, „Auf dem NAS“ und die Ordner am Handy. */
@Composable
private fun AlbumsPage(library: PhotoLibrary, hasNas: Boolean, bar: @Composable () -> Unit, onShelf: (Shelf) -> Unit, onGallery: () -> Unit) {
    val albums = remember(library.items) { albumsOf(library.items) }
    val favorites = library.items.filter { it.favorite }
    val videos = library.items.filter { it.media.kind == Kind.Video }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.statusBarsPadding()) { TopBar(stringResource(R.string.lib_tab_albums)) }
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "fav") { AlbumCard(stringResource(R.string.lib_favorites), favorites.size, favorites.maxByOrNull { it.media.taken }?.item, TitanIcons.heart) { onShelf(Shelf.Favorites) } }
            item(key = "videos") { AlbumCard(stringResource(R.string.photos_kind_videos), videos.size, videos.maxByOrNull { it.media.taken }?.item, TitanIcons.video) { onShelf(Shelf.Videos) } }
            if (hasNas) item(key = "nas") { AlbumCard(stringResource(R.string.gallery_title), null, null, TitanIcons.cloud, onGallery) }
            item(key = "trash") { AlbumCard(stringResource(R.string.lib_trash_title), library.trash.size, library.trash.firstOrNull()?.item, TitanIcons.trash) { onShelf(Shelf.Trash) } }
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.lib_on_phone), style = TitanType.title, color = Titan.colors.text, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            }
            items(albums, key = { "a" + it.path }) { a ->
                AlbumCard(a.name, a.count, library.item(a.cover), null) { onShelf(Shelf.Folder(a.path, a.name)) }
            }
        }
        bar()
    }
}

@Composable
private fun AlbumCard(name: String, count: Int?, cover: MediaItem?, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val c = Titan.colors
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(c.chip), contentAlignment = Alignment.Center) {
            if (cover != null) LibThumb(cover, Modifier.fillMaxSize())
            if (icon != null) {
                Box(
                    Modifier.align(if (cover != null) Alignment.BottomStart else Alignment.Center).padding(8.dp).size(if (cover != null) 32.dp else 48.dp)
                        .clip(CircleShape).background(if (cover != null) Color.Black.copy(alpha = .5f) else c.accent.copy(alpha = .18f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = if (cover != null) Color.White else c.accent, modifier = Modifier.size(if (cover != null) 18.dp else 26.dp)) }
            }
        }
        Text(name, style = TitanType.rowTitle, color = c.text, modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp))
        if (count != null) {
            Text(pluralStringResource(R.plurals.lib_count, count, count(count)), style = TitanType.small, color = c.muted, modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
        }
    }
}

/** Ein Album, die Favoriten, die Videos oder der Papierkorb als Raster. */
@Composable
private fun ShelfPage(library: PhotoLibrary, shelf: Shelf, bar: @Composable () -> Unit, onBack: () -> Unit, onOpen: (List<LibItem>, Long) -> Unit) {
    val c = Titan.colors
    var selected by rememberSaveable(shelf.key()) { mutableStateOf(emptyList<Long>()) }
    val list = remember(library.items, library.trash, shelf) { shelfItems(library.items, library.trash, shelf) }
    val trash = shelf == Shelf.Trash
    val title = when (shelf) {
        Shelf.All -> stringResource(R.string.lib_title)
        Shelf.Favorites -> stringResource(R.string.lib_favorites)
        Shelf.Videos -> stringResource(R.string.photos_kind_videos)
        Shelf.Trash -> stringResource(R.string.lib_trash_title)
        is Shelf.Folder -> shelf.name
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.statusBarsPadding()) {
            if (selected.isNotEmpty()) SelectionBar(library, selected.toSet(), trash, onDone = { selected = emptyList() })
            else TopBar(title, onBack = onBack, backLabel = stringResource(UiR.string.ui_back))
        }
        if (trash) Note(stringResource(R.string.lib_trash_note), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isEmpty()) {
                Text(stringResource(if (trash) R.string.lib_trash_empty else R.string.lib_empty), style = TitanType.body, color = c.muted, modifier = Modifier.padding(16.dp))
            } else {
                MediaGrid(list, library.saved, library.columns, library::changeColumns, selected.toSet(), { selected = it.toList() }, { id -> onOpen(list, id) }, badges = !trash)
            }
        }
        if (selected.isEmpty()) bar()
    }
    BackHandler(selected.isNotEmpty()) { selected = emptyList() }
}
