package io.github.ra5on.titanos.vms.screen

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.compute.Choice
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.LocalComputeUi
import io.github.ra5on.titanos.compute.MenuEntry
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.vms.OverlaySheet
import io.github.ra5on.titanos.vms.R
import io.github.ra5on.titanos.vms.Tool
import io.github.ra5on.titanos.vms.Vm
import io.github.ra5on.titanos.vms.s
import kotlin.math.max
import kotlin.math.min

/** Werkzeuge über dem Bild (ScreenToolbar.svelte). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Toolbar(
    vm: Vm,
    shownMode: ScaleMode,
    resizable: Boolean,
    connected: Boolean,
    onMode: (ScaleMode) -> Unit,
    onCombo: (List<Int>) -> Unit,
    onPaste: () -> Unit,
    onType: () -> Unit,
    guestClipboard: String,
    onCopyGuest: () -> Unit,
    onScreenshot: () -> Unit,
    onSerial: () -> Unit,
    onFull: () -> Unit,
    onSettings: () -> Unit,
    onReconnect: () -> Unit,
) {
    val ui = LocalComputeUi.current
    val names = mapOf("Ctrl" to t("shortcuts.ctrl"), "Alt" to t("shortcuts.alt"), "Delete" to s(R.string.vms_key_delete), "Print" to s(R.string.vms_key_print), "Win" to s(R.string.vms_key_win))
    val comboLabel = { label: String -> label.split('+').joinToString("+") { names[it] ?: it } }
    val clipText = t("vms.clipboard")
    val typeText = s(R.string.vms_type_text)
    val copyGuest = s(R.string.vms_guest_clipboard)
    val modeTexts = ScaleMode.entries.associateWith { t("vms.mode.${it.key}") }
    val modeHints = ScaleMode.entries.associateWith { if (it == ScaleMode.Remote && !resizable) t("vms.mode.remote.unsupported") else t("vms.mode.${it.key}.hint") }
    val sendTitle = t("vms.send")
    val displayTitle = t("vms.display")
    Lane(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Tool(t("vms.send"), TitanIcons.key, {
            ui.menu(sendTitle, COMBOS.map { (label, keys) -> MenuEntry(comboLabel(label)) { onCombo(keys) } } +
                listOfNotNull(
                    MenuEntry("$clipText …", TitanIcons.edit, onClick = onPaste),
                    MenuEntry(typeText, TitanIcons.edit, onClick = onType),
                    MenuEntry(copyGuest, TitanIcons.file, onClick = onCopyGuest).takeIf { guestClipboard.isNotEmpty() },
                ))
        }, enabled = connected)
        Tool("${t("vms.display")}: ${modeTexts[shownMode]}", TitanIcons.monitor, {
            ui.menu(displayTitle, ScaleMode.entries.map { m ->
                MenuEntry((if (m == shownMode) "✓ " else "") + modeTexts[m] + " – " + modeHints[m], enabled = m != ScaleMode.Remote || resizable) { onMode(m) }
            })
        })
        Tool(t("vms.screenshot"), TitanIcons.photo, onScreenshot, enabled = connected)
        Tool(t("vms.serial"), TitanIcons.key, onSerial)
        Tool(t("vms.fullscreen"), TitanIcons.grid, onFull, enabled = connected)
        Tool(s(R.string.vms_reconnect), TitanIcons.restart, onReconnect)
        Tool(s(R.string.vms_screen_settings), TitanIcons.gear, onSettings)
    }
}

/**
 * Eine Reihe von Knöpfen: am Handy eine Zeile zum seitlichen Wischen (das
 * Bild behält die Höhe), breiter umbrechend.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lane(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    if (androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600 ||
        io.github.ra5on.titanos.ui.currentWidth() == io.github.ra5on.titanos.ui.Width.Phone) {
        Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    } else {
        FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

/** Tastenleiste unter dem Bild (VncKeyBar.svelte), dazu Win halten und Zoom zurück. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyBar(
    keyboardOpen: Boolean,
    onKeyboard: () -> Unit,
    mods: Mods,
    onMods: (Mods) -> Unit,
    fkeys: Boolean,
    onFkeys: () -> Unit,
    onKey: (Int) -> Unit,
    onCad: () -> Unit,
    full: Boolean,
    onFull: () -> Unit,
    pointer: PointerMode,
    onPointer: (PointerMode) -> Unit,
    zoomed: Boolean,
    onZoomReset: () -> Unit,
    onMore: () -> Unit = {},
    compact: Boolean,
) {
    val held = t("vms.touch.held")
    Column(
        Modifier.fillMaxWidth().then(if (compact) Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()) else Modifier)
            .padding(top = 6.dp).semantics { contentDescription = "" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Lane {
            KeyButton(t("vms.touch.keyboard"), onKeyboard, on = keyboardOpen, icon = TitanIcons.edit)
            if (full) {
                KeyButton(t("vms.touch." + pointer.key), {
                    onPointer(if (pointer == PointerMode.Trackpad) PointerMode.Direct else PointerMode.Trackpad)
                }, on = true)
                KeyButton("⋯", onMore, description = t("common.more"))
                if (zoomed) KeyButton(s(R.string.vms_zoom_reset), onZoomReset)
                KeyButton("←", { onKey(Keysyms.LEFT) }, description = t("vms.touch.left"))
                KeyButton("↑", { onKey(Keysyms.UP) }, description = t("vms.touch.up"))
                KeyButton("↓", { onKey(Keysyms.DOWN) }, description = t("vms.touch.down"))
                KeyButton("→", { onKey(Keysyms.RIGHT) }, description = t("vms.touch.right"))
                KeyButton(t("vms.ctrlAltDel"), onCad)
            }
            KeyButton(t("vms.touch.esc"), { onKey(Keysyms.ESCAPE) })
            KeyButton(t("vms.touch.tab"), { onKey(Keysyms.TAB) })
            KeyButton(t("shortcuts.ctrl"), { onMods(mods.copy(ctrl = !mods.ctrl)) }, on = mods.ctrl, extra = if (mods.ctrl) held else null)
            KeyButton(t("shortcuts.alt"), { onMods(mods.copy(alt = !mods.alt)) }, on = mods.alt, extra = if (mods.alt) held else null)
            KeyButton(s(R.string.vms_key_win), { onMods(mods.copy(win = !mods.win)) }, on = mods.win, extra = if (mods.win) held else null)
            KeyButton(t("vms.touch.fkeys"), onFkeys, on = fkeys)
            if (full) NavigationKeys(onKey)
        }
        if (fkeys) {
            Lane {
                for (n in 1..12) KeyButton("F$n", { onKey(Keysyms.f(n)) })
            }
        }
        if (full) return@Column
        Lane {
            KeyButton("←", { onKey(Keysyms.LEFT) }, description = t("vms.touch.left"))
            KeyButton("↑", { onKey(Keysyms.UP) }, description = t("vms.touch.up"))
            KeyButton("↓", { onKey(Keysyms.DOWN) }, description = t("vms.touch.down"))
            KeyButton("→", { onKey(Keysyms.RIGHT) }, description = t("vms.touch.right"))
            NavigationKeys(onKey)
            KeyButton(t("vms.ctrlAltDel"), onCad)
            KeyButton(t(if (full) "vms.touch.fullClose" else "vms.touch.full"), onFull, on = full, icon = TitanIcons.grid)
            if (zoomed) KeyButton(s(R.string.vms_zoom_reset), onZoomReset, icon = TitanIcons.search)
        }
        val phone = io.github.ra5on.titanos.ui.currentWidth() == io.github.ra5on.titanos.ui.Width.Phone
        if (phone) {
            // Am Handy braucht das Bild die Höhe: die Art der Bedienung als zwei Knöpfe in der Leiste, die Erklärung in den Einstellungen.
            Lane {
                for (m in PointerMode.entries) KeyButton(t("vms.touch.${m.key}"), { onPointer(m) }, on = pointer == m, radio = true)
            }
            return@Column
        }
        Text(t("vms.touch.mode"), style = TitanType.small, color = Titan.colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in PointerMode.entries) {
                Box(Modifier.weight(1f)) {
                    KeyButton(t("vms.touch.${m.key}"), { onPointer(m) }, on = pointer == m, fill = true, radio = true)
                }
            }
        }
        Text(
            t(if (pointer == PointerMode.Trackpad) "vms.touch.trackpadHint" else "vms.touch.directHint") + " " + s(R.string.vms_touch_zoom_hint),
            style = TitanType.small,
            color = Titan.colors.muted,
        )
    }
}

@Composable
private fun NavigationKeys(onKey: (Int) -> Unit) {
    KeyButton(s(R.string.vms_key_home), { onKey(Keysyms.HOME) })
    KeyButton(s(R.string.vms_key_end), { onKey(Keysyms.END) })
    KeyButton(s(R.string.vms_key_pgup), { onKey(Keysyms.PAGE_UP) })
    KeyButton(s(R.string.vms_key_pgdn), { onKey(Keysyms.PAGE_DOWN) })
    KeyButton(s(R.string.vms_key_delete), { onKey(Keysyms.DELETE) })
}

@Composable
private fun KeyButton(
    text: String,
    onClick: () -> Unit,
    on: Boolean = false,
    extra: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    description: String? = null,
    fill: Boolean = false,
    radio: Boolean = false,
) {
    val c = Titan.colors
    val shape = RoundedCornerShape(10.dp)
    val onText = s(R.string.vms_on_state)
    Row(
        Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).heightIn(min = 46.dp).widthIn(min = 48.dp).clip(shape)
            .background(if (on) c.accent.copy(alpha = .22f) else c.chip).border(1.dp, if (on) c.accent else c.border, shape)
            .clickable(role = if (radio) Role.RadioButton else Role.Button, onClick = onClick)
            .semantics {
                if (description != null) contentDescription = description
                if (radio) selected = on else if (on) stateDescription = onText
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, tint = c.text, modifier = Modifier.size(18.dp))
        Text(text, style = TitanType.body.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = c.text, textAlign = TextAlign.Center)
        if (extra != null) Text(extra, style = TitanType.small, color = c.muted)
    }
}

/** Text in die VM: als Zwischenablage oder Zeichen für Zeichen getippt. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextSheet(title: String, hint: String, submit: String, onClose: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    OverlaySheet(onClose) {
        Text(title, style = TitanType.rowTitle, color = Titan.colors.text)
        Text(hint, style = TitanType.body, color = Titan.colors.muted, modifier = Modifier.padding(vertical = 6.dp))
        Field(title, text, { text = it })
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TitanButton(t("common.cancel"), onClose)
            TitanButton(submit, { onSend(text) }, kind = ButtonKind.Primary, enabled = text.isNotEmpty())
        }
    }
}

/** Weitere Einstellungen des Bildschirms (auf diesem Gerät). */
@Composable
internal fun ScreenSettings(
    factor: Float,
    onFactor: (Float) -> Unit,
    keyBar: Boolean,
    onKeyBar: (Boolean) -> Unit,
    natural: Boolean,
    onNatural: (Boolean) -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
) {
    var f by remember { mutableFloatStateOf(factor) }
    var k by remember { mutableStateOf(keyBar) }
    var n by remember { mutableStateOf(natural) }
    var sp by remember { mutableFloatStateOf(speed) }
    Text(s(R.string.vms_screen_settings), style = TitanType.rowTitle, color = Titan.colors.text)
    Choice(
        s(R.string.vms_resolution_factor),
        listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f).map { it.toString() to "${it}×" },
        f.toString(),
        { f = it.toFloat(); onFactor(f) },
        hint = s(R.string.vms_resolution_factor_hint),
    )
    Choice(
        s(R.string.vms_pointer_speed),
        listOf(0.5f, 0.75f, 1f, 1.5f, 2f, 3f).map { it.toString() to "${it}×" },
        sp.toString(),
        { sp = it.toFloat(); onSpeed(sp) },
    )
    io.github.ra5on.titanos.compute.SwitchRow(s(R.string.vms_keybar), k, { k = it; onKeyBar(it) })
    io.github.ra5on.titanos.compute.SwitchRow(s(R.string.vms_natural_scroll), n, { n = it; onNatural(it) }, sub = s(R.string.vms_natural_scroll_hint))
    Text(t("vms.touch.trackpadHint"), style = TitanType.small, color = Titan.colors.muted, modifier = Modifier.padding(top = 8.dp))
    Text(t("vms.touch.directHint") + " " + s(R.string.vms_touch_zoom_hint), style = TitanType.small, color = Titan.colors.muted, modifier = Modifier.padding(top = 6.dp))
}
