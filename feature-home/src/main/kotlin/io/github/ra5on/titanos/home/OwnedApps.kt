package io.github.ra5on.titanos.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import io.github.ra5on.titanos.ui.components.AppIcon
import kotlinx.serialization.Serializable

private val APP_ID = Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,62}")
private val WEB_VERSION = Regex("[a-zA-Z0-9][a-zA-Z0-9_.+-]{0,62}")

data class OwnedApp(val key: String, val label: String, val icon: String = "", val path: String? = null) {
    val docker: Boolean get() = key.startsWith("docker:")
    val name: String get() = key.substringAfter(':')
}

@Serializable
data class OwnDockerApps(val apps: List<OwnDockerApp> = emptyList())

@Serializable
data class OwnDockerApp(val app: String, val title: String = "", val icon: String = "", val webui: String = "", val url: String = "", val stream: String = "")

@Serializable
data class OwnWebApps(val apps: List<OwnWebApp> = emptyList())

@Serializable
data class OwnWebApp(
    val id: String,
    val name: String = "",
    val icon: String = "",
    val url: String = "",
    val version: String = "",
    val installed: Boolean = false,
    val state: String = "",
)

fun ownedApps(docker: OwnDockerApps, web: OwnWebApps): List<OwnedApp> = buildList {
    for (a in docker.apps) {
        if (!APP_ID.matches(a.app) || a.stream == "nod" || (a.webui.isBlank() && a.url.isBlank())) continue
        add(OwnedApp("docker:${a.app}", a.title.ifBlank { a.app }, a.icon))
    }
    for (a in web.apps) {
        if (!a.installed || a.state != "ready" || !APP_ID.matches(a.id) || !WEB_VERSION.matches(a.version)) continue
        val path = "/webapps/${a.id}/${a.version}/"
        if (a.url != path) continue
        add(OwnedApp("webapp:${a.id}", a.name.ifBlank { a.id }, a.icon, path))
    }
}.distinctBy(OwnedApp::key)

/** Draw only NAS icons through the active pairing, leaving fallbacks to the renderer. */
val LocalOwnAppIcon = staticCompositionLocalOf<@Composable (OwnedApp, Dp) -> Unit> {
    { app, size -> AppIcon(if (app.docker) "docker" else "store", if (app.docker) "blue" else "teal", size) }
}

@Composable
fun ProgramIcon(program: Program, size: Dp) {
    val app = program.ownedApp
    if (app != null) LocalOwnAppIcon.current(app, size)
    else AppIcon(program.glyph, program.gradient, size)
}
