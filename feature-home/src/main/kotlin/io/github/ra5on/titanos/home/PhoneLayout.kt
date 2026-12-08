package io.github.ra5on.titanos.home

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/*
 * Der Startbildschirm der App (PLAN 117, Entwürfe 02–07): Seiten, Ordner,
 * Widgets und Dock. Gleiche Form wie das Handy im Web (web/src/lib/desktop/
 * phone-home.ts, Einstellung `desktop.phone`), gespeichert aber je Konto in
 * der Einstellung `androiddesktop` unter `phone` (Inhaber 23.11.2026: „die App
 * hat ihre eigene Einrichtung“). Nur die App kennt dazu: ein Dock mit fünf
 * Plätzen samt „immer anzeigen“ und „Beschriftung“, die Liste `hidden` (mit ×
 * vom Startbildschirm genommen) und den Schalter `useWeb` („Einrichtung des
 * Webs übernehmen“). Mit `useWeb` zeigt die App Seiten, Ordner und Widgets aus
 * `desktop.phone`; ihr Dock und ihre Schalter bleiben die eigenen.
 *
 * Schlüssel wie im Web: Programme „app:<id>“ (Kennungen aus apps.ts), Ordner
 * „folder:<id>“, Widgets „widget:<id>“. Was die App nicht zeigen kann (ein
 * Programm ohne Recht, ein Widget nur fürs Web), bleibt in der Liste und
 * fällt erst beim Zeichnen heraus.
 */

/** Ein Widget: „l“ füllt die Zeile (4 × 2 Zellen), „s“ die Hälfte (2 × 2). [raw]: wie gelesen (Felder des Webs bleiben). */
data class PhoneWidget(val id: String, val kind: String, val size: String = "l", val raw: JsonObject? = null)

data class PhoneFolder(val id: String, val name: String, val apps: List<String>)

/**
 * Das Dock der App. [apps] sind Plätze wie „app:home“, „app:files“,
 * „app:photos“, „app:notifications“ oder ein Programm; „Start“ ist immer
 * dabei, vorn. Gespeichert die ersten fünf unter `apps` (wie bis 1.01, eine
 * ältere Fassung liest nur sie) und bis zu zehn weitere unter `more`. [always]: auch in Programmen und auf Unterseiten (ab Werk an).
 */
data class PhoneDock(
    val show: Boolean = true,
    val apps: List<String> = emptyList(),
    val custom: Boolean = false,
    val always: Boolean = true,
    val labels: Boolean = true,
    /** 1.04 (PLAN §148 C11): Leiste unten „web“ wie im Web (Start · Apps · Dateien · Konto, ab Werk) oder „dock“ (eigenes Dock). */
    val bar: String = BAR_WEB,
    val opacity: Int = 100,
    /** 1.08: „scroll“ (fließend wischen, ab Werk) oder „pages“ (Seiten zu [perView] wie bis 1.07). */
    val scroll: String = DOCK_SCROLL,
    /** 1.08: Plätze auf einmal sichtbar (4–7). */
    val perView: Int = DOCK_PAGE,
    /** 1.08: Symbolgröße „s“, „m“ (ab Werk) oder „l“. */
    val size: String = "m",
    /** 1.08: Namen bei allen („all“) oder nur beim gewählten Platz („selected“); [labels] aus: keine. */
    val labelMode: String = LABELS_ALL,
    /** 1.08: „Start“ bleibt links stehen, der Rest scrollt. */
    val pinHome: Boolean = false,
)

const val DOCK_SCROLL = "scroll"
const val DOCK_PAGES = "pages"
const val LABELS_ALL = "all"
const val LABELS_SELECTED = "selected"
val DOCK_PER_VIEW = 4..7
val DOCK_SIZES = listOf("s", "m", "l")

const val BAR_WEB = "web"
const val BAR_DOCK = "dock"
const val DOCK_MIN_OPACITY = 30

data class PhonePrefs(
    /** Selbst angeordnet (false: aus den Programmen gebaut). */
    val custom: Boolean = false,
    /** Seiten als Zellen in Lesereihenfolge (vier Spalten), `null` ist eine Lücke (1.02). */
    val pages: List<List<String?>> = emptyList(),
    val folders: List<PhoneFolder> = emptyList(),
    val widgets: List<PhoneWidget> = listOf(PhoneWidget(DEFAULT_STATUS_ID, "status", "l")),
    val dock: PhoneDock = PhoneDock(),
    /** Programme, die mit × vom Startbildschirm genommen wurden (bleiben unter „Hinzufügen“). */
    val hidden: List<String> = emptyList(),
    /** „Einrichtung des Webs übernehmen“ (ab Werk aus). */
    val useWeb: Boolean = false,
)

