package io.github.ra5on.titanos.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.max

/**
 * Das Hintergrundbild „Welle“ des Webs (web/src/lib/desktop/wallpapers.ts,
 * Standard am Handy), gezeichnet statt als Bilddatei: Grundfarbe, Schein oben
 * rechts, drei Wellen und zwei feine Linien, hell und dunkel. Wie im Web
 * „slice“: füllt die Fläche, mittig beschnitten. Liegt unter allen Seiten,
 * wenn Transparenz an ist (PLAN §148 D).
 */
@Composable
fun Wallpaper(dark: Boolean, modifier: Modifier = Modifier) {
    val p = if (dark) WAVE_DARK else WAVE_LIGHT
    val paths = remember { WAVE_PATHS.map { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier) {
        val s = max(size.width / 1600f, size.height / 1000f)
        val dx = (size.width - 1600f * s) / 2f
        val dy = (size.height - 1000f * s) / 2f
        drawRect(p[0])
        translate(dx, dy) {
            scale(s, s, pivot = Offset.Zero) {
                // radialGradient cx .72 cy .3 r .75 (des Bildes): Schein in der Farbe „glow“.
                drawRect(Brush.radialGradient(listOf(p[3].copy(alpha = .5f), p[0].copy(alpha = 0f)), center = Offset(1152f, 300f), radius = 1200f), size = androidx.compose.ui.geometry.Size(1600f, 1000f))
                drawPath(paths[0], p[1], alpha = .9f)
                drawPath(paths[1], p[2], alpha = .6f)
                drawPath(paths[2], p[0], alpha = .5f)
                drawPath(paths[3], p[4].copy(alpha = .35f), style = Stroke(2f))
                drawPath(paths[4], p[4].copy(alpha = .25f), style = Stroke(2f))
            }
        }
    }
}

// base, deep, mid, glow, line wie PALETTES.wave im Web.
private val WAVE_DARK = listOf(Color(0xFF060B18), Color(0xFF0A1530), Color(0xFF16336B), Color(0xFF2A5BB0), Color(0xFF7FB0FF))
private val WAVE_LIGHT = listOf(Color(0xFFE9F1FF), Color(0xFFCFE1FF), Color(0xFF8FB8F5), Color(0xFF5C8FE0), Color(0xFFFFFFFF))
private val WAVE_PATHS = listOf(
    "M-100 820C250 620 420 300 760 260s620 160 960 20V1100H-100Z",
    "M-100 900C300 760 560 520 900 520s520 240 800 120V1100H-100Z",
    "M300 1100C420 820 700 640 1000 660s460 200 700 60V1100Z",
    "M-100 820C250 620 420 300 760 260s620 160 960 20",
    "M-100 900C300 760 560 520 900 520s520 240 800 120",
)
