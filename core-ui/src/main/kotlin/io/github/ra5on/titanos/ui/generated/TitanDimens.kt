// Erzeugt von TitanOS/web/scripts/android-theme.mjs – nicht von Hand ändern.
// Quellen: web/src/app.css, web/src/ios.css, web/src/nordlicht.css, web/src/nordlicht-phone.css,
// web/src/lib/theme/themes.ts, web/src/routes/settings/appearance/+page.svelte,
// web/src/lib/desktop/DesktopIcon.svelte, web/src/lib/desktop/apps.ts,
// web/src/lib/components/phosphor.gen.ts (Phosphor Icons, MIT).
package io.github.ra5on.titanos.ui.generated

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Radien, Abstände und Schriftstufen wie in app.css (1rem = 16sp). */
object TitanDimens {
    val radiusTile = 14.dp
    val radiusCtl = 10.dp
    val radiusSmall = 6.dp
    val radiusBar = 3.dp
    val space1 = 4.dp
    val space1_5 = 6.dp
    val space2 = 8.dp
    val space2_5 = 10.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 24.dp
    val pagePad = 20.dp
    val gap = 12.dp
    val tilePad = 16.dp
    val textXs = 11.sp
    val textSm = 12.sp
    val textBase = 13.sp
    val textMd = 14.sp
    val textLg = 16.sp
    val textXl = 22.sp

    // 1.68: iOS-Look (ios.css) und Glas (nordlicht.css), bei Radius-Skala 1.
    /** Gruppen, Karten und Blätter im iOS-Look (--ios-radius). */
    val radiusIos = 20.dp
    /**
     * --radius-tile, wie ios.css es setzt. [radiusTile] bleibt der Wert aus
     * app.css (14), damit sich bestehende Seiten erst mit dem Umbau ändern.
     */
    val radiusTileIos = 20.dp
    /** Eingabefelder (.field). */
    val radiusField = 12.dp
    /** Farbige Symbolkachel einer Zeile (.srow-ico) und ihr Radius. */
    val iosSymbolTile = 30.dp
    val iosSymbolTileRadius = 8.5.dp
    /** Glasflächen der Handy-Seiten (--nord-radius). */
    val radiusGlass = 18.dp
}
