package io.github.ra5on.titanos.home

/**
 * Ablegen (Ziehen, „Bewegen …“ mit Zeile und Spalte): [key] kommt auf Seite
 * [page] an Zelle [index]. Ist sie frei, bleibt alles andere, wo es ist. Ist
 * sie belegt, rückt das Symbol dort (und, wenn nötig, die folgenden) eine
 * Zelle weiter bis zur nächsten Lücke, wie bei Android; ein Widget schiebt,
 * was unter ihm läge, an die nächsten freien Stellen. Er gilt nicht mehr als
 * entfernt.
 */
fun placeAt(p: PhonePrefs, key: String, page: Int, index: Int): PhonePrefs {
    val next = takeOut(p, key)
    val (w, h) = spanOf(key, next)
    val (placed, _, rows) = layoutOf(next, page, extraRows = h + 2)
    val row = maxOf(0, index) / PHONE_COLUMNS
    val col = snapCol(maxOf(0, index) % PHONE_COLUMNS, w)
    val result = ArrayList<Placed>()
    val grid = Occupancy(rows + 4)
    if (w == 1 && h == 1) {
        // Ein Symbol: die Kette der Symbole ab der Zelle rückt bis zur nächsten Lücke weiter; Widgets bleiben stehen.
        val byIndex = HashMap<Int, Placed>()
        for (q in placed) {
            if (q.w > 1 || q.h > 1) {
                grid.put(q.key, q.row, q.col, q.w, q.h)
                result += q
            } else {
                byIndex[q.index] = q
            }
        }
        var at = row * PHONE_COLUMNS + col
        // Auf einem Widget abgelegt: an die nächste freie Zelle danach.
        while (grid.at(at) != null) at++
        var moving: String? = key
        while (moving != null) {
            while (grid.at(at) != null) at++
            val r = at / PHONE_COLUMNS
            val c = at % PHONE_COLUMNS
            val there = byIndex.remove(at)
            grid.put(moving, r, c, 1, 1)
            result += Placed(moving, r, c, 1, 1)
            moving = there?.key
            at++
        }
        for (q in byIndex.values) {
            grid.put(q.key, q.row, q.col, 1, 1)
            result += q
        }
    } else {
        grid.put(key, row, col, w, h)
        result += Placed(key, row, col, w, h)
        val pushed = ArrayList<Placed>()
        for (q in placed) {
            if (grid.free(q.row, q.col, q.w, q.h)) {
                grid.put(q.key, q.row, q.col, q.w, q.h)
                result += q
            } else {
                pushed += q
            }
        }
        for (q in pushed) {
            val to = grid.firstFit(q.w, q.h, row * PHONE_COLUMNS + col) ?: grid.firstFit(q.w, q.h) ?: continue
            grid.put(q.key, to.first, to.second, q.w, q.h)
            result += Placed(q.key, to.first, to.second, q.w, q.h)
        }
    }
    return next.withPage(page, encodePage(result)).copy(hidden = next.hidden - key)
}

/** Erste freie Zelle (für [key]) auf Seite [page]. */
fun firstFree(p: PhonePrefs, key: String, page: Int): Int {
    val (w, h) = spanOf(key, p)
    val (_, grid, _) = layoutOf(p, page, extraRows = h + 1)
    return grid.firstFit(w, h)?.let { it.first * PHONE_COLUMNS + it.second } ?: p.pages.getOrNull(page).orEmpty().size
}

/** Legt [key] auf Seite [page]: an Zelle [index], mit [Int.MAX_VALUE] an die erste freie. */
fun moveTo(p: PhonePrefs, key: String, page: Int, index: Int): PhonePrefs {
    if (index != Int.MAX_VALUE) return placeAt(p, key, page, index)
    val next = takeOut(p, key)
    return placeAt(next, key, page, firstFree(next, key, page))
}

/**
 * Eine Zelle vor ([delta] -1) oder zurück (+1), ein Widget um seine Breite;
 * steht dort etwas, tauschen beide. Am Anfang einer Seite auf die Seite davor
 * (ans Ende), hinter der letzten Zelle ([cells]) auf die nächste (der Weg
 * ohne Ziehen, Entwurf 03).
 */
fun moveBy(p: PhonePrefs, key: String, delta: Int, cells: Int = Int.MAX_VALUE): PhonePrefs {
    val (page, index) = placeOf(p, key) ?: return p
    val (w, _) = spanOf(key, p)
    val target = index + delta * w
    return when {
        target < 0 && page > 0 -> moveTo(p, key, page - 1, Int.MAX_VALUE)
        target < 0 -> p
        target >= cells -> moveTo(p, key, page + 1, Int.MAX_VALUE)
        else -> swapTo(p, key, page, target)
    }
}

