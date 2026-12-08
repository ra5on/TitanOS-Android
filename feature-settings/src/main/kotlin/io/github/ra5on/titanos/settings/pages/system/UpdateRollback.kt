package io.github.ra5on.titanos.settings.pages.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.settings.common.a
import io.github.ra5on.titanos.settings.common.errorOf
import io.github.ra5on.titanos.settings.common.has
import io.github.ra5on.titanos.settings.common.objects
import io.github.ra5on.titanos.settings.common.str
import io.github.ra5on.titanos.ui.components.Banner
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.Tone
import io.github.ra5on.titanos.ui.i18n.t
import io.github.ra5on.titanos.ui.i18n.tr

/** Rückwechsel auf die Version im anderen Steckplatz, mit Warnung zu verschlüsselten Volumes vor 0.31. */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.RollbackDialog(env: io.github.ra5on.titanos.settings.common.SettingsEnv, version: String, close: () -> Unit, onConfirm: () -> Unit) {
    val tr = tr()
    var encrypted by remember { mutableStateOf<List<String>>(emptyList()) }
    var unknown by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            encrypted = env.api.obj("storage").a("volumes").objects().filter { it.has("encryption") && it["encryption"].toString() != "false" }.map { it.str("name") }
        } catch (e: Exception) {
            unknown = tr.errorOf(e)
        }
    }
    ConfirmDialog(
        title = t("update.rollbackTitle", "version" to version),
        text = t("update.rollbackText"),
        actions = listOf(
            DialogAction(t("update.rollbackDo")) { close(); onConfirm() },
            DialogAction(t("common.cancel")) { close() },
        ),
        onDismiss = close,
        body = {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Banner(t("update.rollbackWarn"), tone = Tone.Warn)
                if (encrypted.isNotEmpty() && beforeEncryption(version)) Banner(t("update.rollbackEncrypted", "version" to version, "volumes" to encrypted.joinToString(", ")), tone = Tone.Error)
                else if (unknown.isNotEmpty() && beforeEncryption(version)) Banner(t("update.rollbackEncryptedUnknown", "version" to version, "reason" to unknown), tone = Tone.Warn)
            }
        },
    )
}
