package io.github.ra5on.titanos.home

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Liest, was das NAS schickte (wie sanitizePhone im Web); Kaputtes fällt auf den Werkszustand zurück. */
fun sanitizePhone(input: JsonElement?): PhonePrefs {
    val base = PhonePrefs()
    val v = input.obj() ?: return base
    val widgets = if (v["widgets"] is JsonArray) {
        v["widgets"].arr().mapNotNull { it.obj() }
            .filter { w -> w["id"].str()?.let(ID::matches) == true && w["kind"].str()?.let(KIND::matches) == true }
            .map { w -> PhoneWidget(w["id"].str()!!, w["kind"].str()!!, if (w["size"].str() == "s") "s" else "l", w) }
            .distinctBy { it.id }
            .take(30)
    } else {
        base.widgets
    }
    val folders = v["folders"].arr().mapNotNull { it.obj() }
        .filter { it["id"].str()?.let(ID::matches) == true }
        .map { PhoneFolder(it["id"].str()!!, cleanName(it["name"].str()).ifEmpty { "Ordner" }, keys(it["apps"], 40)) }
        .distinctBy { it.id }
        .take(40)
    val pages = v["pages"].arr().take(12).map(::cells)
    val d = v["dock"].obj() ?: JsonObject(emptyMap())
    return PhonePrefs(
        custom = v["custom"].bool() == true,
        pages = pages,
        folders = folders,
        widgets = widgets,
        dock = PhoneDock(
            show = d["show"].bool() != false,
            // Die ersten fünf in `apps` (so liest 1.01 sie), weitere in `more` (1.02).
            apps = (keys(d["apps"], DOCK_PAGE) + keys(d["more"], DOCK_MAX_OLD - DOCK_PAGE) + keys(d["overflow"], DOCK_MAX - DOCK_MAX_OLD)).distinct().take(DOCK_MAX),
            custom = d["custom"].bool() == true,
            always = d["always"].bool() != false,
            labels = d["labels"].bool() != false,
            // Ältere Fassungen kennen das Feld nicht: dann wie im Web.
            bar = d["bar"].str()?.takeIf { it == BAR_WEB || it == BAR_DOCK } ?: BAR_WEB,
            opacity = (d["opacity"] as? JsonPrimitive)?.intOrNull?.coerceIn(DOCK_MIN_OPACITY, 100) ?: 100,
            scroll = d["scroll"].str()?.takeIf { it == DOCK_SCROLL || it == DOCK_PAGES } ?: DOCK_SCROLL,
            perView = (d["perView"] as? JsonPrimitive)?.intOrNull?.coerceIn(DOCK_PER_VIEW) ?: DOCK_PAGE,
            size = d["size"].str()?.takeIf { it in DOCK_SIZES } ?: "m",
            labelMode = d["labelMode"].str()?.takeIf { it == LABELS_ALL || it == LABELS_SELECTED } ?: LABELS_ALL,
            pinHome = d["pinHome"].bool() == true,
        ),
        hidden = keys(v["hidden"], 200),
        useWeb = v["useWeb"].bool() == true,
    )
}

// ---------- Schreiben ----------

private fun jstr(list: List<String>) = JsonArray(list.map(::JsonPrimitive))

/**
 * Als JSON für `androiddesktop.phone`. Felder, die die App nicht kennt
 * ([stored]: der Stand am NAS), bleiben stehen; ebenso Felder eines Widgets.
 */
fun PhonePrefs.toJson(stored: JsonElement? = null): JsonObject {
    val out = (stored as? JsonObject)?.toMutableMap() ?: mutableMapOf()
    out["custom"] = JsonPrimitive(custom)
    // Lücken als null (ältere Fassungen und das Web überspringen sie).
    out["pages"] = JsonArray(pages.map { page -> JsonArray(page.map { k -> if (k == null) JsonNull else JsonPrimitive(k) }) })
    out["folders"] = JsonArray(folders.map { JsonObject(mapOf("id" to JsonPrimitive(it.id), "name" to JsonPrimitive(it.name), "apps" to jstr(it.apps))) })
    out["widgets"] = JsonArray(
        widgets.map { w ->
            JsonObject((w.raw ?: JsonObject(emptyMap())) + mapOf("id" to JsonPrimitive(w.id), "kind" to JsonPrimitive(w.kind), "size" to JsonPrimitive(w.size)))
        },
    )
    val storedDock = (out["dock"] as? JsonObject) ?: JsonObject(emptyMap())
    out["dock"] = JsonObject(
        storedDock + mapOf(
            "show" to JsonPrimitive(dock.show),
            "apps" to jstr(dock.apps.take(DOCK_PAGE)),
            "more" to jstr(dock.apps.drop(DOCK_PAGE).take(DOCK_MAX_OLD - DOCK_PAGE)),
            "overflow" to jstr(dock.apps.drop(DOCK_MAX_OLD)),
            "custom" to JsonPrimitive(dock.custom),
            "always" to JsonPrimitive(dock.always),
            "labels" to JsonPrimitive(dock.labels),
            "bar" to JsonPrimitive(dock.bar),
            "opacity" to JsonPrimitive(dock.opacity),
            "scroll" to JsonPrimitive(dock.scroll),
            "perView" to JsonPrimitive(dock.perView),
            "size" to JsonPrimitive(dock.size),
            "labelMode" to JsonPrimitive(dock.labelMode),
            "pinHome" to JsonPrimitive(dock.pinHome),
        ),
    )
    out["hidden"] = jstr(hidden)
    out["useWeb"] = JsonPrimitive(useWeb)
    return JsonObject(out)
}
