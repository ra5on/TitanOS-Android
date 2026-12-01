package io.github.ra5on.titanos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.components.AppIcon
import io.github.ra5on.titanos.ui.components.BigTitle
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.SettingGroup
import io.github.ra5on.titanos.ui.components.SettingRow
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType

/**
 * Reiter „Konto“ (1.04, PLAN §148 C12, §121 Fragerunde 2: „Mein Konto und
 * darunter die Bereiche der Systemsteuerung“). Er ersetzt das Seitenmenü:
 * Konto mit Rolle, die gekoppelten NAS (umschalten, hinzufügen), diese App
 * (Einstellungen, Startbildschirm und Leiste, Übertragungen, Über die App mit
 * dem Hinweis auf eine neue Version) und TitanOS (Mein Konto, Systemsteuerung);
 * unten „Kopplung aufheben“ mit Rückfrage.
 */
@Composable
internal fun AccountTab(
    graph: AppGraph,
    onProgram: (String) -> Unit,
    onAppSettings: () -> Unit,
    onHomeSettings: () -> Unit,
    onTransfers: () -> Unit,
    onAbout: () -> Unit,
    onUnpair: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    val c = Titan.colors
    val active = graph.activeProfile
    Page(topBar = { Box(Modifier.statusBarsPadding()) }, bottomBar = bottomBar) {
        BigTitle(stringResource(R.string.acc_title))
        Card {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AppIcon("account", "grey", 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(graph.pairing?.user.orEmpty(), style = TitanType.title, color = c.text)
                    Text(roleName(graph.sessions.user?.role), style = TitanType.rowSub, color = c.muted)
                }
            }
        }
        SettingGroup(stringResource(R.string.side_nas)) {
            for (p in graph.profiles) {
                val chosen = p.id == active?.id
                SettingRow(
                    title = nasName(p),
                    desc = stringResource(R.string.nas_account, p.pairing.user, p.pairing.hostname.ifBlank { p.pairing.addresses.firstOrNull()?.server.orEmpty() }),
                    summary = if (chosen) stringResource(R.string.acc_nas_chosen) else null,
                    leading = { AppIcon("storage", "dark", 30.dp) },
                    onClick = if (chosen) null else ({ graph.switchTo(p.id) }),
                )
            }
            SettingRow(stringResource(R.string.nas_add), icon = TitanIcons.plus, onClick = { graph.beginAdd() })
        }
        SettingGroup(stringResource(R.string.acc_this_app)) {
            SettingRow(stringResource(R.string.side_settings), icon = TitanIcons.gear, onClick = onAppSettings)
            SettingRow(stringResource(R.string.acc_home_bar), icon = TitanIcons.grid, onClick = onHomeSettings)
            val files = graph.files
            val transfers = files?.let {
                val running = it.transfers.running
                val finished = it.transfers.finished
                if (running == 0 && finished == 0) stringResource(R.string.side_transfers_none) else stringResource(R.string.side_transfers_sub, running, finished)
            }
            SettingRow(stringResource(R.string.side_transfers), desc = transfers, icon = TitanIcons.download, onClick = onTransfers)
            val newVersion = io.github.ra5on.titanos.update.UpdateHint.version
            SettingRow(
                stringResource(io.github.ra5on.titanos.home.R.string.home_menu_about),
                desc = newVersion?.let { stringResource(R.string.update_menu_sub, it) },
                badge = newVersion?.let { stringResource(R.string.acc_new_badge) },
                icon = TitanIcons.info,
                onClick = onAbout,
            )
        }
        SettingGroup(stringResource(R.string.acc_titanos)) {
            SettingRow(stringResource(R.string.acc_my_account), icon = TitanIcons.user, onClick = { onProgram("account") })
            SettingRow(stringResource(R.string.acc_system), icon = TitanIcons.gear, onClick = { onProgram("settings") })
        }
        SettingGroup {
            SettingRow(stringResource(io.github.ra5on.titanos.home.R.string.home_menu_unpair), icon = TitanIcons.x, onClick = onUnpair)
        }
    }
}
