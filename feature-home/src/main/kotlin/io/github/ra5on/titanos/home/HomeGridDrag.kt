package io.github.ra5on.titanos.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.components.Chip
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Kurzer Ruck beim Wechsel der Zielzelle und beim Ablegen. */
private fun HapticFeedback.tick() = performHapticFeedback(HapticFeedbackType.SegmentTick)

/**
 * Ein Eintrag der Startseite: öffnet beim Tippen, beginnt nach langem Drücken
 * das Bearbeiten. Im Bearbeiten: Wackeln (oder gestrichelt), × oben links,
 * Tippen öffnet „Bewegen …“, Ziehen verschiebt an jede Zelle (auch an den
 * Rand: Seite davor bzw. danach; nach unten: ins Dock), kurz über einem
 * anderen Symbol halten ergibt einen Ordner. TalkBack bekommt dieselben
 * Aktionen ohne Ziehen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeEntry(
    key: String,
    page: Int,
    label: String,
    editing: Boolean,
    wiggle: Boolean,
    grid: GridState,
    onSheet: (String) -> Unit,
    onChange: (PhonePrefs) -> Unit,
    draft: PhonePrefs?,
    pager: PagerState,
    scope: CoroutineScope,
    pageCount: Int,
    rows: Int,
    modifier: Modifier,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    content: @Composable () -> Unit,
) {
    val c = Titan.colors
    val dragging = grid.dragKey == key
    val hover = grid.hover == key
    val angle = wiggleAngle(editing && wiggle && !dragging, key.hashCode())
    val grow by animateFloatAsState(if (hover) 1.14f else 1f, if (wiggle) spring() else androidx.compose.animation.core.snap(), label = "grow")
    val haptic = LocalHapticFeedback.current
    val editLabel = stringResource(R.string.home_edit_start)
    val moveLabel = stringResource(R.string.home_move)
    val earlier = stringResource(R.string.home_move_earlier)
    val later = stringResource(R.string.home_move_later)
    val removeLabel = when {
        key.startsWith("folder:") -> stringResource(R.string.home_dissolve)
        key.startsWith("widget:") -> stringResource(R.string.home_remove_widget)
        else -> stringResource(R.string.home_remove_named, label)
    }
    val edgePx = with(LocalDensity.current) { 28.dp.toPx() }
    val folderable = !key.startsWith("folder:") && !key.startsWith("widget:")
    fun remove() {
        val d = grid.draft ?: return
        onChange(
            when {
                key.startsWith("folder:") -> dissolveFolder(d, key.removePrefix("folder:"))
                key.startsWith("widget:") -> removeWidget(d, key.removePrefix("widget:"))
                else -> removeProgram(d, key)
            },
        )
    }
    fun clearDrag() {
        grid.edgeJob?.cancel()
        grid.hoverJob?.cancel()
        grid.dragKey = null
        grid.hover = null
        grid.target = null
        grid.dockSlot = null
        grid.dock?.hover(null)
    }
    Box(
        modifier
            .onGloballyPositioned { grid.items[key] = page to it }
            .graphicsLayer {
                // Der gezogene Eintrag bleibt blass an seiner alten Stelle, bis er abgelegt ist.
                alpha = if (dragging || grid.landing?.key == key) .3f else 1f
                rotationZ = angle
                scaleX = grow
                scaleY = grow
            },
    ) {
        // Ziehen beginnt die Zeiger-Routine unten: im Bearbeiten sofort, sonst nach langem Drücken
        // (das schaltet ins Bearbeiten, und dieselbe Berührung zieht weiter: kein Loslassen nötig).
        fun startDrag(local: Offset): Boolean {
            val r = grid.root
            val me = grid.items[key]?.second
            if (r != null && me != null && me.isAttached) {
                grid.dragKey = key
                grid.pos = r.localPositionOf(me, local)
                grid.grab = local
                grid.target = placeOf(grid.draft ?: return false, key)
                haptic.tick()
            }
            return grid.dragKey == key
        }
        fun dragBy(change: androidx.compose.ui.input.pointer.PointerInputChange, amount: Offset) {
            if (grid.dragKey != key) return
            change.consume()
            grid.pos += amount
            val d = grid.draft ?: return
            val root = grid.root
            // Unten über dem Dock: Platzhalter im Dock statt im Raster.
            val dock = grid.dock
            val slot = if (dock != null && root != null && root.isAttached && !key.startsWith("widget:") && !key.startsWith("folder:")) dock.slotAt(root.localToWindow(grid.pos)) else null
            if (slot != grid.dockSlot) {
                grid.dockSlot = slot
                dock?.hover(slot)
                if (slot != null) haptic.tick()
            }
            if (slot == null) {
                val at = pager.targetPage
                val (w, _) = spanOf(key, d)
                val cell = grid.cellAt(at, w)
                val next = cell?.let { at to it }
                if (next != null && next != grid.target) {
                    grid.target = next
                    haptic.tick()
                    grid.hover = null
                    grid.hoverJob?.cancel()
                    // Über einem Symbol kurz halten (400 ms): Ordner statt Weiterrücken.
                    val other = grid.keyAt(at, next.second)
                    if (folderable && other != null && other != key && !other.startsWith("widget:")) {
                        grid.hoverJob = scope.launch {
                            delay(400)
                            if (grid.target == next && grid.dragKey == key && grid.edgeJob?.isActive != true) {
                                grid.hover = other
                                haptic.tick()
                            }
                        }
                    }
                }
            }
            // Am Rand gehalten: nach kurzer Zeit die Seite davor bzw. danach (am Ende eine neue).
            val width = grid.root?.size?.width ?: 0
            val dir = when {
                grid.pos.x < edgePx -> -1
                width > 0 && grid.pos.x > width - edgePx -> 1
                else -> 0
            }
            if (dir == 0) {
                grid.edgeJob?.cancel()
                grid.edgeJob = null
            } else if (grid.edgeJob?.isActive != true) {
                // Am Rand gilt Blättern, kein Ordner mit dem Symbol am Rand.
                grid.hoverJob?.cancel()
                grid.hover = null
                grid.edgeJob = scope.launch {
                    delay(650)
                    val target = pager.targetPage + dir
                    if (target < 0) return@launch
                    if (target >= pageCount) grid.draft?.let { grid.change(addPage(it)) }
                    // Das Blättern selbst läuft für sich: Loslassen bricht es nicht mitten auf der Seite ab.
                    scope.launch {
                        delay(30)
                        pager.animateScrollToPage(target)
                        // Der Rahmen steht gleich auf der neuen Seite, auch ohne dass sich der Finger bewegt.
                        val w = grid.draft?.let { spanOf(key, it).first } ?: 1
                        if (grid.dragKey == key) {
                            grid.hoverJob?.cancel()
                            grid.hover = null
                            grid.cellAt(target, w)?.let { grid.target = target to it }
                        }
                    }
                    delay(450)
                    grid.edgeJob = null
                }
            }
        }
        fun endDrag() {
            val d = grid.draft
            val dragged = grid.dragKey
            if (d != null && dragged == key) {
                val slot = grid.dockSlot
                val hoverKey = grid.hover
                val target = grid.target
                when {
                    slot != null -> grid.dock?.drop(key, slot)
                    hoverKey != null -> grid.change(combine(d, key, hoverKey, grid.folderName, "f" + System.currentTimeMillis().toString(36)))
                    target != null -> {
                        val (w, _) = spanOf(key, d)
                        val to = grid.root?.let { r -> grid.geometry[target.first]?.cellCenter(r, target.second, w) }
                        if (wiggle && to != null) grid.landing = Landing(key, grid.pos, to)
                        grid.change(placeAt(d, key, target.first, target.second))
                    }
                }
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }
            clearDrag()
            // Die Seite ganz zeigen, falls gerade geblättert wurde.
            if (!pager.isScrollInProgress && pager.currentPageOffsetFraction != 0f) scope.launch { pager.animateScrollToPage(pager.targetPage) }
        }
        val editingNow by androidx.compose.runtime.rememberUpdatedState(editing)
        val longPressNow by androidx.compose.runtime.rememberUpdatedState(onLongPress)
        val startNow by androidx.compose.runtime.rememberUpdatedState(::startDrag)
        val dragNow by androidx.compose.runtime.rememberUpdatedState(::dragBy)
        val endNow by androidx.compose.runtime.rememberUpdatedState(::endDrag)
        val clearNow by androidx.compose.runtime.rememberUpdatedState(::clearDrag)
        // Einmal je Eintrag: der Wechsel ins Bearbeiten darf die laufende Berührung nicht neu starten.
        val dragModifier = remember(key, page) { Modifier.pointerInput(key, page) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val wasEditing = editingNow
                val first = if (wasEditing) {
                    awaitTouchSlopOrCancellation(down.id) { c, _ -> c.consume() }
                } else {
                    awaitLongPressOrCancellation(down.id)?.also {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressNow()
                    }
                } ?: return@awaitEachGesture
                // Nach dem langen Drücken steht der Entwurf erst nach dem nächsten Bild bereit:
                // bis dahin nur mitzählen, dann an der aktuellen Stelle anfangen.
                var started = startNow(first.position)
                val finished = drag(first.id) { change ->
                    val amount = change.positionChange()
                    change.consume()
                    if (!started) {
                        if (grid.draft != null) started = startNow(change.position)
                        if (started) dragNow(change, Offset.Zero)
                        return@drag
                    }
                    dragNow(change, amount)
                }
                if (started && finished) endNow() else clearNow()
            }
        } }
        val interaction = if (!editing) {
            // Langes Drücken (auch TalkBack) beginnt das Bearbeiten; die Berührung selbst übernimmt dragModifier.
            Modifier
                .combinedClickable(onClickLabel = null, onClick = onOpen)
                .semantics { onLongClick(editLabel) { onLongPress(); true } }
                .then(dragModifier)
        } else {
            Modifier
                .combinedClickable(onClickLabel = moveLabel, onClick = { onSheet(key) })
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(moveLabel) { onSheet(key); true },
                        CustomAccessibilityAction(earlier) { grid.draft?.let { onChange(moveBy(it, key, -1, rows * PHONE_COLUMNS)) }; true },
                        CustomAccessibilityAction(later) { grid.draft?.let { onChange(moveBy(it, key, +1, rows * PHONE_COLUMNS)) }; true },
                        CustomAccessibilityAction(removeLabel) { remove(); true },
                    )
                }
                .then(dragModifier)
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).dashed(editing && !wiggle, c.muted)
                // Ordner beim Ablegen: Ring um das Ziel (auch ohne Bewegung zu sehen).
                .then(if (hover) Modifier.border(3.dp, c.accent, RoundedCornerShape(14.dp)) else Modifier)
                .then(interaction),
        ) { content() }
        if (editing) RemoveBadge(removeLabel, Modifier.align(Alignment.TopStart)) { remove() }
    }
}

/** × oben links (Entwurf 03); 32 dp Fläche zum Treffen, beschriftet für TalkBack. */
@Composable
private fun RemoveBadge(label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Titan.colors
    Box(
        modifier.offset(x = (-6).dp, y = (-8).dp).size(32.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(c.header).border(1.dp, c.border, CircleShape), contentAlignment = Alignment.Center) {
            Icon(TitanIcons.x, null, tint = c.text, modifier = Modifier.size(14.dp))
        }
    }
}

