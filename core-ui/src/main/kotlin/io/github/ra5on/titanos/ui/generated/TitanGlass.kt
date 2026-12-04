// Erzeugt von TitanOS/web/scripts/android-theme.mjs – nicht von Hand ändern.
// Quellen: web/src/app.css, web/src/ios.css, web/src/nordlicht.css, web/src/nordlicht-phone.css,
// web/src/lib/theme/themes.ts, web/src/routes/settings/appearance/+page.svelte,
// web/src/lib/desktop/DesktopIcon.svelte, web/src/lib/desktop/apps.ts,
// web/src/lib/components/phosphor.gen.ts (Phosphor Icons, MIT).
package io.github.ra5on.titanos.ui.generated

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Glas wie im Web 1.67 (Darstellung › Transparenz und Deckkraft): Werte und
 * Formeln aus themes.ts, nordlicht.css, nordlicht-phone.css und ios.css.
 * [glass] ist die gespeicherte Transparenz (0–90), [blur] die Unschärfe
 * (0–40) aus `/preferences › appearance`. Beide 0 heißt „Transparenz aus“
 * (feste Flächen, globalLook in themes.ts).
 */
object TitanGlass {
    // themes.ts: LIMITS und Werkseinstellung (Schalter „Transparenz“ an).
    const val GLASS_MIN = 0
    const val GLASS_MAX = 90
    const val GLASS_STEP = 5
    const val BLUR_MIN = 0
    const val BLUR_MAX = 40
    const val BLUR_STEP = 2
    const val DEFAULT_GLASS = 45
    const val DEFAULT_BLUR = 18

    // nordlicht.css: --nord-chrome, --nord-line, --nord-blur.
    /** Dunkler Glaston aller Flächen einer Handy-Seite (--nord-chrome ohne Deckkraft). */
    val darkTone = Color(0xFF132B35)
    /** Mindestdeckkraft des dunklen Glastons. */
    const val DARK_TONE_MIN_ALPHA = 0.55f
    /** Deckkraft des dunklen Glastons, wenn keine Darstellung gesetzt ist (--desk-alpha fehlt). */
    const val DARK_TONE_DEFAULT_ALPHA = 0.72f
    /** Linien um Glasflächen: Anteil der Textfarbe (--nord-line). */
    const val LINE = 0.17f
    /** Unschärfe, wenn keine Darstellung gesetzt ist (--desk-blur fehlt), in px = dp. */
    const val DEFAULT_BLUR_PX = 16f
    /** Sättigung hinter dem Glas (saturate). */
    const val SATURATION = 1.18f
    /** Feste Fläche statt des dunklen Glases bei „Transparenz reduzieren“ oder „mehr Kontrast“ (nordlicht-phone.css). */
    val reducedDarkTone = Color(0xFF182E37)

    // ios.css: Glas der Handy-Seiten.
    /** Helles Theme: die Fläche (--surface) zu diesem Anteil (--phone-glass). */
    const val LIGHT_SURFACE_ALPHA = 0.62f
    /** Knopf unter dem Finger auf dem Glas: Anteil der Textfarbe über --phone-glass. */
    const val GLASS_HOVER = 0.08f

    // themes.ts: Faktoren der Formeln.
    /** --desk-blur = round(blur × 1.2) px. */
    const val BLUR_FACTOR = 1.2f

    /** Transparenz aus: beide Werte 0 (themes.ts, globalLook). */
    fun isFlat(glass: Int, blur: Int): Boolean = glass == 0 && blur == 0

    /**
     * Deckkraft des eigenen Glases (deskAlpha in themes.ts): Menüs, Leisten,
     * Handy-Seiten. Bei „Transparenz aus“ 1.
     */
    fun deskAlpha(glass: Int, blur: Int, dark: Boolean): Float =
        if (isFlat(glass, blur)) 1f else max(1f - glass / 150f, if (dark) 0.45f else 0.55f)

    /**
     * Deckkraft der Kacheln (glassAlpha in themes.ts); auf einfarbigem
     * Hintergrund ohne Untergrenze.
     */
    fun tileAlpha(glass: Int, dark: Boolean, solidBackground: Boolean = false): Float {
        val alpha = 1f - glass / 100f
        return if (solidBackground) alpha else max(alpha, if (dark) 0.35f else 0.5f)
    }

    /** Unschärfe hinter dem Glas in dp (--desk-blur); 0 bei „Transparenz aus“. */
    fun blurDp(glass: Int, blur: Int): Int = if (isFlat(glass, blur)) 0 else (blur * BLUR_FACTOR).roundToInt()

    /** Android keeps contrast across the full opacity range. */
    fun lightToneAlpha(glass: Int): Float = (1f - glass / 200f).coerceIn(0.55f, 1f)

    fun darkToneAlpha(glass: Int, blur: Int): Float = max(DARK_TONE_MIN_ALPHA, deskAlpha(glass, blur, dark = true))

    /**
     * Der eine Glaston aller Flächen oben auf einer Handy-Seite (ios.css
     * --phone-glass): dunkel [darkTone], hell die Fläche je nach Regler. [reduced] für
     * „Transparenz reduzieren“ oder „mehr Kontrast“ des Systems. Bei
     * „Transparenz aus“ gibt es kein Glas: die feste Fläche (--surface).
     */
    fun pageGlass(colors: TitanColors, glass: Int, blur: Int, reduced: Boolean = false): Color = when {
        isFlat(glass, blur) -> colors.surface
        colors.dark && reduced -> reducedDarkTone
        colors.dark -> darkTone.copy(alpha = darkToneAlpha(glass, blur))
        reduced -> colors.surface
        else -> colors.surface.copy(alpha = lightToneAlpha(glass))
    }

    /**
     * Regler „Deckkraft“ (0 durchsichtig … 100 deckend) wie unter Darstellung
     * im Web: setzt Transparenz und Unschärfe.
     */
    fun fromOpacity(value: Int): Pair<Int, Int> {
        val v = value.coerceIn(0, 100)
        val glass = ((80f - 0.75f * v) / 5).roundToInt() * 5
        val blur = ((10f + 0.2f * v) / 2).roundToInt() * 2
        return glass.coerceIn(GLASS_MIN, GLASS_MAX) to blur.coerceIn(BLUR_MIN, BLUR_MAX)
    }

    /** Stellung des Reglers „Deckkraft“ zur gespeicherten Transparenz. */
    fun opacityOf(glass: Int): Int =
        (((80f - glass) / 0.75f / 5).roundToInt() * 5).coerceIn(0, 100)
}