const val DEFAULT_STATUS_ID = "p-status"

/** Spalten des Rasters am Handy (wie PHONE_COLUMNS im Web). */
const val PHONE_COLUMNS = 4

/**
 * Plätze im Dock der App (1.02: 15, 1.08: 30). Die ersten fünf stehen in
 * `apps` (so liest 1.01 sie), die nächsten zehn in `more` (1.02), der Rest in
 * `overflow` (1.08); ältere Fassungen lassen `overflow` beim Speichern stehen.
 */
const val DOCK_MAX = 30

/** So viele Plätze kannten die Fassungen 1.02 bis 1.07 (`apps` + `more`). */
const val DOCK_MAX_OLD = 15

/** So viele Plätze zeigt das Dock auf einmal; weitere auf den nächsten Seiten (wischen). */
const val DOCK_PAGE = 5

const val DOCK_HOME = "app:home"
const val DOCK_FILES = "app:files"
const val DOCK_PHOTOS = "app:photos"
const val DOCK_NOTIFICATIONS = "app:notifications"

/** Ab Werk: Start, Dateien, Fotos, Mitteilungen und Docker (Docker nur, wer es öffnen darf; sonst bleibt der Platz frei). */
val DOCK_DEFAULT = listOf(DOCK_HOME, DOCK_FILES, DOCK_PHOTOS, DOCK_NOTIFICATIONS, "app:docker")

/** Plätze, die es nur im Dock gibt (keine Programme der Startseite). */
val DOCK_ONLY = setOf(DOCK_HOME, DOCK_NOTIFICATIONS)

/** Widgets, die die App zeichnet und unter „Hinzufügen“ anbietet (Entwurf 04). „photos“ gibt es nur in der App. */
val HOME_WIDGET_KINDS = listOf("status", "volumes", "photos", "docker", "vms")

/** Programme, die ab Werk nicht im Raster stehen, weil sie im Dock sind (Entwurf 02; unter „Hinzufügen“ zu finden). */
val DEFAULT_OFF_GRID = setOf(DOCK_FILES, DOCK_PHOTOS)

internal val ID = Regex("^[a-z0-9][a-z0-9:._-]{0,95}$", RegexOption.IGNORE_CASE)
internal val KIND = Regex("^[a-z][a-z0-9]{0,31}$")

// ---------- Kennungen der App ↔ Schlüssel des Webs ----------

/** Wo die Kennung der App anders heißt als im Web (apps.ts): Plugins sind dort das App-Center. */
private val WEB_IDS = mapOf("plugins" to "appcenter")
private val APP_IDS = WEB_IDS.entries.associate { (a, w) -> w to a }

/** „app:<web-id>“ für ein Programm der App. */
fun programKey(id: String): String = if (id.startsWith("docker:") || id.startsWith("webapp:")) id else "app:" + (WEB_IDS[id] ?: id)

/** Die Kennung der App zu „app:<web-id>“, sonst null. */
fun programIdOf(key: String): String? = key.removePrefix("app:").takeIf { key.startsWith("app:") }?.let { APP_IDS[it] ?: it }

// ---------- Lesen ----------

internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray)?.toList() ?: emptyList()
internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

internal fun keys(v: JsonElement?, max: Int): List<String> =
    v.arr().mapNotNull { it.str()?.takeIf(ID::matches) }.distinct().take(max)

/** Zellen einer Seite: Schlüssel oder `null` (Lücke); doppelte und kaputte werden zur Lücke, keine Lücken am Ende. */
internal fun cells(v: JsonElement?): List<String?> {
    val seen = HashSet<String>()
    var count = 0
    // Höchstens 240 Zellen (60 Zeilen) und 80 Einträge je Seite.
    return v.arr().take(PHONE_COLUMNS * 60).map { e -> e.str()?.takeIf { ID.matches(it) && count < 80 && seen.add(it) }?.also { count++ } }
        .dropLastWhile { it == null }
}

