// Erzeugt von TitanOS/web/scripts/android-theme.mjs – nicht von Hand ändern.
// Quellen: web/src/app.css, web/src/ios.css, web/src/nordlicht.css, web/src/nordlicht-phone.css,
// web/src/lib/theme/themes.ts, web/src/routes/settings/appearance/+page.svelte,
// web/src/lib/desktop/DesktopIcon.svelte, web/src/lib/desktop/apps.ts,
// web/src/lib/components/phosphor.gen.ts (Phosphor Icons, MIT).
package io.github.ra5on.titanos.ui.generated

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Programmsymbole wie am Arbeitsplatz (DesktopIcon.svelte): seit 1.42 die
 * Phosphor-Symbole (fill, MIT) des Webs, weiß auf dem Verlauf, auf dem
 * Verlauf „grey“ dunkel; der Agent mit eigenem Symbol, Einzelheiten in
 * der dunkleren Verlaufsfarbe [c]. Jedes Symbol wird wie bisher auf 0.58 der
 * Kachel gezeichnet; die Phosphor-Symbole sind darin so groß wie im Web
 * (0.6 der Kachel).
 */
object ProgramGlyphs {
    val names: List<String> = listOf("files", "shares", "storage", "docker", "vm", "lxc", "store", "backup", "nvr", "mail", "calendar", "contacts", "notes", "agent", "monitor", "logs", "planner", "terminal", "users", "shield", "account", "settings", "overview", "screen", "updates", "photos", "bell")

    /** Symbole aus Phosphor (die übrigen sind eigene Zeichnungen). */
    val phosphor: Set<String> = setOf("files", "shares", "storage", "docker", "vm", "lxc", "store", "backup", "nvr", "mail", "calendar", "contacts", "notes", "monitor", "logs", "planner", "terminal", "users", "shield", "account", "settings", "overview", "screen", "updates", "photos", "bell")

    /** Das Web zeichnet bei diesem Symbol Wochentag und Tag statt des Symbols. */
    const val DATED = "calendar"

    /** Farbe der Phosphor-Symbole auf dem hellen Verlauf „grey“. */
    val lightInk = Color(0xFF2B3440)

    /** Vergrößerung der Phosphor-Symbole (0.6 / 0.58). */
    const val PHOSPHOR_SCALE = 1.0345f

    /** Symbol zum Verlauf mit der dunkleren Farbe [c]; „grey“ erkennt es an [c]. */
    fun vector(name: String, c: Color): ImageVector? =
        vector(name, c, light = c == ProgramGradients.of("grey").second)

    /** Symbol; [light] für den hellen Verlauf „grey“ (dunkle Phosphor-Symbole). */
    fun vector(name: String, c: Color, light: Boolean): ImageVector? {
        val ink = if (light) lightInk else Color.White
        return when (name) {
            "files" -> files(ink)
            "shares" -> shares(ink)
            "storage" -> storage(ink)
            "docker" -> docker(ink)
            "vm" -> vm(ink)
            "lxc" -> lxc(ink)
            "store" -> store(ink)
            "backup" -> backup(ink)
            "nvr" -> nvr(ink)
            "mail" -> mail(ink)
            "calendar" -> calendar(ink)
            "contacts" -> contacts(ink)
            "notes" -> notes(ink)
            "agent" -> agent(c)
            "monitor" -> monitor(ink)
            "logs" -> logs(ink)
            "planner" -> planner(ink)
            "terminal" -> terminal(ink)
            "users" -> users(ink)
            "shield" -> shield(ink)
            "account" -> account(ink)
            "settings" -> settings(ink)
            "overview" -> overview(ink)
            "screen" -> screen(ink)
            "updates" -> updates(ink)
            "photos" -> photos(ink)
            "bell" -> bell(ink)
            else -> null
        }
    }

