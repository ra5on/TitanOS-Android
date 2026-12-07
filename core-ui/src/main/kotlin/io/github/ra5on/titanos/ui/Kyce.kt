package io.github.ra5on.titanos.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.web.WebIcons

/**
 * Kyce, der Assistent je Konto (ab TitanOS 1.92, ersetzt den eingebauten
 * KI-Agenten): eine eigene Android-App, gekoppelt als App „kyce“. Diese App
 * startet sie nur; ohne Kyce-App führt der Weg zu Einstellungen › Kyce.
 */
object Kyce {
    const val PACKAGE = "io.github.ra5on.kyce"

    /** Die Kyce-App ist auf diesem Gerät (Manifest: `<queries>` mit dem Paket). */
    fun installed(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    /** Startet die Kyce-App; false, wenn sie fehlt oder nicht startet. */
    fun open(context: Context): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE) ?: return false
        return runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

/** Ob das Konto Kyce hat (`services.kyce` von `/services/state`); die App setzt es je Programm. */
val LocalKyceOn = compositionLocalOf { false }

/**
 * „Mit Kyce öffnen“ im Kopf von Mail, Kalender und Kontakte (wo bis 1.08 der
 * KI-Agent stand): nur, wenn das Konto Kyce hat und die Kyce-App installiert ist.
 */
@Composable
fun KyceButton() {
    if (!LocalKyceOn.current) return
    val context = LocalContext.current
    if (!remember { Kyce.installed(context) }) return
    val label = stringResource(R.string.ui_kyce_open)
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button) { Kyce.open(context) }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(WebIcons["sparkle"], null, tint = Titan.colors.text, modifier = Modifier.size(21.dp)) }
}