internal fun cleanName(v: String?): String =
    v?.replace(Regex("[\\x00-\\x1f\\x7f]"), "")?.trim()?.take(60).orEmpty()

// ---------- Anzeigen ----------

/**
 * Freie Plätze (1.02, Inhaber: „Ich will die Symbole frei setzen, wo ich will“):
 * Eine Seite ist eine Liste von Zellen in Lesereihenfolge, vier Spalten je
 * Zeile, `null` ist eine leere Zelle. Ein Eintrag steht an der Zelle seiner
 * linken oberen Ecke; ein Widget belegt 2 × 2 („s“) bzw. 4 × 2 („l“) Zellen,
 * die übrigen Zellen darunter sind `null`. Eine Seite ohne Lücken (Web,
 * Fassungen bis 1.01) wird wie bisher der Reihe nach gefüllt. Ältere Fassungen
 * lesen die Lücken nicht (sie überspringen `null`) und zeigen dieselben
 * Einträge in derselben Reihenfolge, nur ohne Lücken.
 */
data class Placed(val key: String, val row: Int, val col: Int, val w: Int, val h: Int) {
    val index: Int get() = row * PHONE_COLUMNS + col
}

data class PhoneShown(val pages: List<List<String?>>, val folders: List<PhoneFolder>)

/** Zellen eines Eintrags auf seiner Seite (Programm und Ordner 1, Widget „s“ 4, „l“ 8; wie cellsOf im Web). */
fun cellsOf(key: String, prefs: PhonePrefs): Int = spanOf(key, prefs).let { (w, h) -> w * h }

/** Breite und Höhe in Zellen: Programm und Ordner 1 × 1, Widget „s“ 2 × 2, „l“ 4 × 2. */
fun spanOf(key: String, prefs: PhonePrefs): Pair<Int, Int> {
    if (!key.startsWith("widget:")) return 1 to 1
    val w = prefs.widgets.firstOrNull { "widget:" + it.id == key }
    return (if (w?.size == "s") 2 else 4) to 2
}

/** Eine Seite als Zellen (Einträge an ihrer Stelle, sonst `null`, ohne Lücken am Ende). */
fun encodePage(placed: List<Placed>): List<String?> {
    if (placed.isEmpty()) return emptyList()
    val out = arrayOfNulls<String>(placed.maxOf { it.index } + 1)
    for (p in placed) out[p.index] = p.key
    return out.toList()
}

/** Belegung der Zellen einer Seite. */
internal class Occupancy(private val rows: Int, private val cols: Int = PHONE_COLUMNS) {
    private val taken = HashMap<Int, String>()

    fun free(row: Int, col: Int, w: Int, h: Int, except: String? = null): Boolean {
        if (row < 0 || col < 0 || col + w > cols || row + h > rows) return false
        for (r in row until row + h) for (c in col until col + w) {
            val k = taken[r * cols + c]
            if (k != null && k != except) return false
        }
        return true
    }

    fun put(key: String, row: Int, col: Int, w: Int, h: Int) {
        for (r in row until row + h) for (c in col until col + w) taken[r * cols + c] = key
    }

    fun at(index: Int): String? = taken[index]

    /** Erste Stelle ab Zelle [from] (Lesereihenfolge), an der [w] × [h] frei ist; Widgets nur an Spalte 0 bzw. 2. */
    fun firstFit(w: Int, h: Int, from: Int = 0): Pair<Int, Int>? {
        for (i in maxOf(0, from) until rows * cols) {
            val r = i / cols
            val c = i % cols
            if (c % w != 0 && w > 1) continue
            if (free(r, c, w, h)) return r to c
        }
        return null
    }
}

/** Spalte eines Widgets: „l“ immer 0, „s“ 0 oder 2. */
internal fun snapCol(col: Int, w: Int): Int = if (w >= PHONE_COLUMNS) 0 else col - col % w

/**
 * Legt die Einträge einer Seite in ein Raster mit [rows] Zeilen. Mit Lücken
 * stehen sie an ihrer Zelle; was dort nicht passt (belegt, zu weit unten),
 * kommt an die erste freie Stelle. Ohne Lücken der Reihe nach wie bis 1.01
 * (ein Widget beginnt eine neue Zeile, zwei halbe teilen sich eine). Was gar
 * nicht passt, kommt zurück (für die nächste Seite).
 */
