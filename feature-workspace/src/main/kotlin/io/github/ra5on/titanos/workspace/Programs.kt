package io.github.ra5on.titanos.workspace

import io.github.ra5on.titanos.model.SystemApp
import io.github.ra5on.titanos.model.allowedSystemApps
import io.github.ra5on.titanos.compute.personalCatalog
import io.github.ra5on.titanos.compute.ComputeAccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Ein Programm des Arbeitsplatzes: Schlüssel wie im Web („app:docker“,
 * „docker:immich“, „webapp:tword“), Name, Symbol und Art (`system`,
 * `docker`, `webapp`, `android`).
 */
data class Program(
    val key: String,
    val label: String,
    val glyph: String,
    val gradient: String,
    val kind: String,
    val image: String = "",
    val path: String? = null,
)

/** Local-only entries appear in the Android menu alongside NAS programs. */
val ANDROID_APPS = listOf(
    SystemApp("photos", "photos", "pink", ""),
    SystemApp("notifications", "bell", "orange", ""),
)

private val LETTER_GRADIENTS = listOf("blue", "violet", "teal", "green", "orange", "pink", "red", "yellow")

/** Verlauf einer Web-App wie im Web (Hash der Kennung). */
fun letterGradient(id: String): String {
    var h = 0L
    for (ch in id) h = (h * 31 + ch.code) and 0xFFFFFFFFL
    return LETTER_GRADIENTS[(h % LETTER_GRADIENTS.size).toInt()]
}

/** Welche Systemprogramme dieses Konto hat (appAllowed im Web). */
fun allowedApps(role: String, services: Map<String, Boolean>) = allowedSystemApps(role, services)

private fun JsonElement?.list(key: String): List<JsonObject> = ((this as? JsonObject)?.get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
private fun JsonObject.s(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
private fun JsonObject.b(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

/**
 * Die Programme dieses Kontos wie programs.svelte.ts im Web: Systemprogramme,
 * Docker-Apps (`/apps/mine`), Web-Apps (`/webapps`). [label] holt den Namen
 * eines Systemprogramms (`desktop.app.<id>`).
 */
suspend fun loadPrograms(access: ComputeAccess, role: String, label: (String) -> String, directNas: Boolean = true): List<Program> {
    val services = HashMap<String, Boolean>()
    runCatching { access.tree("GET", "/services/state") as? JsonObject }.getOrNull()?.forEach { (k, v) ->
        // Docker und VMs kommen als Objekt mit „enabled“, die übrigen als Wahrheitswert.
        val on = (v as? JsonPrimitive)?.booleanOrNull ?: ((v as? JsonObject)?.get("enabled") as? JsonPrimitive)?.booleanOrNull
        on?.let { services[k] = it }
    }
    runCatching { access.tree("GET", "/mail/access") as? JsonObject }.getOrNull()?.let { services["mail"] = it.b("enabled") }
    val out = allowedApps(role, services).map { Program("app:" + it.id, label(it.id), it.glyph, it.gradient, "system") }.toMutableList()
    out += access.personalCatalog(directNas).available.map { a ->
        if (a.docker) Program(a.key, a.label, "", "blue", "docker", image = a.icon)
        else Program(a.key, a.label, "", letterGradient(a.name), "webapp", image = a.icon, path = a.path)
    }.sortedBy { it.label.lowercase() }
    if (role in setOf("owner", "admin") && services["vms"] != false) {
        val machines = runCatching { access.tree("GET", "/vms") }.getOrNull().list("vms")
        out += machines.mapNotNull { vm ->
            val name = vm.s("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Program("vm:$name", vm.s("displayName").ifBlank { name }, "vm", "violet", "vm",
                path = "/vms/screen?vm=" + ComputeAccess.q(name))
        }
    }
    return out
}

/** Die Programme der App ohne Gegenstück im Web (Fotos, Mitteilungen). */
fun androidPrograms(label: (String) -> String): List<Program> =
    ANDROID_APPS.map { Program("app:" + it.id, label(it.id), it.glyph, it.gradient, "android") }

/** Was am Arbeitsplatz zum Programm gehört, dessen Schlüssel kein „app:…“ trägt (Docker-App ohne eigenes Symbol). */
fun Program.letter(): String = label.trim().firstOrNull()?.uppercase() ?: "?"
