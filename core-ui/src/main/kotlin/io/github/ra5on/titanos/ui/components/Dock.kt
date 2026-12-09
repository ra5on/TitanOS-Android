package io.github.ra5on.titanos.ui.components

import io.github.ra5on.titanos.ui.theme.glassSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ra5on.titanos.ui.R
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType

/** Ein Platz im Dock: Schlüssel, Name, Strichsymbol und wahlweise eine Zahl (ungelesene Mitteilungen). */
data class DockItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badge: Int = 0,
    val appIcon: (@Composable () -> Unit)? = null,
    val scaledAppIcon: (@Composable (Dp) -> Unit)? = null,
)

/**
 * Wie die Namen im Dock stehen: in normaler oder kleiner Schrift, oder gar
 * nicht, wenn selbst die kleine nicht passt (sehr große Schrift). Dann bleiben
 * Symbole mit ihrem Namen für TalkBack; nichts wird abgeschnitten und kein
 * Platz verschwindet hinter „Mehr“ (Start muss immer da sein).
 */
enum class DockLabels { Normal, Small, None }

fun dockLabels(perItem: Float, widestNormal: Float, widestSmall: Float): DockLabels = when {
    widestNormal <= perItem -> DockLabels.Normal
    widestSmall <= perItem -> DockLabels.Small
    else -> DockLabels.None
}

/** So viele Plätze zeigt das Dock ab Werk auf einmal (weitere scrollen oder auf den nächsten Seiten). */
const val DOCK_PER_PAGE = 5

/** Wie weit der nächste Platz am Rand herausschaut, als Anteil eines Platzes (fließendes Dock). */
private const val PEEK = 0.5f

/**
 * Aussehen des Docks (1.08): fließend scrollen oder Seiten, Plätze auf einmal,
 * Symbolgröße, Namen nur beim gewählten Platz, erster Platz (Start) angeheftet.
 */
data class DockStyle(
    val scroll: Boolean = true,
    val perView: Int = DOCK_PER_PAGE,
    val iconScale: Float = 1f,
    val selectedLabelOnly: Boolean = false,
    val pinFirst: Boolean = false,
)

/** Lage des Docks im Fenster und was zu sehen ist (für das Ablegen von der Startseite). */
class DockGeometry {
    var rect: androidx.compose.ui.geometry.Rect = androidx.compose.ui.geometry.Rect.Zero
    var page: Int = 0
    var count: Int = 0
    var perView: Int = DOCK_PER_PAGE

    /** Fließend (1.08): Breite eines Platzes und wie weit gescrollt ist, in Pixeln; erster Platz angeheftet. */
    var scrolling: Boolean = false
    var itemWidth: Float = 0f
    var scrolled: Float = 0f
    var pinned: Boolean = false

    /**
     * Platz unter [window] (Fensterkoordinaten, etwas über dem Dock zählt mit),
     * sonst null: der Platz unter dem Finger, höchstens hinter dem letzten.
     */
    fun slotAt(window: androidx.compose.ui.geometry.Offset, reach: Float): Int? {
        if (rect.width <= 0f) return null
        if (window.x < rect.left || window.x > rect.right || window.y < rect.top - reach || window.y > rect.bottom + reach) return null
        val x = window.x - rect.left
        if (scrolling && itemWidth > 0f) {
            if (pinned) {
                // Vor dem angehefteten Start legt man nichts ab: dann gleich dahinter.
                if (x < itemWidth) return 1.coerceAtMost(count)
                return (((x - itemWidth + scrolled) / itemWidth).toInt() + 1).coerceIn(1, count)
            }
            return ((x + scrolled) / itemWidth).toInt().coerceIn(0, count)
        }
        val per = perView.coerceAtLeast(1)
        val cells = if (count > per) per else count.coerceAtLeast(1)
        val i = (x / (rect.width / cells)).toInt().coerceIn(0, cells - 1)
        return (page * per + i).coerceAtMost(count)
    }
}