/** Das gezogene Symbol unter dem Finger: vergrößert, mit Schatten; nach dem Loslassen gleitet es in seine Zelle. */
@Composable
internal fun BoxScope.DragOverlay(grid: GridState, byKey: Map<String, Program>, folders: List<PhoneFolder>) {
    val landing = grid.landing
    val glide = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    androidx.compose.runtime.LaunchedEffect(landing) {
        if (landing == null) return@LaunchedEffect
        glide.snapTo(landing.from)
        glide.animateTo(landing.to, tween(180))
        grid.landing = null
    }
    val key = grid.dragKey ?: landing?.key ?: return
    val at = if (grid.dragKey != null) grid.pos else glide.value
    val density = LocalDensity.current
    val size = 64
    val half = with(density) { (size / 2).dp.toPx() }
    val shape = RoundedCornerShape(percent = 23)
    Box(
        Modifier.offset { IntOffset((at.x - half).roundToInt(), (at.y - half).roundToInt()) }
            .graphicsLayer {
                scaleX = 1.2f
                scaleY = 1.2f
                alpha = .95f
            }
            .shadow(14.dp, shape),
    ) {
        when {
            key.startsWith("folder:") -> FolderIcon(folders.firstOrNull { "folder:" + it.id == key }, byKey, size)
            key.startsWith("widget:") -> Box(Modifier.size(size.dp).clip(RoundedCornerShape(14.dp)).background(Titan.colors.surface).border(1.dp, Titan.colors.accent, RoundedCornerShape(14.dp)))
            else -> byKey[key]?.let { ProgramIcon(it, size.dp) }
        }
    }
}

/** Hält den Stand für die Zeiger-Routinen aktuell. */
@Composable
internal fun SyncGrid(grid: GridState, draft: PhonePrefs?, pages: List<List<String?>>, folderName: String, dock: DockDrop?, onChange: (PhonePrefs) -> Unit) {
    SideEffect {
        grid.draft = draft
        grid.pages = pages
        grid.folderName = folderName
        grid.change = onChange
        grid.dock = dock
    }
}

/** Widget im Raster: im Bearbeiten mit „halb“ und „ganz“ (Entwurf 03). */
@Composable
internal fun WidgetView(w: PhoneWidget, state: HomeState, photos: String?, onPhotos: (() -> Unit)?, editing: Boolean, onResize: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        WidgetBody(w.kind, state, photos, if (editing) null else onPhotos)
        if (editing) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Chip(stringResource(R.string.home_half), on = w.size == "s") { onResize("s") }
                Chip(stringResource(R.string.home_full), on = w.size != "s") { onResize("l") }
            }
        }
    }
}
