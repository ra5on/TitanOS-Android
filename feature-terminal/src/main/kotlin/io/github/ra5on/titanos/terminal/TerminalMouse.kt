package io.github.ra5on.titanos.terminal

import io.github.ra5on.titanos.terminal.TermEmulator.MouseAction

internal fun encodeMouse(
    mode: Int, mouseSgr: Boolean, cols: Int, rows: Int, button: Int, col: Int, row: Int,
    action: MouseAction, shift: Boolean, alt: Boolean, ctrl: Boolean,
): ByteArray? {
    if (mode == 0) return null
    val wheel = button >= 64
    when (action) {
        MouseAction.Release -> if (mode == 9 || wheel) return null
        MouseAction.Motion -> if (mode == 9 || mode == 1000 || (mode == 1002 && button == 3)) return null
        MouseAction.Press -> {}
    }
    var cb = button
    if (mode != 9) {
        if (shift) cb += 4
        if (alt) cb += 8
        if (ctrl) cb += 16
    }
    if (action == MouseAction.Motion) cb += 32
    val x = col.coerceIn(0, cols - 1) + 1
    val y = row.coerceIn(0, rows - 1) + 1
    if (mouseSgr) return "\u001b[<$cb;$x;$y${if (action == MouseAction.Release) 'm' else 'M'}".toByteArray(Charsets.US_ASCII)
    if (x > 223 || y > 223) return null
    val b = if (action == MouseAction.Release) 3 or (cb and 0b11100) else cb
    return byteArrayOf(0x1b, '['.code.toByte(), 'M'.code.toByte(), (32 + b).toByte(), (32 + x).toByte(), (32 + y).toByte())
}