/**
 * Das Dock (PLAN 117, Entwürfe 02 und 06): schwebende Leiste. Passen alle
 * Plätze ([DockStyle.perView], ab Werk fünf), stehen sie nebeneinander.
 * Sonst (1.08, ab Werk) scrollt das Dock fließend zur Seite: der nächste
 * Platz schaut am Rand heraus, der Rand blendet weich aus, beim Loslassen
 * rastet es auf ganze Plätze ein; wahlweise bleibt Start links stehen.
 * Oder wie bis 1.07 Seiten zu [DockStyle.perView] mit Punkten. Der gewählte
 * Platz ist immer zu sehen, hat einen Punkt darunter und fette Schrift (nie
 * nur Farbe), Mitteilungen eine Zahl. [labels] aus: nur Symbole.
 * [dropSlot]: beim Ziehen von der Startseite ein Platzhalter an dieser Stelle.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DockBar(
    items: List<DockItem>,
    selected: String?,
    labels: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    dropSlot: Int? = null,
    geometry: DockGeometry? = null,
    opacity: Int = 100,
    editing: Boolean = false,
    onEdit: (() -> Unit)? = null,
    onReorder: ((String, Offset) -> Unit)? = null,
    onRemove: ((String) -> Unit)? = null,
    style: DockStyle = DockStyle(),
) {
    val c = Titan.colors
    val measurer = rememberTextMeasurer()
    val normal = TitanType.nav.copy(fontWeight = FontWeight.SemiBold)
    val small = normal.copy(fontSize = 11.sp, lineHeight = 14.sp)
    val dockName = stringResource(R.string.ui_dock)
    val ghost = DockItem(DROP_KEY, "", androidx.compose.ui.graphics.vector.ImageVector.Builder("drop", 1.dp, 1.dp, 1f, 1f).build())
    val shown = if (dropSlot != null) items.toMutableList().also { it.add(dropSlot.coerceIn(0, it.size), ghost) } else items
    val perView = style.perView.coerceIn(3, 8)
    val overflow = shown.size > perView
    val paged = overflow && !style.scroll
    val scrolling = overflow && style.scroll
    val pages = if (paged) shown.chunked(perView) else listOf(shown)
    geometry?.perView = perView
    geometry?.scrolling = scrolling
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(26.dp)
        val glassOn = io.github.ra5on.titanos.ui.theme.LocalGlass.current != null
        val effAlpha = if (glassOn && c.surface.alpha < .999f) (c.surface.alpha * opacity.coerceIn(30, 100) / 100f).coerceAtLeast(.35f) else 1f
        BoxWithConstraints(
            Modifier.widthIn(max = 560.dp).fillMaxWidth()
                .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = .3f), spotColor = Color.Black.copy(alpha = .3f))
                .glassSurface(shape, c.surface.copy(alpha = effAlpha))
                .then(if (geometry != null) Modifier.onGloballyPositioned { geometry.rect = it.boundsInWindow(); geometry.count = items.size } else Modifier)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            val gap = with(LocalDensity.current) { 6.dp.toPx() }
            val full = constraints.maxWidth.toFloat()
            // Fließend: ein Platz ist so breit, dass [perView] ganz und der nächste zu [PEEK] zu sehen sind.
            // Mit Seiten hat jeder Platz ein [perView]-tel: nur ganze Plätze, nichts angeschnitten.
            // Namen nur beim gewählten Platz: nur dessen Name muss passen.
            val named = if (style.selectedLabelOnly) items.filter { it.key == selected } else items
            fun widest(style: TextStyle) = named.flatMap { io.github.ra5on.titanos.ui.hyphenPieces(it.label) }
                .maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width.toFloat() } ?: 0f
            val wideNormal = widest(normal)
            val wideSmall = widest(small)
            fun fitFor(slot: Float) = if (labels) dockLabels(slot - gap, wideNormal, wideSmall) else DockLabels.None
            var slot = when {
                scrolling -> full / (perView + PEEK)
                paged -> full / perView
                else -> full / maxOf(1, shown.size)
            }
            var fit = fitFor(slot)
            // Passen die Namen nur ohne den herausschauenden Platz, gehen die Namen vor (der Rand blendet trotzdem aus).
            if (scrolling && labels && fit == DockLabels.None && fitFor(full / perView) != DockLabels.None) {
                slot = full / perView
                fit = fitFor(slot)
            }
            val textStyle = if (fit == DockLabels.Small) small else normal
            val cell: @Composable (DockItem, Modifier) -> Unit = { item, m ->
                if (item.key == DROP_KEY) {
                    DropSlot(m)
                } else {
                    Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
                        val on = item.key == selected
                        DockTab(item, on, textStyle, fit != DockLabels.None && (!style.selectedLabelOnly || on), Modifier.fillMaxWidth(),
                            onEdit, onReorder, style.iconScale, { if (!editing) onSelect(item.key) })
                        if (editing && onRemove != null && item.key != "app:home") {
                            IconButton(io.github.ra5on.titanos.ui.theme.TitanIcons.x,
                                stringResource(R.string.ui_dock_remove, item.label), { onRemove(item.key) }, size = 17.dp)
                        }
                    }
                }
            }
            val row: @Composable (List<DockItem>) -> Unit = { list ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    for (item in list) cell(item, Modifier.weight(1f))
                    if (paged) repeat(perView - list.size) { Box(Modifier.weight(1f)) }
                }
            }
            when {
                scrolling -> ScrollingDock(shown, selected, slot, style.pinFirst && shown.isNotEmpty(), dropSlot, dockName, geometry, cell)
                !paged -> Box(Modifier.semantics { contentDescription = dockName }) { row(shown) }
                else -> {
                    val pager = androidx.compose.foundation.pager.rememberPagerState { pages.size }
                    geometry?.page = pager.currentPage
                    // Der gewählte Platz ist immer zu sehen.
                    val at = shown.indexOfFirst { it.key == selected }
                    androidx.compose.runtime.LaunchedEffect(at / perView, at >= 0) { if (at >= 0) pager.animateScrollToPage(at / perView) }
                    val pageLabel = stringResource(R.string.ui_dock_page, pager.currentPage + 1, pages.size)
                    Column(Modifier.semantics { contentDescription = dockName; stateDescription = pageLabel }) {
                        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxWidth(), key = { it }) { i -> pages.getOrNull(i)?.let { row(it) } }
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
                            for (i in pages.indices) {
                                val on = i == pager.currentPage
                                Box(Modifier.padding(horizontal = 3.dp).size(if (on) 7.dp else 5.dp).clip(CircleShape).background(if (on) c.text else c.muted.copy(alpha = .6f)))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fließendes Dock (1.08): eine Reihe, die man mit Schwung zur Seite wischt
 * und die auf ganze Plätze einrastet. Ränder, hinter denen noch etwas kommt,
 * blenden weich aus. [pinFirst]: der erste Platz (Start) bleibt links stehen.
 */
