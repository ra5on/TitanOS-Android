package io.github.ra5on.titanos.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.Card
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.ListRow
import io.github.ra5on.titanos.ui.components.Note
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.RowIcon
import io.github.ra5on.titanos.ui.components.SectionHeader
import io.github.ra5on.titanos.ui.components.SmallButton
import io.github.ra5on.titanos.ui.components.Toggle
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType

/** Ein möglicher Platz im Dock mit Namen und Strichsymbol. */
data class DockChoice(val key: String, val label: String, val icon: ImageVector, val appIcon: (@Composable () -> Unit)? = null, val scaledAppIcon: (@Composable (androidx.compose.ui.unit.Dp) -> Unit)? = null)

/**
 * App-Einstellungen › Startbildschirm und Dock (Entwurf 07): Dock immer
 * anzeigen, Programme im Dock (wählen und ordnen), Beschriftung, Bearbeiten,
 * Einrichtung des Webs übernehmen, Zurücksetzen. Jede Änderung geht gleich ans
 * NAS ([onChange]).
 */
@Composable
fun HomeDockSettingsPage(
    prefs: PhonePrefs,
    choices: List<DockChoice>,
    onNas: Boolean,
    onChange: (PhonePrefs) -> Unit,
    onEdit: () -> Unit,
    onBack: () -> Unit,
    /** Erst nach dem Lesen vom NAS änderbar (nie der Werkszustand über die Einrichtung des Kontos). */
    enabled: Boolean = true,
    /** Im Arbeitsplatz gibt es den Handy-Startbildschirm nicht: „Bearbeiten“ dort ausblenden. */
    showEdit: Boolean = true,
) {
    val c = Titan.colors
    var dockPage by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val on = stringResource(UiR.string.ui_on)
    val off = stringResource(UiR.string.ui_off)
    val entries = dockEntries(prefs.dock, choices.map { it.key })
    val byKey = choices.associateBy { it.key }
    if (dockPage) {
        DockAppsPage(prefs, entries, choices, onChange, onBack = { dockPage = false })
        return
    }
    BackHandler(onBack = onBack)
    Page(
        topBar = { Box(Modifier.statusBarsPadding()) { TopBar(stringResource(R.string.hs_title), onBack = onBack, backLabel = stringResource(UiR.string.ui_back)) } },
        overlay = {
            if (confirmReset) {
                ConfirmDialog(
                    title = stringResource(R.string.hs_reset_title),
                    text = stringResource(R.string.hs_reset_text),
                    actions = listOf(
                        DialogAction(stringResource(R.string.hs_reset_do), danger = true) { confirmReset = false; onChange(factoryPhone()) },
                        DialogAction(stringResource(UiR.string.ui_cancel)) { confirmReset = false },
                    ),
                    onDismiss = { confirmReset = false },
                )
            }
        },
    ) {
        if (!enabled) Note(stringResource(R.string.home_not_loaded), Modifier.padding(top = 12.dp))
        // 1.04 (§148 C11): die Leiste wie im Web ab Werk; das eigene Dock bleibt wählbar.
        val webBar = prefs.dock.bar == BAR_WEB
        SectionHeader(stringResource(R.string.hs_bar))
        Card {
            val webBarLabel = stringResource(R.string.hs_bar_web)
            val setWebBar: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(bar = if (it) BAR_WEB else BAR_DOCK))) }
            ListRow(
                webBarLabel,
                sub = stringResource(R.string.hs_bar_web_sub),
                right = { Toggle(webBar, setWebBar, on, off, enabled = enabled, label = webBarLabel) },
                onClick = if (enabled) ({ setWebBar(!webBar) }) else null,
            )
        }
        if (!webBar) {
            SectionHeader(stringResource(R.string.hs_dock))
            Card {
                val always = stringResource(R.string.hs_always)
                val setAlways: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(always = it))) }
                ListRow(
                    always,
                    sub = stringResource(R.string.hs_always_sub),
                    right = { Toggle(prefs.dock.always, setAlways, on, off, enabled = enabled, label = always) },
                    onClick = if (enabled) ({ setAlways(!prefs.dock.always) }) else null,
                )
                ListRow(
                    stringResource(R.string.hs_apps),
                    sub = entries.mapNotNull { byKey[it]?.label }.joinToString(", "),
                    chevron = true,
                    divider = true,
                    onClick = if (enabled) ({ dockPage = true }) else null,
                )
                io.github.ra5on.titanos.ui.components.Divider()
                val opacity = stringResource(R.string.hs_opacity)
                var preview by remember(prefs.dock.opacity) { mutableStateOf(prefs.dock.opacity.toFloat()) }
                androidx.compose.foundation.layout.Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
                    Text(opacity, style = TitanType.rowTitle, color = c.text)
                    io.github.ra5on.titanos.ui.components.SliderField(
                        preview, { preview = it }, DOCK_MIN_OPACITY.toFloat()..100f, opacity, "${preview.toInt()} %",
                        steps = 13, enabled = enabled,
                        onDone = { onChange(prefs.copy(dock = prefs.dock.copy(opacity = preview.toInt()))) },
                    )
                }
                val labels = stringResource(R.string.hs_labels)
                val setLabels: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(labels = it))) }
                ListRow(
                    labels,
                    sub = stringResource(R.string.hs_labels_sub),
                    divider = true,
                    right = { Toggle(prefs.dock.labels, setLabels, on, off, enabled = enabled, label = labels) },
                    onClick = if (enabled) ({ setLabels(!prefs.dock.labels) }) else null,
                )
                if (prefs.dock.labels) {
                    val sel = stringResource(R.string.hs_labels_selected)
                    val onlySelected = prefs.dock.labelMode == LABELS_SELECTED
                    val setOnlySelected: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(labelMode = if (it) LABELS_SELECTED else LABELS_ALL))) }
                    ListRow(
                        sel,
                        sub = stringResource(R.string.hs_labels_selected_sub),
                        divider = true,
                        right = { Toggle(onlySelected, setOnlySelected, on, off, enabled = enabled, label = sel) },
                        onClick = if (enabled) ({ setOnlySelected(!onlySelected) }) else null,
                    )
                }
            }
            // 1.08: wie das Dock mit vielen Plätzen aussieht.
            SectionHeader(stringResource(R.string.hs_dock_look))
            Card {
                val scroll = stringResource(R.string.hs_scroll)
                val scrollOn = prefs.dock.scroll == DOCK_SCROLL
                val setScroll: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(scroll = if (it) DOCK_SCROLL else DOCK_PAGES))) }
                ListRow(
                    scroll,
                    sub = stringResource(if (scrollOn) R.string.hs_scroll_on else R.string.hs_scroll_off),
                    right = { Toggle(scrollOn, setScroll, on, off, enabled = enabled, label = scroll) },
                    onClick = if (enabled) ({ setScroll(!scrollOn) }) else null,
                )
                val pin = stringResource(R.string.hs_pin_home)
                val pinEnabled = enabled && scrollOn
                val setPin: (Boolean) -> Unit = { onChange(prefs.copy(dock = prefs.dock.copy(pinHome = it))) }
                ListRow(
                    pin,
                    sub = stringResource(R.string.hs_pin_home_sub),
                    divider = true,
                    right = { Toggle(prefs.dock.pinHome, setPin, on, off, enabled = pinEnabled, label = pin) },
                    onClick = if (pinEnabled) ({ setPin(!prefs.dock.pinHome) }) else null,
                )
                DockSteps(
                    stringResource(R.string.hs_per_view), stringResource(R.string.hs_per_view_sub),
                    DOCK_PER_VIEW.toList(), prefs.dock.perView, { it.toString() }, enabled,
                ) { onChange(prefs.copy(dock = prefs.dock.copy(perView = it))) }
                val sizeNames = listOf(stringResource(R.string.hs_size_s), stringResource(R.string.hs_size_m), stringResource(R.string.hs_size_l))
                DockSteps(
                    stringResource(R.string.hs_size), null,
                    DOCK_SIZES.indices.toList(), DOCK_SIZES.indexOf(prefs.dock.size).takeIf { it >= 0 } ?: 1, { sizeNames[it] }, enabled,
                ) { onChange(prefs.copy(dock = prefs.dock.copy(size = DOCK_SIZES[it]))) }
            }
        }
        SectionHeader(stringResource(R.string.hs_home))
        Card {
            if (showEdit) {
                ListRow(
                    stringResource(R.string.hs_edit),
                    sub = stringResource(R.string.hs_edit_sub),
                    chevron = true,
                    onClick = if (enabled) ({
                        if (prefs.useWeb) onChange(prefs.copy(useWeb = false))
                        onEdit()
                    }) else null,
                )
            }
            val web = stringResource(R.string.hs_web)
            val setUseWeb: (Boolean) -> Unit = { onChange(prefs.copy(useWeb = it)) }
            ListRow(
                web,
                sub = stringResource(R.string.hs_web_sub),
                divider = showEdit,
                right = { Toggle(prefs.useWeb, setUseWeb, on, off, enabled = enabled, label = web) },
                onClick = if (enabled) ({ setUseWeb(!prefs.useWeb) }) else null,
            )
            ListRow(stringResource(R.string.hs_reset), sub = stringResource(R.string.hs_reset_sub), divider = true, onClick = if (enabled) ({ confirmReset = true }) else null)
        }
        Text(
            stringResource(if (onNas) R.string.hs_note else R.string.hs_note_local),
            style = TitanType.small,
            color = c.muted,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 16.dp),
        )
    }
}

