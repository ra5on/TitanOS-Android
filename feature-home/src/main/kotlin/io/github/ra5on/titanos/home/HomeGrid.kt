package io.github.ra5on.titanos.home

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job

/** Eine Zeile einer Seite: Symbole (bis zur Spaltenzahl) oder ein bzw. zwei Widgets. */
internal sealed interface GridRow {
    data class Icons(val keys: List<String>) : GridRow
    data class Widgets(val keys: List<String>) : GridRow
}

/**
 * Teilt eine Seite in Zeilen, wenn weniger als vier Spalten passen (große
 * Schrift): Programme und Ordner füllen Zeilen zu [columns], ein Widget
 * „ganz“ hat eine Zeile für sich, zwei „halbe“ teilen sich eine (bei weniger
 * als drei Spalten steht jedes Widget allein). Freie Plätze gibt es dann
 * nicht, die Lesereihenfolge bleibt.
 */
internal fun gridRows(page: List<String>, prefs: PhonePrefs, columns: Int): List<GridRow> {
    val out = mutableListOf<GridRow>()
    var icons = mutableListOf<String>()
    fun flush() {
        if (icons.isNotEmpty()) out += GridRow.Icons(icons)
        icons = mutableListOf()
    }
    for (k in page) {
        if (k.startsWith("widget:")) {
            flush()
            val half = columns >= 3 && cellsOf(k, prefs) == 4
            val last = out.lastOrNull()
            if (half && last is GridRow.Widgets && last.keys.size == 1 && cellsOf(last.keys[0], prefs) == 4) {
                out[out.lastIndex] = GridRow.Widgets(last.keys + k)
            } else {
                out += GridRow.Widgets(listOf(k))
            }
        } else {
            icons += k
            if (icons.size >= columns) flush()
        }
    }
    flush()
    return out
}

/**
 * 1.04 (PLAN §148 A1, Inhaber: „Seiten behalten, nie scrollen“): so viele
 * Zeilen des Rasters, wie in den Bereich zum Blättern passen. Die Seite hat
 * oben 6 und unten 16 dp Rand, zwischen den Zeilen 18 dp; [minRow] ist eine
 * Symbolzeile (Symbol, Abstand, zwei Zeilen Name). Mindestens zwei, damit
 * ein Widget (zwei Zeilen hoch) immer auf eine Seite passt.
 */
internal fun homeRows(area: Dp, minRow: Dp): Int = maxOf(2, ((area - 22.dp + 18.dp) / (minRow + 18.dp)).toInt())

/**
 * Seiten für Querformat, Tablet und große Schrift (1.04): alle Einträge in
 * ihrer Reihenfolge, als Zeilen zu [columns] Spalten ([gridRows]), so viele
 * Zeilen je Seite, wie in [height] passen (dp, ohne den Rand der Seite). Eine
 * Symbolzeile ist [iconRow] hoch (eine breite Zeile bei einer Spalte 60), eine
 * Widget-Zeile zwei Symbolzeilen mit Abstand. Was nicht mehr passt, beginnt die
 * nächste Seite; eine Zeile, die allein zu hoch ist, steht allein auf einer.
 */
internal fun flowPages(keys: List<String>, prefs: PhonePrefs, columns: Int, height: Float, iconRow: Float, gap: Float): List<List<String?>> {
    val rows = gridRows(keys, prefs, columns)
    if (rows.isEmpty()) return listOf(emptyList())
    val icon = if (columns == 1) 60f else iconRow
    val widget = icon * 2 + 18f
    val pages = mutableListOf<List<String?>>()
    var page = mutableListOf<String?>()
    var used = 0f
    for (r in rows) {
        val h = if (r is GridRow.Widgets) widget else icon
        val keysOf = if (r is GridRow.Widgets) r.keys else (r as GridRow.Icons).keys
        val need = if (page.isEmpty()) h else used + gap + h
        if (page.isNotEmpty() && need > height) {
            pages += page
            page = mutableListOf()
            used = h
        } else {
            used = need
        }
        page += keysOf
    }
    if (page.isNotEmpty()) pages += page
    return pages
}

/** Ein Eintrag im Raster zum Durchfließen: Zeile, Spalte, Breite und Höhe in Zellen. */
internal data class FlowCell(val key: String, val row: Int, val col: Int, val w: Int, val h: Int)

/**
 * Querformat und Tablet (1.04): alle Einträge in ihrer Reihenfolge auf
 * Seiten mit [columns] × [rows] Zellen, jeder an der ersten freien Stelle, in
 * die er passt (Widget „ganz“ 4 × 2, „halb“ 2 × 2, Programm und Ordner 1 × 1).
 * So steht die Zustandskarte neben den Programmen statt allein auf einer Seite.
 * Was nicht mehr passt, beginnt die nächste Seite.
 */
