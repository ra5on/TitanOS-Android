package io.github.ra5on.titanos.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import com.kyant.backdrop.backdrops.layerBackdrop
import io.github.ra5on.titanos.ui.generated.TitanColors
import io.github.ra5on.titanos.ui.generated.TitanFonts

val LocalTitanColors = staticCompositionLocalOf { TitanColors.Graphit }

/** Schriftstufen der Entwürfe (Entwuerfe/116-android/lib.mjs, 1 px = 1 sp). Das Web hat höchstens 600. */
object TitanType {
    private val base = TextStyle(fontFamily = TitanFonts.sans, fontSize = 15.sp, lineHeight = 20.sp)
    val body = base
    val bodyMuted = base
    val rowTitle = base.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val rowSub = base.copy(fontSize = 13.5.sp, lineHeight = 18.sp)
    val small = base.copy(fontSize = 13.sp, lineHeight = 17.sp)
    val section = base.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.02.em)
    val topTitle = base.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val big = base.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em)
    val title = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
    val state = base.copy(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold)
    val button = base.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val nav = base.copy(fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    val appLabel = base.copy(fontSize = 13.sp, lineHeight = 15.6.sp, fontWeight = FontWeight.Medium, hyphens = Hyphens.None, lineBreak = LineBreak.Heading)
    val mono = TextStyle(fontFamily = TitanFonts.mono, fontSize = 19.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.06.em)
    val code = TextStyle(fontFamily = TitanFonts.mono, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = 0.2.em)
}

/**
 * TitanOS-Theme. Ohne [dark] gilt die Darstellung des Kontos und des Geräts
 * ([TitanAppearance]; ab Werk Graphit oder Hell wie das Handy). Mit [dark]
 * fest Graphit bzw. Hell (Vorschauen, Bildtests, eigene Themen darüber).
 */
@Composable
fun TitanTheme(dark: Boolean? = null, glass: Boolean? = null, content: @Composable () -> Unit) {
    val system = isSystemInDarkTheme()
    val context = androidx.compose.ui.platform.LocalContext.current
    val opaque = if (dark != null) {
        if (dark) TitanColors.Graphit else TitanColors.Hell
    } else {
        androidx.compose.runtime.remember { TitanAppearance.ensureLoaded(context); true }
        TitanAppearance.colors(system)
    }
    // 1.04 (PLAN §148 D): Transparenz wie im Web. Ohne [glass] gilt die Einstellung, aber nur für
    // die Darstellung des Kontos (Bildtests mit festem [dark] bleiben deckend, außer sie wollen Glas).
    val glassOn = glass ?: (dark == null && TitanGlass.on && !highContrast(context))
    val useWebDarkTone = (dark != null) || TitanAppearance.palette(system) == TitanAppearance.THEMES.getValue("graphit")
    val c = if (glassOn) TitanGlass.colors(opaque, useWebDarkTone = useWebDarkTone) else opaque
    val scale = if (dark == null) TitanAppearance.fontScale else 1f
    if (dark == null) {
        val view = LocalView.current
        if (!view.isInEditMode && Build.FINGERPRINT != "robolectric") {
            SideEffect {
                val window = context.findActivity()?.window ?: return@SideEffect
                WindowInsetsControllerCompat(window, view).apply {
                    isAppearanceLightStatusBars = !c.dark
                    isAppearanceLightNavigationBars = !c.dark
                }
            }
        }
    }
    val material = if (c.dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
            surface = c.surface, onSurface = c.text, onSurfaceVariant = c.muted, outline = c.border,
            surfaceContainer = c.surface, surfaceContainerLow = c.surface, surfaceContainerHigh = c.surface,
            error = c.statusError,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
            surface = c.surface, onSurface = c.text, onSurfaceVariant = c.muted, outline = c.border,
            surfaceContainer = c.surface, surfaceContainerLow = c.surface, surfaceContainerHigh = c.surface,
            error = c.dangerInk,
        )
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scaled = if (scale == 1f) density else androidx.compose.ui.unit.Density(density.density, density.fontScale * scale)
    CompositionLocalProvider(LocalTitanColors provides c, androidx.compose.ui.platform.LocalDensity provides scaled) {
        MaterialTheme(colorScheme = material) {
            if (!glassOn) {
                CompositionLocalProvider(LocalGlass provides null, content = content)
            } else {
                // Das Hintergrundbild unter jeder Seite; „Liquid“ bricht und verwischt es unter den Glasflächen.
                val effects = glassEffectsAvailable()
                val backdrop = if (effects) com.kyant.backdrop.backdrops.rememberLayerBackdrop() else null
                val info = androidx.compose.runtime.remember(backdrop, TitanGlass.liquid, TitanGlass.blur) {
                    GlassInfo(backdrop, TitanGlass.liquid, (TitanGlass.blur * 1.2f).dp, effects)
                }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                    io.github.ra5on.titanos.ui.components.Wallpaper(
                        c.dark,
                        androidx.compose.ui.Modifier.fillMaxSize().then(
                            if (backdrop != null) androidx.compose.ui.Modifier.layerBackdrop(backdrop) else androidx.compose.ui.Modifier,
                        ),
                    )
                    CompositionLocalProvider(LocalGlass provides info, content = content)
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return cur as? Activity
}

/** „Text mit hohem Kontrast“ des Systems: dann feste Flächen statt Glas (wie „Transparenz reduzieren“ im Web). */
private fun highContrast(context: android.content.Context): Boolean =
    runCatching { android.provider.Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false)

object Titan {
    val colors: TitanColors
        @Composable get() = LocalTitanColors.current
}

/**
 * Statusfarben für Text und Strichsymbole. Die Statusfarben des Webs sind für
 * dunkle Flächen gemacht; auf hellem Grund erreichen sie keine 4,5:1. Dort
 * gelten die Textfarben der Hinweise (--error-text, --warn-text, --ok-text).
 */
val io.github.ra5on.titanos.ui.generated.TitanColors.dangerInk get() = if (dark) statusError else errorText
val io.github.ra5on.titanos.ui.generated.TitanColors.warnInk get() = if (dark) statusWarn else warnText
val io.github.ra5on.titanos.ui.generated.TitanColors.okInk get() = if (dark) statusOk else okText