fun arrange(cells: List<String?>, prefs: PhonePrefs, rows: Int): Pair<List<Placed>, List<String>> {
    val grid = Occupancy(rows)
    val placed = ArrayList<Placed>()
    val rest = ArrayList<String>()
    if (null !in cells) {
        // Der Reihe nach, nie vor die zuletzt belegte Stelle zurück.
        var cursor = 0
        for (k in cells.filterNotNull()) {
            val (w, h) = spanOf(k, prefs)
            val at = grid.firstFit(w, h, cursor)
            if (at == null) {
                rest += k
                cursor = rows * PHONE_COLUMNS
                continue
            }
            grid.put(k, at.first, at.second, w, h)
            placed += Placed(k, at.first, at.second, w, h)
            cursor = at.first * PHONE_COLUMNS + at.second + w
        }
        return placed to rest
    }
    val later = ArrayList<String>()
    cells.forEachIndexed { i, k ->
        if (k == null) return@forEachIndexed
        val (w, h) = spanOf(k, prefs)
        val r = i / PHONE_COLUMNS
        val c = snapCol(i % PHONE_COLUMNS, w)
        if (grid.free(r, c, w, h)) {
            grid.put(k, r, c, w, h)
            placed += Placed(k, r, c, w, h)
        } else {
            later += k
        }
    }
    for (k in later) {
        val (w, h) = spanOf(k, prefs)
        val at = grid.firstFit(w, h)
        if (at == null) {
            rest += k
        } else {
            grid.put(k, at.first, at.second, w, h)
            placed += Placed(k, at.first, at.second, w, h)
        }
    }
    return placed.sortedBy { it.index } to rest
}

/** Zeilen, die eine Seite höchstens braucht (für ein Raster ohne Grenze). */
internal fun rowsNeeded(cells: List<String?>, prefs: PhonePrefs): Int =
    cells.size / PHONE_COLUMNS + 1 + cells.filterNotNull().sumOf { spanOf(it, prefs).second }

/** Verteilt Seiten auf Raster mit [rows] Zeilen: was nicht passt, kommt an die ersten freien Stellen der nächsten Seite. */
internal fun fitPages(pages: List<List<String?>>, prefs: PhonePrefs, rows: Int): List<List<String?>> {
    val out = mutableListOf<List<String?>>()
    var carry = emptyList<String>()
    var i = 0
    while (i < pages.size || carry.isNotEmpty()) {
        val own = pages.getOrNull(i).orEmpty()
        // Der Übertrag kommt nach den eigenen Einträgen der Seite (an deren erste freie Stellen).
        val (placed, rest) = arrange(own, prefs, rows)
        val grid = Occupancy(rows).also { g -> placed.forEach { g.put(it.key, it.row, it.col, it.w, it.h) } }
        val all = placed.toMutableList()
        val left = ArrayList<String>()
        for (k in carry + rest) {
            val (w, h) = spanOf(k, prefs)
            val at = grid.firstFit(w, h)
            if (at == null) {
                left += k
            } else {
                grid.put(k, at.first, at.second, w, h)
                all += Placed(k, at.first, at.second, w, h)
            }
        }
        // Passt etwas auf keine leere Seite (zu hoch), steht es allein auf einer.
        if (all.isEmpty() && left.isNotEmpty()) {
            val k = left.removeAt(0)
            val (w, h) = spanOf(k, prefs)
            all += Placed(k, 0, 0, w, h)
        }
        out += encodePage(all)
        carry = left
        i++
    }
    return out
}

/**
 * Der Startbildschirm, wie er erscheint (phoneLayout im Web, ohne den
 * Ausschluss der Programme im Dock: das Dock der App ist die Leiste unten und
 * steht unabhängig vom Raster, Entwurf 02).
 *
 * [programs]: Schlüssel der Programme, die das Konto öffnen darf, in der
 * Reihenfolge des Werkszustands. [widgetKinds]: Widgets, die gezeichnet werden.
 * [cells]: Zellen einer Seite (vier Spalten). Programme, die die Anordnung
 * noch nicht kennt (ein neues Programm), kommen an die ersten freien Stellen
 * der letzten Seite; was weggefallen ist, lässt eine Lücke; jedes Programm
 * steht höchstens einmal da. Ab Werk fehlen [DEFAULT_OFF_GRID], selbst
 * angeordnet die mit × genommenen ([PhonePrefs.hidden]).
 */