/** [key] an Zelle [target]; ein Symbol dort kommt an die alte Stelle (Tauschen statt Schieben). */
private fun swapTo(p: PhonePrefs, key: String, page: Int, target: Int): PhonePrefs {
    val (from, index) = placeOf(p, key) ?: return p
    val cells = p.pages[page]
    val other = cells.getOrNull(target)
    if (other == null || from != page || spanOf(other, p) != 1 to 1 || spanOf(key, p) != 1 to 1) return placeAt(p, key, page, target)
    val list = cells.toMutableList()
    list[index] = other
    list[target] = key
    return p.withPage(page, list)
}

/** Legt [key] direkt an die Stelle von [other] (der rückt weiter); [after] true: dahinter. */
fun moveNextTo(p: PhonePrefs, key: String, other: String, after: Boolean = false): PhonePrefs {
    if (key == other) return p
    val (page, index) = placeOf(takeOut(p, key), other) ?: return p
    return placeAt(p, key, page, if (after) index + 1 else index)
}

/**
 * Ein Programm auf ein anderes gezogen ergibt an dessen Stelle einen Ordner;
 * auf einen Ordner gezogen kommt es hinein. Ordner und Widgets kommen in keinen Ordner.
 */
fun combine(p: PhonePrefs, dragged: String, target: String, folderName: String, newId: String): PhonePrefs {
    if (dragged == target || dragged.startsWith("folder:") || dragged.startsWith("widget:")) return p
    if (target.startsWith("widget:")) return p
    if (target.startsWith("folder:")) {
        val id = target.removePrefix("folder:")
        val next = takeOut(p, dragged)
        return next.copy(
            folders = next.folders.map { f -> if (f.id == id && dragged !in f.apps) f.copy(apps = f.apps + dragged) else f },
            hidden = next.hidden - dragged,
        )
    }
    if (placeOf(p, target) == null) return p
    val next = takeOut(p, dragged)
    val folder = PhoneFolder(newId, cleanName(folderName).ifEmpty { "Ordner" }, listOf(target, dragged))
    return next.copy(
        pages = next.pages.map { page -> page.map { if (it == target) "folder:$newId" else it } },
        folders = next.folders + folder,
        hidden = next.hidden - dragged,
    )
}

/** Ein Programm aus seinem Ordner kommt an die erste freie Zelle hinter dem Ordner. */
fun outOfFolder(p: PhonePrefs, key: String, folderId: String): PhonePrefs {
    val at = placeOf(p, "folder:$folderId")
    val page = at?.first ?: 0
    val next = takeOut(p, key)
    // Der Ordner kann sich aufgelöst haben: sein letztes Programm steht dann an seiner Stelle.
    val from = at?.second?.plus(1) ?: 0
    return placeFree(next, key, page, from).copy(hidden = next.hidden - key)
}

/** [key] an die erste freie Zelle ab [from] auf Seite [page] (nichts rückt). */
private fun placeFree(p: PhonePrefs, key: String, page: Int, from: Int): PhonePrefs {
    val (w, h) = spanOf(key, p)
    val (placed, grid, _) = layoutOf(p, page, extraRows = h + 1)
    val to = grid.firstFit(w, h, from) ?: grid.firstFit(w, h) ?: return p
    return p.withPage(page, encodePage(placed + Placed(key, to.first, to.second, w, h)))
}

/** Der Ordner geht; das erste Programm steht an seiner Stelle, die übrigen an den nächsten freien Zellen. */
fun dissolveFolder(p: PhonePrefs, folderId: String): PhonePrefs {
    val folder = p.folders.firstOrNull { it.id == folderId } ?: return p
    val key = "folder:$folderId"
    val at = placeOf(p, key)
    var next = p.copy(folders = p.folders.filter { it.id != folderId })
    if (folder.apps.isEmpty()) return next.copy(pages = next.pages.map { page -> page.map { if (it == key) null else it }.trimEnd() })
    if (at == null) {
        val last = maxOf(0, next.pages.lastIndex)
        for (a in folder.apps) next = placeFree(next, a, last, 0)
        return next
    }
    val (page, index) = at
    next = next.copy(pages = next.pages.mapIndexed { i, cells -> if (i == page) cells.map { if (it == key) folder.apps.first() else it } else cells })
    for (a in folder.apps.drop(1)) next = placeFree(next, a, page, index + 1)
    return next
}

fun renameFolder(p: PhonePrefs, folderId: String, to: String): PhonePrefs {
    val clean = cleanName(to)
    if (clean.isEmpty()) return p
    return p.copy(folders = p.folders.map { if (it.id == folderId) it.copy(name = clean) else it })
}

/** Ein neues Widget an die erste freie Stelle (4 × 2) von Seite [page]. */
fun addWidget(p: PhonePrefs, kind: String, page: Int, id: String): PhonePrefs {
    val next = p.copy(widgets = p.widgets + PhoneWidget(id, kind, "l"))
    return placeFree(next.withPage(page, next.pages.getOrNull(page).orEmpty()), "widget:$id", page, 0)
}

fun removeWidget(p: PhonePrefs, id: String): PhonePrefs = p.copy(
    pages = p.pages.map { page -> page.map { if (it == "widget:$id") null else it }.trimEnd() },
    widgets = p.widgets.filter { it.id != id },
)

