package io.github.ra5on.titanos.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import io.github.ra5on.titanos.ui.rememberWidestWord
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun rememberGridState(): GridState = remember { GridState() }

/** Kleines Wackeln im Bearbeiten (nur ohne „Animationen entfernen“). */
@Composable
internal fun wiggleAngle(on: Boolean, seed: Int): Float {
    if (!on) return 0f
    val t = rememberInfiniteTransition(label = "wiggle")
    val a by t.animateFloat(-1.4f, 1.4f, infiniteRepeatable(tween(120 + abs(seed % 5) * 14, easing = LinearEasing), RepeatMode.Reverse), label = "angle")
    return a
}

/** Ohne Wackeln: gestrichelter Rahmen wie im Web (Bewegung reduzieren). */
internal fun Modifier.dashed(on: Boolean, color: androidx.compose.ui.graphics.Color): Modifier =
    if (!on) this else drawBehind {
        drawRoundRect(color, cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))))
    }

/**
 * Gleitet zur neuen Stelle, wenn ein Eintrag den Platz wechselt (Nachbarn
 * rücken beim Ziehen, Ablegen). Ohne Bewegung ([animate] aus) springt es.
 */
internal fun Modifier.glide(animate: Boolean, grid: GridState): Modifier = composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<IntOffset?>(null) }
    val anim = remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced { c ->
            val root = grid.root
            val now = (if (root != null && root.isAttached) root.localPositionOf(c, Offset.Zero) else c.positionInRoot()).round()
            val a = anim.value
            if (!animate) {
                anim.value = null
            } else if (a == null) {
                anim.value = Animatable(now, IntOffset.VectorConverter)
            } else if (a.targetValue != now) {
                scope.launch { a.animateTo(now, spring(stiffness = Spring.StiffnessMediumLow)) }
            }
            target = now
        }
        .offset {
            val a = anim.value
            val t = target
            if (a == null || t == null) IntOffset.Zero else a.value - t
        }
}