    private fun agent(c: Color): ImageVector = ImageVector.Builder("agent", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = addPathNodes("M8.3 12A3.7 3.7 0 1 0 15.7 12A3.7 3.7 0 1 0 8.3 12Z"),
            fill = SolidColor(Color(0xFFF2915F)),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
        )
        addPath(
            pathData = addPathNodes("M9.5 10.7A1.3 1.3 0 1 0 12.1 10.7A1.3 1.3 0 1 0 9.5 10.7Z"),
            fill = SolidColor(Color(0xFFFFD9BF)),
            fillAlpha = 0.8f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
        )
        addPath(
            pathData = addPathNodes("M12 5.2a6.8 6.8 0 0 1 6.4 4.5M12 18.8a6.8 6.8 0 0 1-6.4-4.5"),
            fill = null,
            fillAlpha = 1f,
            stroke = SolidColor(Color(0xFFE07A4C)),
            strokeAlpha = 1f,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Miter,
        )
        addPath(
            pathData = addPathNodes("M20.3 12a8.3 8.3 0 0 1-2.4 5.9M3.7 12a8.3 8.3 0 0 1 2.4-5.9"),
            fill = null,
            fillAlpha = 1f,
            stroke = SolidColor(Color(0xFFE07A4C)),
            strokeAlpha = 0.6f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Miter,
        )
    }.build()

    private fun files(ink: Color): ImageVector = ImageVector.Builder("files", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M232,88V200.89A15.13,15.13,0,0,1,216.89,216H40a16,16,0,0,1-16-16V64A16,16,0,0,1,40,48H93.33a16.12,16.12,0,0,1,9.6,3.2L130.67,72H216A16,16,0,0,1,232,88Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun shares(ink: Color): ImageVector = ImageVector.Builder("shares", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M212,200a36,36,0,1,1-69.85-12.25l-53-34.05a36,36,0,1,1,0-51.4l53-34a36.09,36.09,0,1,1,8.67,13.45l-53,34.05a36,36,0,0,1,0,24.5l53,34.05A36,36,0,0,1,212,200Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun storage(ink: Color): ImageVector = ImageVector.Builder("storage", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,40H48A16,16,0,0,0,32,56v48a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V56A16,16,0,0,0,208,40ZM180,92a12,12,0,1,1,12-12A12,12,0,0,1,180,92Z"), fill = SolidColor(ink))
            addPath(pathData = addPathNodes("M208,136H48a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V152A16,16,0,0,0,208,136Zm-28,52a12,12,0,1,1,12-12A12,12,0,0,1,180,188Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun docker(ink: Color): ImageVector = ImageVector.Builder("docker", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M223.68,66.15,135.68,18a15.88,15.88,0,0,0-15.36,0l-88,48.17a16,16,0,0,0-8.32,14v95.64a16,16,0,0,0,8.32,14l88,48.17a15.88,15.88,0,0,0,15.36,0l88-48.17a16,16,0,0,0,8.32-14V80.18A16,16,0,0,0,223.68,66.15ZM128,120,47.65,76,128,32l80.35,44Zm8,99.64V133.83l80-43.78v85.76Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun vm(ink: Color): ImageVector = ImageVector.Builder("vm", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,40H48A24,24,0,0,0,24,64V176a24,24,0,0,0,24,24h72v16H96a8,8,0,0,0,0,16h64a8,8,0,0,0,0-16H136V200h72a24,24,0,0,0,24-24V64A24,24,0,0,0,208,40Zm0,144H48a8,8,0,0,1-8-8V160H216v16A8,8,0,0,1,208,184Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun lxc(ink: Color): ImageVector = ImageVector.Builder("lxc", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M104,152V104h48v48ZM32,53v95a4,4,0,0,0,4,4H88V99.31L38.83,50.14A4,4,0,0,0,32,53Zm188,51H168v52.69l49.17,49.17A4,4,0,0,0,224,203V108A4,4,0,0,0,220,104ZM152,36a4,4,0,0,0-4-4H53a4,4,0,0,0-2.83,6.83L99.31,88H152Zm60.49,45.17L174.83,43.51A4,4,0,0,0,168,46.34V88h41.66A4,4,0,0,0,212.49,81.17ZM156.69,168H104v52a4,4,0,0,0,4,4h95a4,4,0,0,0,2.83-6.83ZM43.51,174.83l37.66,37.66A4,4,0,0,0,88,209.66V168H46.34A4,4,0,0,0,43.51,174.83Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun store(ink: Color): ImageVector = ImageVector.Builder("store", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M231.69,93.81,217.35,43.6A16.07,16.07,0,0,0,202,32H54A16.07,16.07,0,0,0,38.65,43.6L24.31,93.81A7.94,7.94,0,0,0,24,96v16a40,40,0,0,0,16,32v72a8,8,0,0,0,8,8H208a8,8,0,0,0,8-8V144a40,40,0,0,0,16-32V96A7.94,7.94,0,0,0,231.69,93.81ZM88,112a24,24,0,0,1-35.12,21.26,7.88,7.88,0,0,0-1.82-1.06A24,24,0,0,1,40,112v-8H88Zm64,0a24,24,0,0,1-48,0v-8h48Zm64,0a24,24,0,0,1-11.07,20.2,8.08,8.08,0,0,0-1.8,1.05A24,24,0,0,1,168,112v-8h48Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun backup(ink: Color): ImageVector = ImageVector.Builder("backup", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M224,128A96,96,0,0,1,62.11,197.82a8,8,0,1,1,11-11.64A80,80,0,1,0,71.43,71.43C67.9,75,64.58,78.51,61.35,82L77.66,98.34A8,8,0,0,1,72,112H32a8,8,0,0,1-8-8V64a8,8,0,0,1,13.66-5.66L50,70.7c3.22-3.49,6.54-7,10.06-10.55A96,96,0,0,1,224,128ZM128,72a8,8,0,0,0-8,8v48a8,8,0,0,0,3.88,6.86l40,24a8,8,0,1,0,8.24-13.72L136,123.47V80A8,8,0,0,0,128,72Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun nvr(ink: Color): ImageVector = ImageVector.Builder("nvr", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M248,136a8,8,0,0,0-8,8v16H195.31L177,141.66l50.34-50.35a16,16,0,0,0,0-22.62L189.66,31h0L171.31,12.69a16,16,0,0,0-22.63,0L2.92,158.94A10,10,0,0,0,10,176H49.37l35.32,35.31a16,16,0,0,0,22.62,0L165.66,153,184,171.31A15.86,15.86,0,0,0,195.31,176H240v16a8,8,0,0,0,16,0V144A8,8,0,0,0,248,136ZM160,24l12.69,12.69L49.37,160H24.46Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun mail(ink: Color): ImageVector = ImageVector.Builder("mail", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M224,48H32a8,8,0,0,0-8,8V192a16,16,0,0,0,16,16H216a16,16,0,0,0,16-16V56A8,8,0,0,0,224,48Zm-8,144H40V74.19l82.59,75.71a8,8,0,0,0,10.82,0L216,74.19V192Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun calendar(ink: Color): ImageVector = ImageVector.Builder("calendar", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,32H184V24a8,8,0,0,0-16,0v8H88V24a8,8,0,0,0-16,0v8H48A16,16,0,0,0,32,48V208a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V48A16,16,0,0,0,208,32Zm0,48H48V48H72v8a8,8,0,0,0,16,0V48h80v8a8,8,0,0,0,16,0V48h24Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun contacts(ink: Color): ImageVector = ImageVector.Builder("contacts", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M160,112a24,24,0,1,1-24-24A24,24,0,0,1,160,112Zm64-72V216a16,16,0,0,1-16,16H64a16,16,0,0,1-16-16V192H32a8,8,0,0,1,0-16H48V136H32a8,8,0,0,1,0-16H48V80H32a8,8,0,0,1,0-16H48V40A16,16,0,0,1,64,24H208A16,16,0,0,1,224,40ZM190.4,163.2A67.88,67.88,0,0,0,163,141.51a40,40,0,1,0-53.94,0A67.88,67.88,0,0,0,81.6,163.2a8,8,0,1,0,12.8,9.6,52,52,0,0,1,83.2,0,8,8,0,1,0,12.8-9.6Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun notes(ink: Color): ImageVector = ImageVector.Builder("notes", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,32H184V24a8,8,0,0,0-16,0v8H136V24a8,8,0,0,0-16,0v8H88V24a8,8,0,0,0-16,0v8H48a8,8,0,0,0-8,8V200a32,32,0,0,0,32,32H184a32,32,0,0,0,32-32V40A8,8,0,0,0,208,32ZM120,56a8,8,0,0,1,16,0v8a8,8,0,0,1-16,0ZM80,72a8,8,0,0,1-8-8V56a8,8,0,0,1,16,0v8A8,8,0,0,1,80,72Zm80,96H96a8,8,0,0,1,0-16h64a8,8,0,0,1,0,16Zm0-32H96a8,8,0,0,1,0-16h64a8,8,0,0,1,0,16Zm24-72a8,8,0,0,1-16,0V56a8,8,0,0,1,16,0Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun monitor(ink: Color): ImageVector = ImageVector.Builder("monitor", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M216,40H40A16,16,0,0,0,24,56V200a16,16,0,0,0,16,16H216a16,16,0,0,0,16-16V56A16,16,0,0,0,216,40ZM200,192H56a8,8,0,0,1-8-8V72a8,8,0,0,1,16,0v76.69l34.34-34.35a8,8,0,0,1,11.32,0L128,132.69,172.69,88H144a8,8,0,0,1,0-16h48a8,8,0,0,1,8,8v48a8,8,0,0,1-16,0V99.31l-50.34,50.35a8,8,0,0,1-11.32,0L104,131.31l-40,40V176H200a8,8,0,0,1,0,16Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun logs(ink: Color): ImageVector = ImageVector.Builder("logs", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M220.8,169.6A8,8,0,0,0,216,168h-8V64a32,32,0,0,0-32-32H40A32,32,0,0,0,8,64C8,77.61,18.05,85.54,19.2,86.4h0A7.89,7.89,0,0,0,24,88a8,8,0,0,0,4.87-14.33h0C28.83,73.62,24,69.74,24,64a16,16,0,0,1,32,0V192a32,32,0,0,0,32,32H200a32,32,0,0,0,32-32C232,178.39,222,170.46,220.8,169.6ZM104,96h64a8,8,0,0,1,0,16H104a8,8,0,0,1,0-16Zm-8,40a8,8,0,0,1,8-8h64a8,8,0,0,1,0,16H104A8,8,0,0,1,96,136Zm104,72H107.71A31.82,31.82,0,0,0,112,192a26.92,26.92,0,0,0-1.21-8h102a12.58,12.58,0,0,1,3.23,8A16,16,0,0,1,200,208Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun planner(ink: Color): ImageVector = ImageVector.Builder("planner", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,32H184V24a8,8,0,0,0-16,0v8H88V24a8,8,0,0,0-16,0v8H48A16,16,0,0,0,32,48V208a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V48A16,16,0,0,0,208,32ZM169.66,133.66l-48,48a8,8,0,0,1-11.32,0l-24-24a8,8,0,0,1,11.32-11.32L116,164.69l42.34-42.35a8,8,0,0,1,11.32,11.32ZM48,80V48H72v8a8,8,0,0,0,16,0V48h80v8a8,8,0,0,0,16,0V48h24V80Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun terminal(ink: Color): ImageVector = ImageVector.Builder("terminal", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M216,40H40A16,16,0,0,0,24,56V200a16,16,0,0,0,16,16H216a16,16,0,0,0,16-16V56A16,16,0,0,0,216,40Zm-91,94.25-40,32a8,8,0,1,1-10-12.5L107.19,128,75,102.25a8,8,0,1,1,10-12.5l40,32a8,8,0,0,1,0,12.5ZM176,168H136a8,8,0,0,1,0-16h40a8,8,0,0,1,0,16Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun users(ink: Color): ImageVector = ImageVector.Builder("users", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M64.12,147.8a4,4,0,0,1-4,4.2H16a8,8,0,0,1-7.8-6.17,8.35,8.35,0,0,1,1.62-6.93A67.79,67.79,0,0,1,37,117.51a40,40,0,1,1,66.46-35.8,3.94,3.94,0,0,1-2.27,4.18A64.08,64.08,0,0,0,64,144C64,145.28,64,146.54,64.12,147.8Zm182-8.91A67.76,67.76,0,0,0,219,117.51a40,40,0,1,0-66.46-35.8,3.94,3.94,0,0,0,2.27,4.18A64.08,64.08,0,0,1,192,144c0,1.28,0,2.54-.12,3.8a4,4,0,0,0,4,4.2H240a8,8,0,0,0,7.8-6.17A8.33,8.33,0,0,0,246.17,138.89Zm-89,43.18a48,48,0,1,0-58.37,0A72.13,72.13,0,0,0,65.07,212,8,8,0,0,0,72,224H184a8,8,0,0,0,6.93-12A72.15,72.15,0,0,0,157.19,182.07Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun shield(ink: Color): ImageVector = ImageVector.Builder("shield", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M208,40H48A16,16,0,0,0,32,56v56c0,52.72,25.52,84.67,46.93,102.19,23.06,18.86,46,25.26,47,25.53a8,8,0,0,0,4.2,0c1-.27,23.91-6.67,47-25.53C198.48,196.67,224,164.72,224,112V56A16,16,0,0,0,208,40Zm-34.32,69.66-56,56a8,8,0,0,1-11.32,0l-24-24a8,8,0,0,1,11.32-11.32L112,148.69l50.34-50.35a8,8,0,0,1,11.32,11.32Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun account(ink: Color): ImageVector = ImageVector.Builder("account", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M172,120a44,44,0,1,1-44-44A44.05,44.05,0,0,1,172,120Zm60,8A104,104,0,1,1,128,24,104.11,104.11,0,0,1,232,128Zm-16,0a88.09,88.09,0,0,0-91.47-87.93C77.43,41.89,39.87,81.12,40,128.25a87.65,87.65,0,0,0,22.24,58.16A79.71,79.71,0,0,1,84,165.1a4,4,0,0,1,4.83.32,59.83,59.83,0,0,0,78.28,0,4,4,0,0,1,4.83-.32,79.71,79.71,0,0,1,21.79,21.31A87.62,87.62,0,0,0,216,128Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun settings(ink: Color): ImageVector = ImageVector.Builder("settings", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M237.94,107.21a8,8,0,0,0-3.89-5.4l-29.83-17-.12-33.62a8,8,0,0,0-2.83-6.08,111.91,111.91,0,0,0-36.72-20.67,8,8,0,0,0-6.46.59L128,41.85,97.88,25a8,8,0,0,0-6.47-.6A111.92,111.92,0,0,0,54.73,45.15a8,8,0,0,0-2.83,6.07l-.15,33.65-29.83,17a8,8,0,0,0-3.89,5.4,106.47,106.47,0,0,0,0,41.56,8,8,0,0,0,3.89,5.4l29.83,17,.12,33.63a8,8,0,0,0,2.83,6.08,111.91,111.91,0,0,0,36.72,20.67,8,8,0,0,0,6.46-.59L128,214.15,158.12,231a7.91,7.91,0,0,0,3.9,1,8.09,8.09,0,0,0,2.57-.42,112.1,112.1,0,0,0,36.68-20.73,8,8,0,0,0,2.83-6.07l.15-33.65,29.83-17a8,8,0,0,0,3.89-5.4A106.47,106.47,0,0,0,237.94,107.21ZM128,168a40,40,0,1,1,40-40A40,40,0,0,1,128,168Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun overview(ink: Color): ImageVector = ImageVector.Builder("overview", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M120,56v48a16,16,0,0,1-16,16H56a16,16,0,0,1-16-16V56A16,16,0,0,1,56,40h48A16,16,0,0,1,120,56Zm80-16H152a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V56A16,16,0,0,0,200,40Zm-96,96H56a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V152A16,16,0,0,0,104,136Zm96,0H152a16,16,0,0,0-16,16v48a16,16,0,0,0,16,16h48a16,16,0,0,0,16-16V152A16,16,0,0,0,200,136Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun screen(ink: Color): ImageVector = ImageVector.Builder("screen", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M168,224a8,8,0,0,1-8,8H96a8,8,0,0,1,0-16h64A8,8,0,0,1,168,224ZM232,64V176a24,24,0,0,1-24,24H48a24,24,0,0,1-24-24V64A24,24,0,0,1,48,40H208A24,24,0,0,1,232,64Zm-68,56a8,8,0,0,0-3.41-6.55l-40-28A8,8,0,0,0,108,92v56a8,8,0,0,0,12.59,6.55l40-28A8,8,0,0,0,164,120Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun updates(ink: Color): ImageVector = ImageVector.Builder("updates", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M224,48V96a8,8,0,0,1-8,8H168a8,8,0,0,1-5.66-13.66L180.65,72a79.48,79.48,0,0,0-54.72-22.09h-.45A79.52,79.52,0,0,0,69.59,72.71,8,8,0,0,1,58.41,61.27,96,96,0,0,1,192,60.7l18.36-18.36A8,8,0,0,1,224,48ZM186.41,183.29A80,80,0,0,1,75.35,184l18.31-18.31A8,8,0,0,0,88,152H40a8,8,0,0,0-8,8v48a8,8,0,0,0,13.66,5.66L64,195.3a95.42,95.42,0,0,0,66,26.76h.53a95.36,95.36,0,0,0,67.07-27.33,8,8,0,0,0-11.18-11.44Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun photos(ink: Color): ImageVector = ImageVector.Builder("photos", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M216,40H40A16,16,0,0,0,24,56V200a16,16,0,0,0,16,16H216a16,16,0,0,0,16-16V56A16,16,0,0,0,216,40ZM156,88a12,12,0,1,1-12,12A12,12,0,0,1,156,88Zm60,112H40V160.69l46.34-46.35a8,8,0,0,1,11.32,0h0L165,181.66a8,8,0,0,0,11.32-11.32l-17.66-17.65L173,138.34a8,8,0,0,1,11.31,0L216,170.07V200Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()

    private fun bell(ink: Color): ImageVector = ImageVector.Builder("bell", 24.dp, 24.dp, 256f, 256f).apply {
        addGroup(pivotX = 128f, pivotY = 128f, scaleX = PHOSPHOR_SCALE, scaleY = PHOSPHOR_SCALE)
            addPath(pathData = addPathNodes("M221.8,175.94C216.25,166.38,208,139.33,208,104a80,80,0,1,0-160,0c0,35.34-8.26,62.38-13.81,71.94A16,16,0,0,0,48,200H88.81a40,40,0,0,0,78.38,0H208a16,16,0,0,0,13.8-24.06ZM128,216a24,24,0,0,1-22.62-16h45.24A24,24,0,0,1,128,216Z"), fill = SolidColor(ink))
        clearGroup()
    }.build()
}

/** Verläufe der Programmsymbole (GRADIENTS): hell oben links, dunkel unten rechts. */
object ProgramGradients {
    val all: Map<String, Pair<Color, Color>> = mapOf(
        "blue" to (Color(0xFF5AA9FF) to Color(0xFF1F6FE0)),
        "teal" to (Color(0xFF36D1C4) to Color(0xFF0E8F9A)),
        "green" to (Color(0xFF4FD67A) to Color(0xFF1B9A4B)),
        "orange" to (Color(0xFFFFB547) to Color(0xFFF07A1A)),
        "violet" to (Color(0xFFA78BFA) to Color(0xFF6D3FE0)),
        "grey" to (Color(0xFFE8ECF1) to Color(0xFFA4B0BD)),
        "dark" to (Color(0xFF4A5563) to Color(0xFF1F2730)),
        "red" to (Color(0xFFFF7A7A) to Color(0xFFE0393E)),
        "yellow" to (Color(0xFFFFD84D) to Color(0xFFF0A91A)),
        "pink" to (Color(0xFFFF8FC7) to Color(0xFFE0479A)),
        "ember" to (Color(0xFF2C1F18) to Color(0xFF0D0F14)),
    )

    fun of(name: String): Pair<Color, Color> = all[name] ?: all.getValue("blue")
}