/** Feste Stufen als Knöpfe in einer Reihe; die gewählte ist umrandet und für TalkBack „ausgewählt“. */
@Composable
private fun DockSteps(title: String, sub: String?, steps: List<Int>, value: Int, label: (Int) -> String, enabled: Boolean, onPick: (Int) -> Unit) {
    val c = Titan.colors
    io.github.ra5on.titanos.ui.components.Divider()
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(title, style = TitanType.rowTitle, color = c.text)
        if (sub != null) Text(sub, style = TitanType.small, color = c.muted, modifier = Modifier.padding(top = 2.dp))
        val selected = stringResource(R.string.hs_step_selected)
        val notSelected = stringResource(R.string.hs_step_not_selected)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (v in steps) {
                val on = v == value
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                Text(
                    label(v),
                    style = TitanType.body,
                    color = if (enabled) c.text else c.muted,
                    modifier = Modifier.clip(shape)
                        .background(if (on) c.accent.copy(alpha = .22f) else c.chip)
                        .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.border, shape)
                        .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(v) }
                        .semantics { stateDescription = if (on) selected else notSelected }
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    }
}

/** „Programme im Dock“: bis zu 30 Plätze wählen und ordnen; Start bleibt immer. */
@Composable
private fun DockAppsPage(prefs: PhonePrefs, entries: List<String>, choices: List<DockChoice>, onChange: (PhonePrefs) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val byKey = choices.associateBy { it.key }
    val full = entries.size >= DOCK_MAX
    Page(topBar = { Box(Modifier.statusBarsPadding()) { TopBar(stringResource(R.string.hs_apps), onBack = onBack, backLabel = stringResource(UiR.string.ui_back)) } }) {
        SectionHeader(stringResource(R.string.hs_dock_in))
        Card {
            entries.forEachIndexed { i, key ->
                val choice = byKey[key] ?: return@forEachIndexed
                ListRow(
                    choice.label,
                    icon = { if (choice.appIcon != null) choice.appIcon.invoke() else RowIcon(choice.icon) },
                    divider = i > 0,
                    right = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (i > 0) IconButton(TitanIcons.back, stringResource(R.string.hs_dock_earlier, choice.label), { onChange(dockMove(prefs, entries, key, -1)) })
                            if (i < entries.lastIndex) IconButton(TitanIcons.chev, stringResource(R.string.hs_dock_later, choice.label), { onChange(dockMove(prefs, entries, key, +1)) })
                            if (key != DOCK_HOME) IconButton(TitanIcons.x, stringResource(R.string.hs_dock_remove, choice.label), { onChange(dockRemove(prefs, entries, key)) })
                        }
                    },
                )
            }
        }
        Note(stringResource(R.string.hs_dock_start) + " " + stringResource(R.string.hs_dock_pages), Modifier.padding(top = 10.dp))
        val more = choices.filter { it.key !in entries }
        if (more.isNotEmpty()) {
            SectionHeader(stringResource(R.string.hs_dock_more))
            if (full) Note(stringResource(R.string.hs_dock_full), Modifier.padding(bottom = 10.dp))
            Card {
                more.forEachIndexed { i, choice ->
                    ListRow(
                        choice.label,
                        icon = { if (choice.appIcon != null) choice.appIcon.invoke() else RowIcon(choice.icon) },
                        divider = i > 0,
                        right = {
                            val label = stringResource(R.string.hs_dock_add, choice.label)
                            SmallButton(stringResource(R.string.home_add_do), { onChange(dockAdd(prefs, entries, choice.key).let { it.copy(dock = it.dock.copy(bar = BAR_DOCK)) }) }, Modifier.semantics { contentDescription = label }, icon = TitanIcons.plus, enabled = !full)
                        },
                    )
                }
            }
        }
        Box(Modifier.padding(bottom = 16.dp))
    }
}
