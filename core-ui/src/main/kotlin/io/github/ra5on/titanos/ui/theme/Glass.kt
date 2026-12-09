package io.github.ra5on.titanos.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import io.github.ra5on.titanos.ui.generated.TitanColors
import io.github.ra5on.titanos.ui.generated.TitanGlass as WebGlass
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Transparenz wie im Web 1.67 und „Liquid“ nach Vorbild Apple (PLAN §148 D,
 * Inhaber 01.12.2026: „wie die jetzt im web ist“, „einstellbar. wie liquid
 * glas von apple“, Fragerunde 2: „Liquid ab Werk“).
 *
 * Werte wie im Web (web/src/lib/theme/themes.ts, nordlicht*.css):
 * - Schalter „Transparenz“: an heißt glass 45 und blur 18, aus feste Flächen.
 * - Regler „Deckkraft“ 0 (durchsichtig) bis 100 (deckend): glass = 80 − 0,75·v,
 *   blur = 10 + 0,2·v.
 * - Deckkraft der Flächen max(1 − glass/150; 0,45 dunkel), am Handy dunkel der
 *   eine Glaston rgb(19 43 53) mit mindestens 0,55, hell mit einer Kontrastuntergrenze.
 *
 * Ab Werk folgt die App dem Konto (`/preferences › appearance` glass/blur);
 * je Gerät lässt sich alles überschreiben. „Liquid“ (nur App) macht die Flächen
 * klarer, bricht das Licht am Rand (Linse) und zeigt eine Lichtkante; ohne
 * Grafikeffekte (Testumgebung) bleiben Tönung und Kante.
 */
object TitanGlass {
    /** Gerät: "account" (wie das Konto, ab Werk), "on", "off". */
    val MODES = listOf("account", "on", "off")

    /** Gerät: "liquid" (ab Werk) oder "glass" (wie im Web). */
    val STYLES = listOf("liquid", "glass")

    var accountGlass by mutableFloatStateOf(45f)
    var accountBlur by mutableFloatStateOf(18f)
    var mode by mutableStateOf("account")

    /** Eigene Deckkraft dieses Geräts (0–100) oder −1: wie das Konto. */
    var level by mutableIntStateOf(-1)
    var style by mutableStateOf("liquid")

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = p.getString("glassMode", "account")?.takeIf { it in MODES } ?: "account"
        level = p.getInt("glassLevel", -1).coerceIn(-1, 100)
        style = p.getString("glassStyle", "liquid")?.takeIf { it in STYLES } ?: "liquid"
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("glassMode", mode).putInt("glassLevel", level).putString("glassStyle", style).apply()
    }

    fun fromAccount(a: JSONObject) {
        // Ältere Fassungen ohne die Felder: der Standard des Webs.
        accountGlass = a.optDouble("glass", WebGlass.DEFAULT_GLASS.toDouble()).toFloat().takeIf { it.isFinite() }?.coerceIn(WebGlass.GLASS_MIN.toFloat(), WebGlass.GLASS_MAX.toFloat()) ?: WebGlass.DEFAULT_GLASS.toFloat()
        accountBlur = a.optDouble("blur", WebGlass.DEFAULT_BLUR.toDouble()).toFloat().takeIf { it.isFinite() }?.coerceIn(WebGlass.BLUR_MIN.toFloat(), WebGlass.BLUR_MAX.toFloat()) ?: WebGlass.DEFAULT_BLUR.toFloat()
    }

    fun clear() {
        accountGlass = 45f; accountBlur = 18f; mode = "account"; level = -1; style = "liquid"
    }

    /** Ob Transparenz gilt (vor den Systemvorgaben wie hohem Kontrast). */
    val on: Boolean
        get() = when (mode) {
            "on" -> true
            "off" -> false
            else -> accountGlass > 0f || accountBlur > 0f
        }

    /** Die Stellung des Reglers „Deckkraft“ wie im Web (liquidOf). */
    val slider: Int
        get() = if (level >= 0) level else (((80f - accountGlass) / 0.75f / 5f).roundToInt() * 5).coerceIn(0, 100)

    val glass: Float get() = if (level >= 0) 80f - 0.75f * level else if (mode == "on" && accountGlass == 0f && accountBlur == 0f) 45f else accountGlass
    val blur: Float get() = if (level >= 0) 10f + 0.2f * level else if (mode == "on" && accountGlass == 0f && accountBlur == 0f) 18f else accountBlur
    val liquid: Boolean get() = style == "liquid"

    /** Deckkraft der Glasflächen: wie das Web, „Liquid“ etwas klarer. */
    fun alpha(dark: Boolean): Float {
        // Formeln und Werte aus dem Web (erzeugt von web/scripts/android-theme.mjs, ui/generated/TitanGlass.kt).
        if (glass == 0f || level == 100) return 1f
        val web = if (dark) WebGlass.darkToneAlpha(glass.roundToInt(), blur.roundToInt()) else WebGlass.lightToneAlpha(glass.roundToInt())
        return if (liquid) (web - 0.14f).coerceAtLeast(if (dark) 0.40f else 0.45f) else web
    }

    /** Die Theme-Farben mit Glas: Seiten durchsichtig, Flächen im einen Glaston, Linien und Felder als Tönung der Schrift. */
    fun colors(base: TitanColors, useWebDarkTone: Boolean = true): TitanColors {
        val a = alpha(base.dark)
        val tone = if (base.dark && useWebDarkTone) WebGlass.darkTone.copy(alpha = a) else base.surface.copy(alpha = a)
        return TitanColors(
            dark = base.dark, bg = Color.Transparent, surface = tone, header = tone,
            border = base.text.copy(alpha = 0.15f), text = base.text, muted = base.muted,
            track = base.text.copy(alpha = 0.12f), chip = base.text.copy(alpha = 0.10f),
            accent = base.accent, onAccent = base.onAccent,
            warnBg = base.warnBg.copy(alpha = 0.7f + 0.3f * a), warnBorder = base.warnBorder, warnText = base.warnText,
            errorBg = base.errorBg.copy(alpha = 0.7f + 0.3f * a), errorBorder = base.errorBorder, errorText = base.errorText,
            okBg = base.okBg.copy(alpha = 0.7f + 0.3f * a), okBorder = base.okBorder, okText = base.okText,
        )
    }

    private const val PREFS = "titan-appearance"
}