@Composable
private fun ScrollingDock(
    shown: List<DockItem>,
    selected: String?,
    slot: Float,
    pinFirst: Boolean,
    dropSlot: Int?,
    dockName: String,
    geometry: DockGeometry?,
    cell: @Composable (DockItem, Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val slotDp = with(density) { slot.toDp() }
    val pinIndex = if (pinFirst) shown.indexOfFirst { it.key == "app:home" }.let { if (it >= 0) it else 0 } else -1
    val fixed = if (pinIndex >= 0) listOf(shown[pinIndex]) else emptyList()
    val moving = if (pinIndex >= 0) shown.filterIndexed { idx, _ -> idx != pinIndex } else shown
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val fling = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(state, androidx.compose.foundation.gestures.snapping.SnapPosition.Start)
    // Wie weit gescrollt ist, für das Ablegen (alle Plätze sind gleich breit).
    if (geometry != null) {
        geometry.itemWidth = slot
        geometry.pinned = pinFirst
        // Außerhalb der Komposition lesen: sonst setzte jedes Bild beim Wischen das Dock neu zusammen.
        androidx.compose.runtime.LaunchedEffect(state, slot, geometry) {
            androidx.compose.runtime.snapshotFlow { state.firstVisibleItemIndex * slot + state.firstVisibleItemScrollOffset }
                .collect { geometry.scrolled = it }
        }
    }
    // Der gewählte Platz ist immer zu sehen.
    val at = moving.indexOfFirst { it.key == selected }
    androidx.compose.runtime.LaunchedEffect(at) {
        if (at < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset + 1 }.map { it.index }
        if (at !in visible) state.animateScrollToItem((at - 1).coerceAtLeast(0))
    }
    // Beim Ziehen an den Rand scrollt das Dock mit, damit man auch hinten ablegen kann.
    androidx.compose.runtime.LaunchedEffect(dropSlot) {
        val d = (dropSlot ?: return@LaunchedEffect) - fixed.size
        kotlinx.coroutines.delay(350)
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@LaunchedEffect
        val first = info.visibleItemsInfo.firstOrNull()?.index ?: return@LaunchedEffect
        if (d >= last && state.canScrollForward) state.animateScrollBy(slot)
        else if (d <= first && state.canScrollBackward) state.animateScrollBy(-slot)
    }
    val shownRange by remember(state, fixed.size) {
        androidx.compose.runtime.derivedStateOf {
            val info = state.layoutInfo
            val first = (info.visibleItemsInfo.firstOrNull { it.offset >= -1 }?.index ?: 0) + 1 + fixed.size
            val last = (info.visibleItemsInfo.lastOrNull { it.offset + it.size <= info.viewportEndOffset + 1 }?.index ?: 0) + 1 + fixed.size
            (if (fixed.isEmpty()) first else 1) to last.coerceAtLeast(first)
        }
    }
    val range = stringResource(R.string.ui_dock_range, shownRange.first, shownRange.second, shown.size)
    val fade = with(density) { 18.dp.toPx() }
    val c = Titan.colors
    Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().semantics { contentDescription = dockName; stateDescription = range }, verticalAlignment = Alignment.Top) {
        for (item in fixed) cell(item, Modifier.width(slotDp))
        androidx.compose.foundation.lazy.LazyRow(
            Modifier.weight(1f)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (state.canScrollBackward) {
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade), blendMode = BlendMode.DstIn)
                    }
                    if (state.canScrollForward) {
                        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade * 1.3f, endX = size.width), blendMode = BlendMode.DstIn)
                    }
                },
            state = state,
            flingBehavior = fling,
        ) {
            items(moving.size, key = { moving[it].key }) { i ->
                cell(moving[i], Modifier.width(slotDp).animateItem())
            }
        }
    }
    // Schmale Leiste: wie viel zu sehen ist und wo (statt der Punkte bei Seiten). Gelesen wird nur beim Zeichnen.
    val track = c.muted.copy(alpha = .35f)
    val thumb = c.text.copy(alpha = .75f)
    androidx.compose.foundation.Canvas(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).size(44.dp, 3.dp)) {
        val info = state.layoutInfo
        val total = (moving.size * slot).coerceAtLeast(1f)
        val view = (info.viewportEndOffset - info.viewportStartOffset).toFloat().coerceAtLeast(1f)
        val at = state.firstVisibleItemIndex * slot + state.firstVisibleItemScrollOffset
        val part = (view / total).coerceIn(0.15f, 1f)
        val from = (at / total).coerceIn(0f, 1f - part)
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        drawRoundRect(thumb, topLeft = androidx.compose.ui.geometry.Offset(size.width * from, 0f), size = androidx.compose.ui.geometry.Size(size.width * part, size.height), cornerRadius = r)
    }
    }
}

