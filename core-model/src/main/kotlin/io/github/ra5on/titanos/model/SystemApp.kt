package io.github.ra5on.titanos.model

data class SystemApp(
    val id: String,
    val glyph: String,
    val gradient: String,
    val href: String,
    val admin: Boolean = false,
    val service: String? = null,
    val optIn: Boolean = false,
)

fun allowedSystemApps(role: String, services: Map<String, Boolean>): List<SystemApp> =
    SYSTEM_APPS.filter { app ->
        val permitted = !app.admin || role == "admin" || role == "owner"
        permitted && when {
            // NAS before 1.94 did not distinguish the launcher from the running service.
            app.service == "kyceApp" -> services["kyceApp"] ?: (services["kyce"] == true)
            app.optIn -> services[app.id] == true
            else -> services[app.service] != false
        }
    }