private fun LayoutCoordinates.positionInRoot(): Offset {
    var c: LayoutCoordinates = this
    while (true) c = c.parentLayoutCoordinates ?: break
    return c.localPositionOf(this, Offset.Zero)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PageContent(
    page: List<String?>,
    index: Int,
    rows: Int,
    flowColumns: Int = 0,
    iconSize: Int = 60,
    prefs: PhonePrefs,
    folders: List<PhoneFolder>,
    byKey: Map<String, Program>,
    state: HomeState,
    photos: String?,
    editing: Boolean,
    wiggle: Boolean,
    grid: GridState,
    onLongPress: () -> Unit,
    onOpen: (String) -> Unit,
    onWidget: (String) -> Unit,
    onPhotos: (() -> Unit)?,
    onSheet: (String) -> Unit,
    onChange: (PhonePrefs) -> Unit,
    draft: PhonePrefs?,
    pageCount: Int,
    pager: PagerState,
    scope: CoroutineScope,
) {
    val folderById = folders.associateBy { it.id }
    val labelOf: @Composable (String) -> String = { key ->
        when {
            key.startsWith("folder:") -> folderById[key.removePrefix("folder:")]?.name.orEmpty()
            key.startsWith("widget:") -> prefs.widgets.firstOrNull { "widget:" + it.id == key }?.let { stringResource(widgetTitleRes(it.kind)) }.orEmpty()
            else -> byKey[key]?.let { programLabel(it) }.orEmpty()
        }
    }
    val keys = page.filterNotNull()
    // Ein weiches Trennzeichen („System\u00ADsteuerung“) ist eine erlaubte Trennstelle: dort zählt jedes Teilstück als Wort.
    val labels = keys.filter { !it.startsWith("widget:") }.flatMap { io.github.ra5on.titanos.ui.hyphenPieces(labelOf(it)) }
    val widest = rememberWidestWord(labels, TitanType.appLabel)
    val density = LocalDensity.current
    val entry: @Composable (String, Modifier) -> Unit = { key, m ->
        val w = prefs.widgets.firstOrNull { "widget:" + it.id == key }
        if (w != null) {
            HomeEntry(key, index, labelOf(key), editing, wiggle, grid, onSheet, onChange, draft, pager, scope, pageCount, rows, m, onOpen = { onWidget(w.kind) }, onLongPress = onLongPress) {
                WidgetView(w, state, photos, onPhotos, editing, onResize = { size -> draft?.let { onChange(resizeWidget(it, w.id, size)) } })
            }
        } else {
            val label = labelOf(key)
            HomeEntry(key, index, label, editing, wiggle, grid, onSheet, onChange, draft, pager, scope, pageCount, rows, m, onOpen = { onOpen(key) }, onLongPress = onLongPress) {
                IconView(key, label, byKey, folderById, wide = false, size = iconSize)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().longPressFree(!editing, onLongPress)) {
        val gap = 6.dp
        val inner = maxWidth - 32.dp
        val columns = if (flowColumns > 0) flowColumns else if (editing) PHONE_COLUMNS else programColumns(with(density) { inner.toPx() }, with(density) { gap.toPx() }, widest.toFloat(), PHONE_COLUMNS)
        // 1.04 (§148 A1): Die Seite scrollt nie; nur im Bearbeiten (Platz für eine neue Zeile, Querformat) darf sie.
        // Im Bearbeiten steht das Raster mit vier Spalten wie hochkant, im Querformat mittig.
        Column(
            Modifier.fillMaxSize()
                .then(if (editing) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .then(if (editing && maxWidth > 600.dp) Modifier.padding(horizontal = (maxWidth - 520.dp) / 2) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = if (editing) 10.dp else 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (columns == 1) 6.dp else 18.dp),
        ) {
            if (flowColumns >= PHONE_COLUMNS) {
                // Querformat und Tablet: Raster mit mehr Spalten, Widgets neben den Programmen.
                FlowGridView(flowGrid(keys, prefs, flowColumns, rows).firstOrNull().orEmpty(), flowColumns, rows, gap, iconSize, entry)
            } else if (flowColumns == 0 && columns == PHONE_COLUMNS) {
                FreeGrid(page, index, rows, prefs, editing, wiggle, grid, gap, entry)
            } else {
                // Große Schrift oder breites Fenster: der Reihe nach, ohne Lücken (die Plätze bleiben gespeichert).
                for (row in gridRows(keys, prefs, columns)) {
                    when (row) {
                        is GridRow.Widgets -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (key in row.keys) entry(key, Modifier.weight(1f))
                            if (row.keys.size == 1 && columns >= 3 && cellsOf(row.keys[0], prefs) == 4) Spacer(Modifier.weight(1f))
                        }
                        is GridRow.Icons -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (key in row.keys) {
                                if (columns == 1 && !key.startsWith("widget:")) {
                                    val label = labelOf(key)
                                    HomeEntry(key, index, label, editing, wiggle, grid, onSheet, onChange, draft, pager, scope, pageCount, rows, Modifier.weight(1f), onOpen = { onOpen(key) }, onLongPress = onLongPress) {
                                        IconView(key, label, byKey, folderById, wide = true)
                                    }
                                } else {
                                    entry(key, Modifier.weight(1f))
                                }
                            }
                            repeat(columns - row.keys.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            // Im Bearbeiten: freie Fläche unten zum Ablegen. Sonst startet langes Drücken auf jede freie Stelle
            // das Bearbeiten (longPressFree der ganzen Seite), ohne dass die Seite dafür höher wird.
            if (editing) Spacer(Modifier.fillMaxWidth().height(48.dp))
        }
    }
}

/**
 * Raster mit freien Plätzen (1.02): vier Spalten, [rows] Zeilen (im
 * Bearbeiten so viele, wie belegt sind, und eine leere dazu). Leere Zellen
 * bleiben leer. Beim Ziehen zeigt ein Platzhalter die Zielzelle; ist sie
 * belegt, rücken die Nachbarn sichtbar weiter, so wie sie beim Loslassen
 * stünden. Zeilen wachsen mit ihrem Inhalt (200 % Schrift, Widgets).
 */
@Composable
private fun FreeGrid(
    page: List<String?>,
    index: Int,
    rows: Int,
    prefs: PhonePrefs,
    editing: Boolean,
    wiggle: Boolean,
    grid: GridState,
    gap: Dp,
    entry: @Composable (String, Modifier) -> Unit,
) {
    val c = Titan.colors
    val dragKey = grid.dragKey
    val target = grid.target?.takeIf { it.first == index && dragKey != null && grid.hover == null && grid.dockSlot == null }
    // Was beim Loslassen gälte: die Nachbarn stehen schon dort (der gezogene Eintrag als Platzhalter).
    val preview = remember(page, prefs, target, dragKey) {
        val d = grid.draft
        if (target != null && d != null && dragKey != null) fitDraft(placeAt(d, dragKey, index, target.second), rows).pages.getOrNull(index) else null
    }
    // Im Bearbeiten genau die Zeilen der Startseite (nur ein zu hohes Widget macht mehr), damit nach „Fertig“ nichts springt.
    val shownRows = if (editing) maxOf(rows, rowsUsed(preview ?: page, prefs)) else rows
    val (placed, _) = remember(preview ?: page, prefs, shownRows) { arrange(preview ?: page, prefs, if (editing) shownRows else maxOf(shownRows, rowsNeeded(page, prefs))) }
    val geo = remember(index) { PageGeometry() }.also { grid.geometry[index] = it }
    val density = LocalDensity.current
    val minRow = with(density) { (60.dp + 7.dp + TitanType.appLabel.lineHeight.toDp() * 2).roundToPx() }
    val gapPx = with(density) { gap.roundToPx() }
    val rowGap = with(density) { 18.dp.roundToPx() }
    Layout(
        modifier = Modifier.fillMaxWidth().onGloballyPositioned { geo.coords = it },
        content = {
            for (p in placed) {
                // Je Schlüssel: der gezogene Eintrag wandert mit, ohne dass sein Ziehen abbricht.
                androidx.compose.runtime.key(p.key) {
                    Box(Modifier.glide(wiggle && editing, grid)) {
                        entry(p.key, Modifier.fillMaxWidth())
                        if (p.key == dragKey) {
                            // Platzhalter: wo der gezogene Eintrag landet (Rahmen, darin sein blasses Bild).
                            val shape = RoundedCornerShape(14.dp)
                            Box(Modifier.matchParentSize().clip(shape).background(c.accent.copy(alpha = .14f)).border(2.dp, c.accent, shape))
                        }
                    }
                }
            }
            // Leere Zellen im Bearbeiten: ein feiner Rahmen zeigt, wohin man setzen kann.
            if (editing) {
                for (cell in emptyCells(placed, shownRows)) {
                    Box(Modifier.fillMaxWidth().height(with(density) { minRow.toDp() }).dashed(true, c.border))
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val colW = ((width - gapPx * (PHONE_COLUMNS - 1)) / PHONE_COLUMNS).coerceAtLeast(1)
        val empties = if (editing) emptyCells(placed, shownRows) else emptyList()
        val items = measurables.take(placed.size).mapIndexed { i, m ->
            val p = placed[i]
            m.measure(Constraints.fixedWidth(colW * p.w + gapPx * (p.w - 1)))
        }
        val emptyItems = measurables.drop(placed.size).map { it.measure(Constraints.fixedWidth(colW)) }
        val count = maxOf(shownRows, placed.maxOfOrNull { it.row + it.h } ?: 0)
        // Zeilen, die ganz unter Widgets liegen, sind so hoch wie die Widgets (keine Lücke darunter); sonst mindestens eine Symbolzeile.
        val covered = IntArray(count)
        for (p in placed) if (p.h > 1) for (r in p.row until p.row + p.h) covered[r] += p.w
        val heights = IntArray(count) { r -> if (!editing && covered[r] >= PHONE_COLUMNS) 0 else minRow }
        placed.forEachIndexed { i, p -> if (p.h == 1) heights[p.row] = maxOf(heights[p.row], items[i].height) }
        // Ein Widget über zwei Zeilen: wächst es darüber hinaus, wird die zweite Zeile höher.
        placed.forEachIndexed { i, p ->
            if (p.h > 1) {
                val span = (p.row until p.row + p.h).sumOf { heights[it] } + rowGap * (p.h - 1)
                if (items[i].height > span) heights[p.row + p.h - 1] += items[i].height - span
            }
        }
        val tops = IntArray(count)
        for (r in 1 until count) tops[r] = tops[r - 1] + heights[r - 1] + rowGap
        geo.colWidth = colW.toFloat()
        geo.gap = gapPx.toFloat()
        geo.iconCenter = 30.dp.toPx()
        geo.rowTops = FloatArray(count) { tops[it].toFloat() }
        geo.rowHeights = FloatArray(count) { heights[it].toFloat() }
        val total = if (count == 0) 0 else tops[count - 1] + heights[count - 1]
        layout(width, total) {
            empties.forEachIndexed { i, cell -> emptyItems.getOrNull(i)?.place(cell % PHONE_COLUMNS * (colW + gapPx), tops[cell / PHONE_COLUMNS]) }
            placed.forEachIndexed { i, p -> items[i].place(p.col * (colW + gapPx), tops[p.row]) }
        }
    }
}

/**
 * Das Raster zum Durchfließen (1.04, Querformat und Tablet): [columns] gleich
 * breite Spalten, jede Zeile so hoch wie ihr höchster einzeiliger Eintrag
 * (mindestens eine Symbolzeile), ein Widget über zwei Zeilen so hoch wie
 * beide zusammen. Kein Ziehen: Bearbeitet wird im Raster wie hochkant.
 */
@Composable
private fun FlowGridView(cells: List<FlowCell>, columns: Int, rows: Int, gap: Dp, iconSize: Int, entry: @Composable (String, Modifier) -> Unit) {
    val density = LocalDensity.current
    val minRow = with(density) { (iconSize.dp + 5.dp + TitanType.appLabel.lineHeight.toDp() * 2).roundToPx() }
    val gapPx = with(density) { gap.roundToPx() }
    val rowGap = with(density) { 18.dp.roundToPx() }
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = { for (c in cells) androidx.compose.runtime.key(c.key) { Box { entry(c.key, Modifier.fillMaxWidth()) } } },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val colW = ((width - gapPx * (columns - 1)) / columns).coerceAtLeast(1)
        val used = maxOf(1, cells.maxOfOrNull { it.row + it.h } ?: 1)
        val heights = IntArray(used) { minRow }
        val items = measurables.mapIndexed { i, m -> m.measure(Constraints.fixedWidth(colW * cells[i].w + gapPx * (cells[i].w - 1))) }
        cells.forEachIndexed { i, c -> if (c.h == 1) heights[c.row] = maxOf(heights[c.row], items[i].height) }
        // Mehrzeilige Kacheln: ist eine höher als ihre Zeilen zusammen, wächst ihre letzte Zeile.
        cells.forEachIndexed { i, c ->
            if (c.h > 1) {
                val span = (c.row until c.row + c.h).sumOf { heights[it] } + rowGap * (c.h - 1)
                if (items[i].height > span) heights[c.row + c.h - 1] += items[i].height - span
            }
        }
        val tops = IntArray(used)
        for (r in 1 until used) tops[r] = tops[r - 1] + heights[r - 1] + rowGap
        val total = tops[used - 1] + heights[used - 1]
        layout(width, total) {
            cells.forEachIndexed { i, c -> items[i].place(c.col * (colW + gapPx), tops[c.row]) }
        }
    }
}

/** Zeilen, die belegt sind. */
private fun rowsUsed(page: List<String?>, prefs: PhonePrefs): Int {
    var rows = 0
    page.forEachIndexed { i, k -> if (k != null) rows = maxOf(rows, i / PHONE_COLUMNS + spanOf(k, prefs).second) }
    return rows
}

/** Leere Zellen der ersten [rows] Zeilen. */
private fun emptyCells(placed: List<Placed>, rows: Int): List<Int> {
    val taken = HashSet<Int>()
    for (p in placed) for (r in p.row until p.row + p.h) for (c in p.col until p.col + p.w) taken += r * PHONE_COLUMNS + c
    return (0 until rows * PHONE_COLUMNS).filter { it !in taken }
}

/** Symbol eines Programms oder Ordners mit Namen darunter (bei sehr großer Schrift daneben). */
@Composable
private fun IconView(key: String, label: String, byKey: Map<String, Program>, folders: Map<String, PhoneFolder>, wide: Boolean, size: Int = 60) {
    val c = Titan.colors
    val icon: @Composable (Int) -> Unit = { size ->
        if (key.startsWith("folder:")) {
            FolderIcon(folders[key.removePrefix("folder:")], byKey, size)
        } else {
            byKey[key]?.let { ProgramIcon(it, size.dp) }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            icon(48)
            io.github.ra5on.titanos.ui.HyphenText(label, TitanType.appLabel, c.text, Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (size < 60) 5.dp else 7.dp)) {
            icon(size)
            io.github.ra5on.titanos.ui.HyphenText(label, TitanType.appLabel, c.text, textAlign = TextAlign.Center)
        }
    }
}

/** Ordner: bis zu vier kleine Symbole auf einer Glasfläche. */
@Composable
internal fun FolderIcon(folder: PhoneFolder?, byKey: Map<String, Program>, size: Int) {
    val c = Titan.colors
    val shape = RoundedCornerShape(percent = 23)
    Box(Modifier.size(size.dp).clip(shape).background(c.surface.copy(alpha = .78f)).border(1.dp, c.border, shape).padding((size * .12f).dp), contentAlignment = Alignment.Center) {
        val apps = folder?.apps.orEmpty().mapNotNull { byKey[it] }.take(4)
        val mini = (size * .34f).toInt()
        Column(verticalArrangement = Arrangement.spacedBy((size * .06f).dp)) {
            for (row in apps.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy((size * .06f).dp)) {
                    for (p in row) ProgramIcon(p, mini.dp)
                    if (row.size == 1) Spacer(Modifier.width(mini.dp))
                }
            }
        }
    }
}