private const val DROP_KEY = "\u0000drop"

/** Platzhalter im Dock beim Ziehen von der Startseite. */
@Composable
private fun DropSlot(modifier: Modifier) {
    val c = Titan.colors
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp).clip(shape).background(c.accent.copy(alpha = .16f)).border(2.dp, c.accent, shape))
}

@Composable
private fun DockTab(
    item: DockItem, on: Boolean, style: TextStyle, showLabel: Boolean, modifier: Modifier,
    onEdit: (() -> Unit)?, onReorder: ((String, Offset) -> Unit)?, iconScale: Float, onClick: () -> Unit,
) {
    val c = Titan.colors
    val unread = if (item.badge > 0) pluralStringResource(R.plurals.ui_unread, item.badge, item.badge) else null
    val editLabel = stringResource(R.string.ui_dock_edit)
    val origin = remember(item.key) { arrayOf(Offset.Zero) }
    val edit = rememberUpdatedState(onEdit)
    val reorder = rememberUpdatedState(onReorder)
    val gesture = if (onEdit == null && onReorder == null) Modifier else Modifier
        .onGloballyPositioned { origin[0] = it.boundsInWindow().topLeft }
        .pointerInput(item.key) {
            var start = Offset.Zero
            var moved = Offset.Zero
            detectDragGesturesAfterLongPress(
                onDragStart = { start = origin[0] + it; moved = Offset.Zero; edit.value?.invoke() },
                onDragEnd = { if (moved.getDistance() > 5f) reorder.value?.invoke(item.key, start + moved) },
            ) { change, amount -> moved += amount; change.consume() }
        }
    Column(
        modifier.then(gesture).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Tab, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = item.label.replace(io.github.ra5on.titanos.ui.SOFT_HYPHEN.toString(), "")
                selected = on
                if (onEdit != null) customActions = listOf(CustomAccessibilityAction(editLabel) { onEdit(); true })
                stateDescription = listOfNotNull(if (on) "✓" else null, unread).joinToString(", ")
            }
            .heightIn(min = 48.dp).padding(top = 8.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // Mit Feder: Der gewählte Platz wächst kurz (1.08); die Größe stellt man in den Einstellungen ein.
        val still = reduceMotion()
        val pop by androidx.compose.animation.core.animateFloatAsState(
            if (on && !still) 1.08f else 1f,
            if (still) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
            label = "dock-pop",
        )
        Box(Modifier.size(40.dp * iconScale, 28.dp * iconScale).graphicsLayer { scaleX = pop; scaleY = pop }, contentAlignment = Alignment.Center) {
            val iconSize = 28.dp * iconScale
            when {
                item.scaledAppIcon != null -> Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) { item.scaledAppIcon.invoke(iconSize) }
                item.appIcon != null -> Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) { item.appIcon.invoke() }
                else -> Icon(item.icon, null, tint = if (on) c.text else c.muted, modifier = Modifier.size(24.dp * iconScale))
            }
            if (item.badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-5).dp).heightIn(min = 18.dp).widthIn(min = 18.dp)
                        .clip(CircleShape).background(Color(0xFFDC2626)).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (item.badge > 99) "99+" else item.badge.toString(), style = TitanType.small.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold), color = Color.White)
                }
            }
        }
        if (showLabel) {
            io.github.ra5on.titanos.ui.HyphenText(
                item.label,
                (if (on) style else style.copy(fontWeight = FontWeight.Medium)).copy(hyphens = Hyphens.None, lineBreak = LineBreak.Heading),
                if (on) c.text else c.muted,
                Modifier.padding(horizontal = 2.dp),
                textAlign = TextAlign.Center,
            )
        }
        // Punkt unter dem gewählten Platz (wie im Entwurf), der Platz bleibt auch ohne ihn gleich hoch.
        Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) c.accent else Color.Transparent))
    }
}