/** Was eine Glasfläche zum Zeichnen braucht; null: feste Flächen. */
class GlassInfo(val backdrop: LayerBackdrop?, val liquid: Boolean, val blur: Dp, val effects: Boolean)

val LocalGlass = staticCompositionLocalOf<GlassInfo?> { null }

/** Echte Unschärfe und Lichtbrechung gibt es ab Android 13 (AGSL) und nicht in der Testumgebung. */
internal fun glassEffectsAvailable(): Boolean = Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric"

/**
 * Eine Fläche aus Glas: Karte, Gruppe, Leiste, Kopf, Blatt. Ohne Transparenz
 * deckend mit Rahmen wie bisher. Mit Transparenz der Glaston; „Liquid“ mit
 * Unschärfe, Linse am Rand und Lichtkante über dem Hintergrundbild.
 */
fun Modifier.glassSurface(shape: Shape, color: Color? = null, outline: Boolean = true): Modifier = composed {
    val c = Titan.colors
    val glass = LocalGlass.current
    val tone = color ?: c.surface
    fun Modifier.edge(color: Color) = if (outline) border(1.dp, color, shape) else this
    when {
        glass == null || tone.alpha >= 0.999f -> clip(shape).background(tone).edge(c.border)
        glass.liquid && glass.effects && glass.backdrop != null -> {
            val px = with(LocalDensity.current) { glass.blur.toPx() }
            val lensH = with(LocalDensity.current) { 14.dp.toPx() }
            val lensA = with(LocalDensity.current) { 28.dp.toPx() }
            drawBackdrop(
                backdrop = glass.backdrop,
                shape = { shape },
                shadow = { null },
                effects = {
                    vibrancy()
                    blur(px)
                    lens(lensH, lensA)
                },
                onDrawSurface = { drawRect(tone) },
            ).clip(shape).edge(if (c.dark) Color.White.copy(alpha = .14f) else c.border)
        }
        !glass.liquid && glass.effects && glass.backdrop != null -> {
            val px = with(LocalDensity.current) { glass.blur.toPx() }
            drawBackdrop(
                backdrop = glass.backdrop,
                shape = { shape },
                highlight = { null },
                shadow = { null },
                effects = {
                    colorControls(saturation = WebGlass.SATURATION)
                    blur(px)
                },
                onDrawSurface = { drawRect(tone) },
            ).clip(shape).edge(c.border)
        }
        glass.liquid -> clip(shape).background(tone).liquidRim(c.dark).edge(Color.White.copy(alpha = if (c.dark) .22f else .65f))
        else -> clip(shape).background(tone).edge(c.border)
    }
}

/** Licht von oben wie auf einer Glasscheibe (wenn die Linse nicht gezeichnet werden kann). */
private fun Modifier.liquidRim(dark: Boolean): Modifier = drawWithContent {
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) .10f else .30f), Color.Transparent), endY = size.height * .5f))
    drawContent()
}

@Composable
internal fun glassBlurDp(): Dp = (TitanGlass.blur * 1.2f).dp
