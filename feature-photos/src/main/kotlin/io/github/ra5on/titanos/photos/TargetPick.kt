package io.github.ra5on.titanos.photos

/** Wohin im gewählten Ordner: direkt hinein oder in einen neuen Ordner darin (1.09). */
enum class PlaceMode { Here, New }

/**
 * Was „Ziel auf dem NAS“ gerade zeigt: der durchsuchte Ordner der Freigabe
 * ([browse], "" ist die Freigabe selbst) und ob die Aufnahmen direkt dort
 * landen oder in einem neuen Ordner [newName] darin.
 */
data class TargetPick(val browse: String = "", val mode: PlaceMode = PlaceMode.New, val newName: String = "") {
    /** Ordner in der Freigabe, wie er in den Einstellungen steht; "" heißt direkt in die Freigabe. */
    val dir: String
        get() = if (mode == PlaceMode.Here) browse.trim('/')
        else listOf(browse.trim('/'), newName.trim().trim('/')).filter { it.isNotEmpty() }.joinToString("/")

    val valid: Boolean
        get() = if (mode == PlaceMode.Here) browse.isEmpty() || validDir(browse) else newName.isNotBlank() && validDir(newName)

    fun open(path: String) = copy(browse = path.trim('/'))
}

/** „Fotos/Handy“ → „Fotos“; oberste Ebene → "". */
fun parentOf(path: String): String = path.trim('/').substringBeforeLast('/', "")

/** Pfade der Brotkrümel: "", „Fotos“, „Fotos/2024“. */
fun crumbs(path: String): List<String> {
    val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
    return listOf("") + parts.indices.map { parts.subList(0, it + 1).joinToString("/") }
}

/**
 * Startstand beim Öffnen: Ein gespeichertes Ziel, das es am NAS gibt, zeigt
 * diesen Ordner mit „direkt hier“. Fehlt es (noch nichts gesichert), zeigt die
 * Seite den nächsten vorhandenen Ordner darüber und legt den Rest neu an.
 * [exists] fragt das NAS; null: unbekannt (kein Netz), dann wie gespeichert.
 */
suspend fun initialPick(saved: String?, fallbackName: String, exists: suspend (String) -> Boolean?): TargetPick {
    if (saved == null) return TargetPick("", PlaceMode.New, fallbackName)
    val wanted = saved.trim('/')
    if (wanted.isEmpty()) return TargetPick("", PlaceMode.Here, fallbackName)
    var at = wanted
    while (at.isNotEmpty()) {
        when (exists(at)) {
            true -> return if (at == wanted) TargetPick(at, PlaceMode.Here, fallbackName) else TargetPick(at, PlaceMode.New, wanted.removePrefix("$at/"))
            null -> return TargetPick(at, PlaceMode.Here, fallbackName)
            false -> at = parentOf(at)
        }
    }
    return TargetPick("", PlaceMode.New, wanted)
}