/** Größe „s“ (halb) oder „l“ (ganz); was unter der neuen Fläche läge, rückt an die nächsten freien Stellen. */
fun resizeWidget(p: PhonePrefs, id: String, size: String): PhonePrefs {
    val next = p.copy(widgets = p.widgets.map { if (it.id == id) it.copy(size = if (size == "s") "s" else "l") else it })
    val (page, index) = placeOf(next, "widget:$id") ?: return next
    return placeAt(next, "widget:$id", page, index)
}

/** × an einem Programm: es verlässt den Startbildschirm und bleibt unter „Hinzufügen“. */
fun removeProgram(p: PhonePrefs, key: String): PhonePrefs {
    val next = takeOut(p, key)
    return next.copy(hidden = (next.hidden + key).distinct())
}

/** Ein Programm aus „Hinzufügen“ an die erste freie Zelle von Seite [page]. */
fun addProgram(p: PhonePrefs, key: String, page: Int): PhonePrefs =
    moveTo(p, key, page, Int.MAX_VALUE)

/** Leere Seiten nach dem Anordnen gehen (eine Seite bleibt immer). */
fun dropEmptyPages(p: PhonePrefs): PhonePrefs {
    val pages = p.pages.filter { page -> page.any { it != null } }.map { it.trimEnd() }
    return p.copy(pages = pages.ifEmpty { listOf(emptyList()) })
}

/** Eine neue, leere Seite am Ende (der „+“-Punkt im Bearbeiten). */
fun addPage(p: PhonePrefs): PhonePrefs = p.copy(pages = p.pages + listOf(emptyList()))

// ---------- Dock ----------

/**
 * Die Plätze im Dock, wie sie erscheinen: ab Werk [DOCK_DEFAULT], sonst die
 * eigenen; nur, was das Konto öffnen kann ([available]), höchstens 30,
 * „Start“ immer auf der ersten Seite des Docks (vorn, wenn es fehlte oder
 * weiter hinten stand).
 */
fun dockEntries(dock: PhoneDock, available: Collection<String>): List<String> {
    val list = (if (dock.custom) dock.apps else DOCK_DEFAULT).filter { it == DOCK_HOME || it in available }.distinct()
    val withHome = if (DOCK_HOME in list.take(DOCK_PAGE)) list else listOf(DOCK_HOME) + (list - DOCK_HOME)
    return withHome.take(DOCK_MAX)
}

/** Ein Platz an Stelle [slot] ins Dock (Ziehen von der Startseite); steht er schon drin, wandert er dorthin. Unverändert, wenn es voll ist. */
fun dockInsert(p: PhonePrefs, entries: List<String>, key: String, slot: Int): PhonePrefs {
    if (key !in entries && entries.size >= DOCK_MAX) return p
    val list = (entries - key).toMutableList()
    list.add(slot.coerceIn(0, list.size), key)
    return changeVisibleDock(p, entries, list)
}

/** Das Dock bekommt [apps] (Start bleibt, höchstens 30, keine doppelten). */
fun setDock(p: PhonePrefs, apps: List<String>): PhonePrefs {
    val clean = apps.filter { ID.matches(it) }.distinct()
    val withHome = if (DOCK_HOME in clean) clean else listOf(DOCK_HOME) + clean
    return p.copy(dock = p.dock.copy(apps = withHome.take(DOCK_MAX), custom = true))
}

/** Einen Platz ins Dock (am Ende); unverändert, wenn es voll ist. */
fun dockAdd(p: PhonePrefs, entries: List<String>, key: String): PhonePrefs =
    if (key in entries || entries.size >= DOCK_MAX) p else changeVisibleDock(p, entries, entries + key)

/** Einen Platz aus dem Dock; „Start“ bleibt immer. */
fun dockRemove(p: PhonePrefs, entries: List<String>, key: String): PhonePrefs =
    if (key == DOCK_HOME) p else changeVisibleDock(p, entries, entries - key)

/** Einen Platz um [delta] verschieben. */
fun dockMove(p: PhonePrefs, entries: List<String>, key: String, delta: Int): PhonePrefs {
    val i = entries.indexOf(key)
    val j = i + delta
    if (i < 0 || j !in entries.indices) return p
    val list = entries.toMutableList()
    list[i] = list[j].also { list[j] = list[i] }
    return changeVisibleDock(p, entries, list)
}

/** Preserve dormant pins when temporarily unavailable or no longer permitted to open. */
private fun changeVisibleDock(p: PhonePrefs, before: List<String>, after: List<String>): PhonePrefs {
    val dormant = if (p.dock.custom) p.dock.apps.filter { it !in before && it !in after } else emptyList()
    return setDock(p, after + dormant)
}

/** „Auf Werkseinstellung zurücksetzen“: alles wie beim ersten Start, nur „Einrichtung des Webs übernehmen“ aus. */
fun factoryPhone(): PhonePrefs = PhonePrefs()
