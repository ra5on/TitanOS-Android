package io.github.ra5on.titanos.settings.pages.system

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.settings.common.Fmt
import io.github.ra5on.titanos.settings.common.bool
import io.github.ra5on.titanos.settings.common.o
import io.github.ra5on.titanos.settings.common.str
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.SmallButton
import io.github.ra5on.titanos.ui.components.Tone
import io.github.ra5on.titanos.ui.i18n.t
import io.github.ra5on.titanos.ui.i18n.tr
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.web.WebIcons
import kotlinx.serialization.json.JsonObject

/** Die Karte der neuen Version (`.hero`): Symbol, Titel, Datum, Sprung, Art, Größe, Kernel, Knopf. */
@Composable
internal fun Hero(st: JsonObject, available: JsonObject, kernelName: String, appUpdate: Boolean, size: Long, buttonText: String, enabled: Boolean, onInstall: () -> Unit) {
    val c = Titan.colors
    val tr = tr()
    val shape = RoundedCornerShape(12.dp)
    val kernelSwitch = st.bool("kernelSwitch")
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.accent.copy(alpha = .09f).compositeOver(c.surface)).border(1.dp, c.accent.copy(alpha = .45f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = .22f).compositeOver(c.surface)), contentAlignment = Alignment.Center) {
                Icon(WebIcons["download"], null, tint = c.accent, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (kernelSwitch) "TitanOS ${Fmt.osVersion(available.str("version"))} · " + t(if (st.o("settings").str("kernel") == "new") "update.kernel.withNew" else "update.kernel.withStable")
                    else t("update.hero.title", "version" to Fmt.osVersion(available.str("version"))),
                    style = TitanType.rowTitle.copy(fontSize = TitanType.title.fontSize * .85f, lineHeight = TitanType.title.lineHeight * .9f),
                    color = c.text,
                    modifier = Modifier.semantics { heading() },
                )
                Muted(t("update.hero.released", "date" to Fmt.date(tr, Fmt.instant(available.str("released")))))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (!kernelSwitch) {
                val from = Fmt.osVersion(st.str("version"))
                val to = Fmt.osVersion(available.str("version"))
                Row(
                    Modifier.semantics(mergeDescendants = true) { contentDescription = tr.t("update.hero.jump", "from" to from, "to" to to) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(from, style = TitanType.rowSub.copy(fontWeight = FontWeight.SemiBold), color = c.text)
                    Icon(WebIcons["arrowRight"], null, tint = c.muted, modifier = Modifier.size(15.dp))
                    Text(to, style = TitanType.rowSub.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
                }
            }
            ToneChip(t(if (kernelSwitch) "update.kind.kernel" else if (appUpdate) "update.kind.app" else "update.kind.system"), if (appUpdate) Tone.Ok else Tone.Info)
            ToneChip(Fmt.bytes(tr, size), Tone.Inactive)
            if (kernelName.isNotEmpty()) ToneChip(t("update.hero.kernel", "kernel" to breakable(kernelName)), Tone.Inactive)
            if (available.str("channel") == "beta") ToneChip(t("update.channel.beta"), Tone.Warn)
        }
        SmallButton(buttonText, onInstall, kind = ButtonKind.Primary, enabled = enabled)
    }
}

/** Die Schritte einer Installation: erledigt (Haken), jetzt (Nummer, betont), danach. */
@Composable
internal fun Steps(steps: List<Pair<String, String>>) {
    val c = Titan.colors
    Column(Modifier.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, (label, state) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val done = state == "done"
                val now = state == "now"
                Box(
                    Modifier.defaultMinSize(26.dp, 26.dp).clip(CircleShape).background(if (done || now) c.accent else c.chip).border(1.dp, if (done || now) c.accent else c.border, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(TitanIcons.check, null, tint = c.onAccent, modifier = Modifier.size(16.dp))
                    else Text("${i + 1}", style = TitanType.small.copy(fontWeight = FontWeight.SemiBold), color = if (now) c.onAccent else c.muted, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                }
                Text(
                    "$label (${t("update.steps.$state")})",
                    style = TitanType.rowSub.copy(fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (state == "next") c.muted else c.text,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
