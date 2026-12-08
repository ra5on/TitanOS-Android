package io.github.ra5on.titanos.vms.screen

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

internal class FramebufferGeometry(
    private val fw: Int, private val fh: Int,
    private val box: IntSize, private val pan: Offset, private val scale: Float,
) {
    fun origin(): Offset {
        val sc = scale
        val cw = fw * sc
        val ch = fh * sc
        val ox = if (cw <= box.width) (box.width - cw) / 2 else -pan.x.coerceIn(0f, cw - box.width)
        val oy = if (ch <= box.height) (box.height - ch) / 2 else -pan.y.coerceIn(0f, ch - box.height)
        return Offset(ox, oy)
    }
    fun toFb(p: Offset): Pair<Int, Int> {
        val o = origin()
        val sc = scale
        return ((p.x - o.x) / sc).toInt().coerceIn(0, max(0, fw - 1)) to ((p.y - o.y) / sc).toInt().coerceIn(0, max(0, fh - 1))
    }
    fun fbToBox(x: Float, y: Float): Offset {
        val o = origin()
        val sc = scale
        return Offset(o.x + x * sc, o.y + y * sc)
    }
}
