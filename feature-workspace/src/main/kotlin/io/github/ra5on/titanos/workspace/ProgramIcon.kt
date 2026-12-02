package io.github.ra5on.titanos.workspace

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import io.github.ra5on.titanos.net.appIconBytes
import io.github.ra5on.titanos.ui.components.AppIcon
import io.github.ra5on.titanos.ui.components.NasAppIcon

@Composable
internal fun WorkspaceProgramIcon(state: WorkspaceState, program: Program?, size: Dp) {
    val fallback: @Composable () -> Unit = {
        val glyph = program?.glyph.orEmpty()
        if (glyph.isNotEmpty()) AppIcon(glyph, program?.gradient ?: "blue", size)
        else LetterIcon(program?.letter() ?: "?", program?.gradient ?: "blue", size)
    }
    val connection = state.access?.connection
    val image = program?.image.orEmpty()
    if (connection == null || image.isEmpty()) fallback()
    else NasAppIcon(image, connection, fetch = { connection.appIconBytes(it) }, modifier = Modifier.size(size), fallback = fallback)
}
