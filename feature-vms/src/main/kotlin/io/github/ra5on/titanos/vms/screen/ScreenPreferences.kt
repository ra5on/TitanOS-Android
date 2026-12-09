package io.github.ra5on.titanos.vms.screen

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.max

/** Anzeige wie im Web: einpassen, Auflösung der VM anpassen, 100 % mit Verschieben. */
enum class ScaleMode(val key: String) { Scale("scale"), Remote("remote"), Full("full") }

/** Finger als Trackpad mit Zeiger oder direkt an der Stelle (vnc-input.ts). */
enum class PointerMode(val key: String) { Trackpad("trackpad"), Direct("direct") }

/** Einstellungen des Bildschirms, auf diesem Gerät gespeichert (wie localStorage im Web). */
class ScreenPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("vms_screen", Context.MODE_PRIVATE)
    var mode: ScaleMode
        get() = ScaleMode.entries.firstOrNull { it.key == prefs.getString("mode", null) } ?: ScaleMode.Scale
        set(v) = prefs.edit().putString("mode", v.key).apply()
    var pointer: PointerMode
        get() = if (prefs.getString("pointer", null) == "direct") PointerMode.Direct else PointerMode.Trackpad
        set(v) = prefs.edit().putString("pointer", v.key).apply()
    var factor: Float
        get() = prefs.getFloat("factor", 1f)
        set(v) = prefs.edit().putFloat("factor", v).apply()
    var keyBar: Boolean
        get() = prefs.getBoolean("keybar", true)
        set(v) = prefs.edit().putBoolean("keybar", v).apply()
    var naturalScroll: Boolean
        get() = prefs.getBoolean("natural", true)
        set(v) = prefs.edit().putBoolean("natural", v).apply()
    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()
}

/** Gehaltene Umschalter der Tastenleiste für die nächste Taste. */
data class Mods(val ctrl: Boolean = false, val alt: Boolean = false, val win: Boolean = false) {
    val any: Boolean get() = ctrl || alt || win
}

/** Tastenkombinationen, die Handy oder NAS sonst für sich behielten (KEYS in vm-page.ts). */
internal val COMBOS: List<Pair<String, List<Int>>> = listOf(
    "Ctrl+Alt+Delete" to listOf(Keysyms.CONTROL, Keysyms.ALT, Keysyms.DELETE),
    "Ctrl+Alt+⌫" to listOf(Keysyms.CONTROL, Keysyms.ALT, Keysyms.BACKSPACE),
) + listOf(1, 2, 3, 7).map { n -> "Ctrl+Alt+F$n" to listOf(Keysyms.CONTROL, Keysyms.ALT, Keysyms.f(n)) } + listOf(
    "Alt+Tab" to listOf(Keysyms.ALT, Keysyms.TAB),
    "Alt+F4" to listOf(Keysyms.ALT, Keysyms.f(4)),
    "Win" to listOf(Keysyms.SUPER),
    "Print" to listOf(Keysyms.PRINT),
)

/** Trackpad: schnelle Bewegung bewegt den Zeiger weiter (accelerate im Web). */
fun accelerate(delta: Float, dtMs: Long): Float {
    val speed = abs(delta) / max(dtMs, 1L)
    val factor = if (speed < 0.2f) 1f else if (speed < 0.8f) 1.6f else 2.4f
    return delta * factor
}
