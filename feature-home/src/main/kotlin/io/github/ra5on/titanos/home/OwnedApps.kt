package io.github.ra5on.titanos.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import io.github.ra5on.titanos.ui.components.AppIcon
import io.github.ra5on.titanos.model.personalPrograms

typealias OwnedApp = io.github.ra5on.titanos.model.OwnedApp
typealias OwnDockerApps = io.github.ra5on.titanos.model.OwnDockerApps
typealias OwnDockerApp = io.github.ra5on.titanos.model.OwnDockerApp
typealias OwnWebApps = io.github.ra5on.titanos.model.OwnWebApps
typealias OwnWebApp = io.github.ra5on.titanos.model.OwnWebApp

fun ownedApps(docker: OwnDockerApps, web: OwnWebApps): List<OwnedApp> =
    personalPrograms(docker, web).filter { it.unavailable == null }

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