fun phoneLayout(prefs: PhonePrefs, programs: List<String>, cells: Int, widgetKinds: Collection<String> = HOME_WIDGET_KINDS): PhoneShown {
    val known = programs.toSet()
    val seen = HashSet<String>()
    val folders = mutableListOf<PhoneFolder>()
    for (f in prefs.folders) {
        val apps = f.apps.filter { it in known && it !in seen }
        seen += apps
        if (apps.isNotEmpty()) folders += f.copy(apps = apps)
    }
    val folderKeys = folders.map { "folder:" + it.id }
    val widgetKeys = prefs.widgets.filter { it.kind in widgetKinds }.map { "widget:" + it.id }
    val usable = { k: String -> k !in seen && (k in known || k in folderKeys || k in widgetKeys) }
    val off = if (prefs.custom) prefs.hidden.toSet() else DEFAULT_OFF_GRID
    var pages: List<List<String?>> = if (prefs.custom) {
        // Nicht Erlaubtes lässt seine Zelle leer (die anderen bleiben, wo sie sind).
        prefs.pages.map { page -> page.map { k -> k?.takeIf { usable(it) }?.also { seen += it } }.trimEnd() }
    } else {
        (widgetKeys + programs.filter { it !in off } + folderKeys)
            .filter { k -> usable(k).also { if (it) seen += k } }
            .let { listOf(it) }
    }
    val rest = programs.filter { it !in seen && it !in off } + (folderKeys + widgetKeys).filter { it !in seen }
    seen += rest
    pages = pages.filter { p -> p.any { it != null } }
    if (rest.isNotEmpty()) {
        val last = pages.lastOrNull().orEmpty()
        // Neues kommt an die ersten freien Stellen der letzten Seite (der Übertrag auf die nächste).
        pages = pages.dropLast(if (pages.isEmpty()) 0 else 1) + listOf(if (null in last) appendFree(last, rest, prefs) else last + rest)
    }
    val rows = maxOf(1, cells / PHONE_COLUMNS)
    pages = fitPages(pages, prefs, rows).filter { p -> p.any { it != null } }
    if (pages.isEmpty()) pages = listOf(emptyList())
    return PhoneShown(pages, folders)
}

/**
 * Die Anordnung im Bearbeiten so, wie die Startseite sie mit [rows] Zeilen
 * zeigt: was unten keinen Platz hat (abgelegt hinter der letzten Zeile,
 * weitergerückt, neu hinzugefügt), kommt an die erste freie Stelle oder auf
 * die nächste Seite. So springt nach „Fertig“ nichts.
 */
fun fitDraft(p: PhonePrefs, rows: Int): PhonePrefs {
    if (rows <= 0) return p
    val fitted = fitPages(p.pages, p, rows)
    // Leere Seiten (der „+“-Punkt) bleiben stehen, bis „Fertig“ sie entfernt.
    val pages = fitted + List(maxOf(0, p.pages.size - fitted.size)) { emptyList() }
    return if (pages == p.pages) p else p.copy(pages = pages)
}

/** Ohne Lücken am Ende. */
fun List<String?>.trimEnd(): List<String?> = dropLastWhile { it == null }

/** Setzt [keys] an die ersten freien Stellen einer Seite mit Lücken (ohne Grenze nach unten). */
private fun appendFree(cells: List<String?>, keys: List<String>, prefs: PhonePrefs): List<String?> {
    val rows = rowsNeeded(cells, prefs) + keys.sumOf { spanOf(it, prefs).second }
    val (placed, _) = arrange(cells, prefs, rows)
    val grid = Occupancy(rows).also { g -> placed.forEach { g.put(it.key, it.row, it.col, it.w, it.h) } }
    val all = placed.toMutableList()
    for (k in keys) {
        val (w, h) = spanOf(k, prefs)
        val at = grid.firstFit(w, h) ?: continue
        grid.put(k, at.first, at.second, w, h)
        all += Placed(k, at.first, at.second, w, h)
    }
    return encodePage(all)
}

