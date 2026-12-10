package io.github.ra5on.titanos.model

import kotlinx.serialization.Serializable

private val APP_ID = Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,62}")
private val WEB_VERSION = Regex("[a-zA-Z0-9][a-zA-Z0-9_.+-]{0,62}")

data class OwnedApp(val key: String, val label: String, val icon: String = "", val path: String? = null, val unavailable: AppAvailability? = null) {
    val docker: Boolean get() = key.startsWith("docker:")
    val name: String get() = key.substringAfter(':')
}

@Serializable
data class OwnDockerApps(val apps: List<OwnDockerApp> = emptyList())

@Serializable
data class OwnDockerApp(val app: String, val title: String = "", val icon: String = "", val webui: String = "", val url: String = "", val stream: String = "", val running: Boolean? = null, val state: String = "")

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
    val successor: String? = null,
)

enum class AppAvailability { NotInstalled, Preparing, Starting, Updating, Stopped, Locked, Failed, NoViewer, Unavailable }

data class PersonalCatalog(
    val entries: List<OwnedApp> = emptyList(),
    val incomplete: Boolean = false,
    val denied: Boolean = false,
    val remoteNode: Boolean = false,
) {
    val available: List<OwnedApp> get() = entries.filter { it.unavailable == null }
}

fun personalPrograms(docker: OwnDockerApps, web: OwnWebApps): List<OwnedApp> = buildList {
    for (a in docker.apps) {
        if (!APP_ID.matches(a.app)) continue
        val reason = when {
            a.state == "starting" -> AppAvailability.Starting
            a.state == "updating" -> AppAvailability.Updating
            a.state == "installing" -> AppAvailability.Preparing
            a.state == "locked" -> AppAvailability.Locked
            a.state == "failed" -> AppAvailability.Failed
            a.running == false -> AppAvailability.Stopped
            a.webui.isBlank() && a.url.isBlank() && a.stream.isBlank() -> AppAvailability.NoViewer
            else -> null
        }
        add(OwnedApp("docker:${a.app}", a.title.ifBlank { a.app }, a.icon, unavailable = reason))
    }
    for (a in web.apps) {
        if (!APP_ID.matches(a.id) || !a.successor.isNullOrBlank()) continue
        val path = "/webapps/${a.id}/${a.version}/"
        val reason = when {
            a.state in setOf("installing", "downloading", "unpacking", "verifying") -> AppAvailability.Preparing
            !a.installed -> AppAvailability.NotInstalled
            a.state != "ready" || !WEB_VERSION.matches(a.version) || a.url != path -> AppAvailability.Unavailable
            else -> null
        }
        add(OwnedApp("webapp:${a.id}", a.name.ifBlank { a.id }, a.icon, path.takeIf { reason == null }, reason))
    }
}.distinctBy(OwnedApp::key)
