package io.github.ra5on.titanos.terminal

import io.github.ra5on.titanos.terminal.TermEmulator.Line
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.DEFAULT_COLOR
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.WIDE_TAIL
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.DEFAULT_STYLE
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.flagsOf
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.bgOf
import io.github.ra5on.titanos.terminal.TermEmulator.Companion.INVERSE

private fun blankCell(ch: Int, st: Long) = (ch == ' '.code || ch == WIDE_TAIL) && bgOf(st) == DEFAULT_COLOR && flagsOf(st) and INVERSE == 0L

internal data class ReflowedScreen(val rows: ArrayList<Line>, val top: Int, val cursorX: Int, val cursorY: Int)

/** Rewrap complete logical lines while preserving the visible cursor and the scrollback boundary. */
internal fun reflowScreen(
    all: List<Line>, oldCols: Int, rows: Int, topOld: Int,
    cursor: Pair<Int, Int>?, c: Int, r: Int,
): ReflowedScreen {
    val curAbsOld = cursor?.second?.plus(topOld) ?: (topOld until all.size).lastOrNull { index ->
        val line = all[index]
        (0 until minOf(oldCols, line.chars.size)).any { !blankCell(line.chars[it], line.styles[it]) }
    } ?: topOld
    val curXOld = cursor?.first ?: 0
    val out = ArrayList<Line>(all.size)
    var newCurAbs = 0
    var newCurX = 0
    var newTop = 0
    var lastContentOld = curAbsOld
    var lastContentNew = -1
    var i = 0
    while (i < all.size) {
        val start = i
        while (i < all.size - 1 && all[i].wrapped) i++
        val end = i
        i++
        // Zellen der logischen Zeile; ein Füllfeld am Rand vor einem breiten Zeichen fällt weg.
        val cap = (end - start + 1) * oldCols
        val ch = IntArray(cap) { ' '.code }
        val st = LongArray(cap) { DEFAULT_STYLE }
        val offsets = IntArray(end - start + 1)
        var n = 0
        for (k in start..end) {
            val l = all[k]
            offsets[k - start] = n
            var m = minOf(oldCols, l.chars.size)
            if (k < end && m == oldCols && blankCell(l.chars[m - 1], l.styles[m - 1])) {
                val next = all[k + 1]
                if (next.chars.size > 1 && next.chars[1] == WIDE_TAIL) m--
            }
            System.arraycopy(l.chars, 0, ch, n, m)
            System.arraycopy(l.styles, 0, st, n, m)
            n += if (k < end) m else oldCols
        }
        var len = n
        while (len > 0 && blankCell(ch[len - 1], st[len - 1])) len--
        if (len > 0) {
            var k = end
            while (k > start && offsets[k - start] >= len) k--
            lastContentOld = maxOf(lastContentOld, k)
        }
        val curOff = if (curAbsOld in start..end) offsets[curAbsOld - start] + curXOld.coerceIn(0, oldCols - 1) else -1
        val topOff = if (topOld in start..end) offsets[topOld - start] else -1
        val need = maxOf(len, curOff + 1)
        if (topOff == 0) newTop = out.size
        var cur = Line(c)
        var col = 0
        var p = 0
        while (p < need) {
            val wide = p + 1 < n && ch[p + 1] == WIDE_TAIL && ch[p] != WIDE_TAIL
            val w = if (wide) 2 else 1
            if (col + w > c) {
                cur.wrapped = true
                out.add(cur)
                cur = Line(c)
                col = 0
            }
            if (p == curOff || (wide && p + 1 == curOff)) { newCurAbs = out.size; newCurX = col + (curOff - p) }
            if (p == topOff || (wide && p + 1 == topOff)) newTop = out.size
            cur.chars[col] = if (ch[p] == WIDE_TAIL) ' '.code else ch[p]
            cur.styles[col] = st[p]
            if (wide) {
                cur.chars[col + 1] = WIDE_TAIL
                cur.styles[col + 1] = st[p + 1]
            }
            col += w
            p += w
        }
        out.add(cur)
        if (len > 0) lastContentNew = out.size - 1
    }
    lastContentNew = maxOf(lastContentNew, newCurAbs)
    // Breiter geworden: was der Bildschirm an Zeilen verlor, kommt aus dem Verlauf nach.
    val lost = (lastContentOld - topOld + 1) - (lastContentNew - newTop + 1)
    if (lost > 0) newTop -= minOf(lost, newTop)
    // Mehr Zeilen: aus dem Verlauf zurückholen.
    if (r > rows) newTop -= minOf(r - rows, newTop)
    // Weniger Zeilen: leere Zeilen unten fallen weg, sonst wandern obere in den Verlauf.
    if (r < rows) newTop = maxOf(newTop, minOf(newCurAbs, lastContentNew - r + 1))
    if (newCurAbs >= newTop + r) newTop = newCurAbs - r + 1
    if (newCurAbs < newTop) newTop = newCurAbs
    newTop = newTop.coerceIn(0, out.size)
    return ReflowedScreen(out, newTop, newCurX.coerceIn(0, c - 1), newCurAbs - newTop)
}