/** Programme, die nicht auf dem Startbildschirm stehen (für „Hinzufügen“), in der Reihenfolge von [programs]. */
fun programsOffHome(shown: PhoneShown, programs: List<String>): List<String> {
    val on = shown.pages.flatten().filterNotNull().toSet() + shown.folders.flatMap { it.apps }
    return programs.filter { it !in on }
}

/**
 * Die Anordnung, wie sie zu sehen ist, wird die eigene (bei der ersten
 * Änderung). Einträge, die gerade nicht zu sehen sind (ein Programm ohne
 * Recht, ein Widget nur fürs Web), behalten ihre Zelle, wenn sie frei ist,
 * sonst kommen sie ans Ende ihrer Seite; Programme, die nirgends stehen,
 * gelten als mit × genommen.
 */
fun ownLayout(prefs: PhonePrefs, shown: PhoneShown, programs: List<String>): PhonePrefs {
    val visible = shown.pages.flatten().filterNotNull().toSet()
    val pages = shown.pages.map { it.toMutableList() }.toMutableList()
    if (prefs.custom) {
        prefs.pages.forEachIndexed { i, raw ->
            val keep = raw.withIndex().filter { (_, k) -> k != null && k !in visible && !k.startsWith("folder:") && k !in programs && pages.none { p -> k in p } }
            if (keep.isEmpty()) return@forEachIndexed
            while (pages.size <= minOf(i, 11)) pages.add(mutableListOf())
            val page = pages[minOf(i, pages.lastIndex)]
            for ((j, k) in keep) {
                while (page.size <= j) page.add(null)
                if (page[j] == null) page[j] = k else page.add(k)
            }
        }
    }
    val inFolders = shown.folders.flatMap { it.apps }.toSet()
    val shownFolderIds = shown.folders.map { it.id }.toSet()
    // Ordner, deren Programme alle gerade nicht zu sehen sind, bleiben unverändert.
    val folders = shown.folders.map { f -> prefs.folders.firstOrNull { it.id == f.id }?.let { raw -> f.copy(apps = f.apps + raw.apps.filter { it !in f.apps && it !in programs }) } ?: f } +
        prefs.folders.filter { it.id !in shownFolderIds && it.apps.none { a -> a in programs } }
    val off = programs.filter { it !in visible && it !in inFolders }
    val hidden = ((if (prefs.custom) prefs.hidden.filter { it !in programs } else emptyList()) + off).distinct()
    return prefs.copy(custom = true, pages = pages.map { it.trimEnd() }, folders = folders, hidden = hidden)
}

// ---------- Ändern (wie phone-home.ts, mit freien Plätzen) ----------

internal fun PhonePrefs.withPage(i: Int, cells: List<String?>): PhonePrefs {
    val pages = pages.toMutableList()
    while (pages.size <= i) pages.add(emptyList())
    pages[i] = cells.trimEnd()
    return copy(pages = pages)
}

/** Belegung einer Seite ohne Grenze nach unten (zum Ändern). */
internal fun layoutOf(p: PhonePrefs, page: Int, extraRows: Int = 2): Triple<List<Placed>, Occupancy, Int> {
    val cells = p.pages.getOrNull(page).orEmpty()
    val rows = rowsNeeded(cells, p) + extraRows
    val (placed, _) = arrange(cells, p, rows)
    val grid = Occupancy(rows).also { g -> placed.forEach { g.put(it.key, it.row, it.col, it.w, it.h) } }
    return Triple(placed, grid, rows)
}

/** Nimmt einen Eintrag von seiner Stelle (Seite, Ordner); seine Zelle bleibt leer. Ein Ordner mit nur noch einem Programm löst sich auf. */
internal fun takeOut(p: PhonePrefs, key: String): PhonePrefs {
    var next = p.copy(
        pages = p.pages.map { page -> page.map { if (it == key) null else it }.trimEnd() },
        folders = p.folders.map { f -> f.copy(apps = f.apps.filter { it != key }) },
    )
    for (f in next.folders) if (f.apps.size <= 1 && p.folders.any { it.id == f.id && key in it.apps }) next = dissolveFolder(next, f.id)
    return next
}

/** Seite und Zelle eines Eintrags (auch eines Ordners), sonst null. */
fun placeOf(p: PhonePrefs, key: String): Pair<Int, Int>? {
    p.pages.forEachIndexed { i, page -> page.indexOf(key).takeIf { it >= 0 }?.let { return i to it } }
    return null
}
