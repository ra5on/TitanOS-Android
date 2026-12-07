package io.github.ra5on.titanos.settings.pages.smarthome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.ra5on.titanos.settings.pages.PageArgs
import io.github.ra5on.titanos.ui.Kyce
import io.github.ra5on.titanos.ui.R
import io.github.ra5on.titanos.ui.components.Banner
import io.github.ra5on.titanos.ui.components.PageIntro
import io.github.ra5on.titanos.ui.components.SettingGroup
import io.github.ra5on.titanos.ui.components.SettingRow
import io.github.ra5on.titanos.ui.components.SmallButton
import io.github.ra5on.titanos.ui.i18n.t
import io.github.ra5on.titanos.ui.web.WebIcons

/**
 * Einstellungen › Kyce (ab TitanOS 1.92). Kyce ist eine eigene App je Konto;
 * ihre Regeln stellt die Kyce-App oder der Browser ein. Hier nur der Weg
 * dorthin.
 */
@Composable
fun KycePage(@Suppress("UNUSED_PARAMETER") a: PageArgs) {
    val context = LocalContext.current
    val installed = remember { Kyce.installed(context) }
    PageIntro(t("kyceapp.intro"))
    if (installed) {
        SettingGroup {
            SettingRow(
                t("kyceapp.title"),
                desc = stringResource(R.string.ui_kyce_settings_app),
                icon = WebIcons["sparkle"],
                control = { SmallButton(stringResource(R.string.ui_kyce_open), { Kyce.open(context) }) },
            )
        }
    } else {
        Banner(stringResource(R.string.ui_kyce_settings_web))
    }
}