internal fun flowGrid(keys: List<String>, prefs: PhonePrefs, columns: Int, rows: Int): List<List<FlowCell>> {
    val pages = mutableListOf<List<FlowCell>>()
    var cells = mutableListOf<FlowCell>()
    var taken = Array(rows) { BooleanArray(columns) }
    fun fits(r: Int, c: Int, w: Int, h: Int): Boolean {
        if (r + h > rows || c + w > columns) return false
        for (y in r until r + h) for (x in c until c + w) if (taken[y][x]) return false
        return true
    }
    fun place(k: String, w: Int, h: Int): Boolean {
        for (r in 0 until rows) for (c in 0 until columns) if (fits(r, c, w, h)) {
            for (y in r until r + h) for (x in c until c + w) taken[y][x] = true
            cells += FlowCell(k, r, c, w, h)
            return true
        }
        return false
    }
    for (k in keys) {
        val (sw, sh) = spanOf(k, prefs)
        val w = minOf(sw, columns)
        val h = minOf(sh, rows)
        if (!place(k, w, h)) {
            pages += cells
            cells = mutableListOf()
            taken = Array(rows) { BooleanArray(columns) }
            place(k, w, h)
        }
    }
    if (cells.isNotEmpty() || pages.isEmpty()) pages += cells
    return pages
}

/** Lage des Rasters einer Seite: Spaltenbreite, Abstand, Oberkante und Höhe jeder Zeile (Pixel in der Seite). */
internal class PageGeometry {
    var coords: LayoutCoordinates? = null
    var colWidth = 0f
    var gap = 0f
    var rowTops = FloatArray(0)
    var rowHeights = FloatArray(0)

    /** Mitte des Symbols unter der Oberkante der Zelle. */
    var iconCenter = 0f

    /** Mitte der Zelle [index] für einen Eintrag der Breite [w] (Koordinaten der Startseite). */
    fun cellCenter(root: LayoutCoordinates, index: Int, w: Int): Offset? {
        val c = coords ?: return null
        if (!c.isAttached || !root.isAttached) return null
        val row = index / PHONE_COLUMNS
        if (row !in rowTops.indices) return null
        val x = index % PHONE_COLUMNS * (colWidth + gap) + (w * colWidth + (w - 1) * gap) / 2f
        val y = rowTops[row] + iconCenter
        return root.localPositionOf(c, Offset(x, y))
    }

    /** Zelle unter [pos] (Koordinaten der Startseite) oder null außerhalb des Rasters. */
    fun cellAt(root: LayoutCoordinates, pos: Offset, w: Int): Int? {
        val c = coords ?: return null
        if (!c.isAttached || !root.isAttached || rowTops.isEmpty() || colWidth <= 0f) return null
        val local = c.localPositionOf(root, pos)
        if (local.x < -colWidth || local.x > c.size.width + colWidth) return null
        val col = ((local.x - (w - 1) * (colWidth + gap) / 2f) / (colWidth + gap)).toInt().coerceIn(0, PHONE_COLUMNS - w)
        var row = rowTops.lastIndex
        for (i in rowTops.indices) {
            if (local.y < rowTops[i] + rowHeights[i] + gap / 2f) {
                row = i
                break
            }
        }
        val snapped = if (w >= PHONE_COLUMNS) 0 else col - col % w
        return row.coerceAtLeast(0) * PHONE_COLUMNS + snapped
    }
}

/**
 * Wo was beim Ziehen liegt (1.02 mit freien Plätzen): die Zelle unter dem
 * Finger ([target]) mit Platzhalter, nach kurzem Halten über einem Symbol der
 * Ordner ([hover]), am Rand die Seite davor bzw. danach, unten das Dock.
 */
@Stable
internal class GridState {
    var root: LayoutCoordinates? = null
    val items = HashMap<String, Pair<Int, LayoutCoordinates>>()
    val geometry = HashMap<Int, PageGeometry>()
    var dragKey by mutableStateOf<String?>(null)
    var pos by mutableStateOf(Offset.Zero)
    var grab by mutableStateOf(Offset.Zero)

    /** Ziel: Seite und Zelle. */
    var target by mutableStateOf<Pair<Int, Int>?>(null)

    /** Über diesem Symbol gehalten: Ablegen ergibt einen Ordner (Ring). */
    var hover by mutableStateOf<String?>(null)

    /** Über dem Dock: Platz im Dock, an den abgelegt wird. */
    var dockSlot by mutableStateOf<Int?>(null)

    /** Gerade abgelegt: das Symbol gleitet vom Finger ([from]) in seine Zelle ([to]), beides Koordinaten der Startseite. */
    var landing by mutableStateOf<Landing?>(null)
    var edgeJob: Job? = null
    var hoverJob: Job? = null

    // Der neueste Stand (die Zeiger-Routinen laufen länger als eine Komposition).
    var draft: PhonePrefs? = null
    var change: (PhonePrefs) -> Unit = {}
    var pages: List<List<String?>> = emptyList()
    var folderName: String = "Ordner"
    var dock: DockDrop? = null

    /** Zelle unter dem Finger auf Seite [page] für einen Eintrag der Breite [w]. */
    fun cellAt(page: Int, w: Int): Int? {
        val r = root ?: return null
        return geometry[page]?.cellAt(r, pos, w)
    }

    /** Programm oder Ordner an Zelle [index] von Seite [page] (für den Ordner beim Halten). */
    fun keyAt(page: Int, index: Int): String? = pages.getOrNull(page)?.getOrNull(index)
}

data class Landing(val key: String, val from: Offset, val to: Offset)

/** Das Dock als Ziel beim Ziehen (die App zeichnet es; Koordinaten im Fenster). */
interface DockDrop {
    /** Platz im Dock unter [window] (Fensterkoordinaten), sonst null. */
    fun slotAt(window: Offset): Int?

    /** Beim Ziehen darüber: Platzhalter an [slot] (null: keiner). */
    fun hover(slot: Int?)

    /** Abgelegt: [key] an Platz [slot]. */
    fun drop(key: String, slot: Int)
}
