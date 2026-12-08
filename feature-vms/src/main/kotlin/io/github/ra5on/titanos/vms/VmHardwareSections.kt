package io.github.ra5on.titanos.vms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.compute.Choice
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.SwitchRow
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.ui.components.Divider
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GeneralSection(f: VmFormState, existing: Vm?, nameProblem: String?, busy: Boolean, directory: String, direct: Pair<String, String>?) {
    Group(t("vms.form.general")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (existing == null) {
                Muted(t("vms.new.template"), Modifier.padding(top = 6.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (entry in TEMPLATES) {
                        val on = f.template == entry
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier.widthIn(min = 150.dp).clip(shape).border(2.dp, if (on) Titan.colors.accent else Titan.colors.border, shape)
                                .clickable(role = Role.RadioButton) { f.template = entry; f.edited = true }
                                .semantics { selected = on }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(t("vms.template.$entry"), style = TitanType.rowTitle, color = Titan.colors.text)
                            Muted(t("vms.template.$entry.brief"))
                        }
                    }
                }
                if (f.template == "windows" && f.firmware == "uefi") {
                    SwitchRow(t("vms.form.secure"), f.secure, { f.secure = it; f.edited = true }, sub = t("vms.form.secureNote"))
                }
            }
            Field(t("vms.new.name"), f.displayName, { f.displayName = it.take(160); f.edited = true }, error = nameProblem, placeholder = t("vms.form.displayNameExample"), enabled = !busy)
            Field(t("vms.new.description"), f.description, { f.description = it.take(200); f.edited = true })
            if (existing == null) {
                Field(t("vms.directory"), f.chosenDirectory, { f.chosenDirectory = it; f.edited = true }, hint = t("vms.directoryHint"), placeholder = directory, enabled = !busy)
                if (direct != null) {
                    SwitchRow(t("vms.reuseDirectory", "name" to direct.second), f.reuseImageFolder, { f.reuseImageFolder = it; f.edited = true }, enabled = !busy && f.chosenDirectory.isBlank())
                }
                Muted(t("vms.directoryPreview", "name" to directory), Modifier.padding(vertical = 4.dp))
            } else {
                FactRow(t("vms.directory"), t("vms.directoryPreview", "name" to (existing.directory?.ifEmpty { null } ?: existing.name)))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CpuSection(f: VmFormState, status: VmStatus?, host: VmHost, existing: Vm?, running: Boolean, busy: Boolean, hostError: String?, onRetry: () -> Unit) {
    val machine = status?.host ?: VmHostInfo()
    val maxMemory = maxOf(1L, machine.memoryBytes / GB)
    val freeMemory = maxOf(0L, machine.availableMemoryBytes ?: (machine.memoryBytes - machine.usedMemoryBytes))
    val hybrid = host.cpus.any { it.kind.isNotEmpty() }
    val locked = running || busy
    fun others(cpu: HostCpu) = cpu.usedBy.filter { it != existing?.name }
    val vcpuLabel = t("vms.new.vcpus")
    val memoryLabel = t("vms.new.memory")
    Group(t("vms.new.step2")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (status != null) {
                Muted("${t("vms.form.cores")} · ${machine.cpuModel}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    Box(Modifier.weight(1f)) { RadioRow(t("vms.form.auto"), !f.pinning, { f.pinning = false; f.edited = true }, enabled = !locked) }
                    Box(Modifier.weight(1f)) { RadioRow(t("vms.form.pin"), f.pinning, { f.pinning = true; f.edited = true }, enabled = !locked) }
                }
                if (!f.pinning) {
                    Text(t("vms.new.vcpus") + ": " + t("vms.new.of", "value" to f.vcpus, "max" to machine.cpus), style = TitanType.body, color = Titan.colors.text)
                    Slider(
                        value = f.vcpus.toFloat(),
                        onValueChange = { f.vcpus = it.toInt().coerceIn(1, machine.cpus); f.edited = true },
                        valueRange = 1f..maxOf(1, machine.cpus).toFloat(),
                        steps = maxOf(0, machine.cpus - 2),
                        enabled = !locked && machine.cpus > 1,
                        modifier = Modifier.semantics { contentDescription = vcpuLabel },
                    )
                    Muted(t("vms.form.autoBrief"))
                } else {
                    Muted(t("vms.form.pinSummary", "count" to f.pinned.size, "cpus" to f.pinned.joinToString(", ").ifEmpty { "–" }))
                    FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hybrid) {
                            Tool(t("vms.form.presetP"), null, { f.pinned = host.cpus.filter { it.kind == "p" && it.id != 0 && 0 !in it.siblings }.map { it.id }; f.edited = true }, enabled = !locked)
                            Tool(t("vms.form.presetE"), null, { f.pinned = host.cpus.filter { it.kind == "e" && others(it).isEmpty() }.map { it.id }; f.edited = true }, enabled = !locked)
                        }
                        Tool(t("vms.form.presetNone"), null, { f.pinned = emptyList(); f.edited = true }, enabled = !locked)
                    }
                    hostError?.let { NoticeBox(NoticeLevel.Error, it) { Tool(t("common.retry"), TitanIcons.restart, onRetry) } }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (cpu in host.cpus) {
                            val on = cpu.id in f.pinned
                            val note = when {
                                others(cpu).isNotEmpty() -> t("vms.form.cpuUsedBy", "vms" to others(cpu).joinToString(", "))
                                cpu.id == 0 -> t("vms.form.cpuZero")
                                else -> cpu.siblings.filter { it != cpu.id }.takeIf { it.isNotEmpty() }?.let { t("vms.form.cpuSibling", "cpu" to it.joinToString(", ")) } ?: ""
                            }
                            val shape = RoundedCornerShape(10.dp)
                            val onText = s(R.string.vms_checked)
                            val offText = s(R.string.vms_unchecked)
                            Column(
                                Modifier.widthIn(min = 92.dp).clip(shape).background(if (on) Titan.colors.accent.copy(alpha = .2f) else Titan.colors.chip)
                                    .border(1.dp, if (on) Titan.colors.accent else Titan.colors.border, shape)
                                    .clickable(enabled = !locked, role = Role.Checkbox) { f.pinned = togglePin(host.cpus, f.pinned, cpu.id); f.edited = true }
                                    .semantics { stateDescription = if (on) onText else offText }
                                    .padding(8.dp),
                            ) {
                                Text((if (on) "✓ " else "") + "CPU ${cpu.id}", style = TitanType.body, color = Titan.colors.text)
                                if (cpu.kind.isNotEmpty()) Muted(t(if (cpu.kind == "p") "vms.form.pCore" else "vms.form.eCore"))
                                if (note.isNotEmpty()) Muted(note)
                            }
                        }
                    }
                    Muted(t("vms.form.pinNote"), Modifier.padding(vertical = 6.dp))
                    val chosen = host.cpus.filter { it.id in f.pinned }
                    buildList {
                        if (chosen.isEmpty()) add(t("vms.form.warnNone"))
                        if (chosen.map { it.kind }.toSet().size > 1) add(t("vms.form.warnMixed"))
                        if (0 in f.pinned) add(t("vms.form.warnZero"))
                        if (chosen.any { others(it).isNotEmpty() }) add(t("vms.form.warnShared"))
                    }.forEach { WarnText(it) }
                    SwitchRow(t("vms.form.exclusive"), f.exclusive, { f.exclusive = it; f.edited = true }, sub = t("vms.form.exclusiveNote"), enabled = !locked)
                }
                Divider(Modifier.padding(vertical = 6.dp))
                val gb = f.memoryMiB.toDouble() * MIB / GB
                Text(t("vms.new.memory") + ": " + t("vms.new.memoryValue", "value" to formatDecimal(gb), "free" to formatBytes(freeMemory)), style = TitanType.body, color = Titan.colors.text)
                Slider(
                    value = gb.toFloat().coerceIn(1f, maxMemory.toFloat()),
                    onValueChange = { f.memoryMiB = Math.round(Math.round(it.toDouble()) * GB.toDouble() / MIB); f.edited = true },
                    valueRange = 1f..maxMemory.toFloat(),
                    steps = maxOf(0, (maxMemory - 2).toInt()),
                    enabled = !locked,
                    modifier = Modifier.semantics { contentDescription = memoryLabel },
                )
                NumberField(t("vms.new.memory"), f.memoryMiB, { f.memoryMiB = it.coerceAtLeast(1); f.edited = true }, unit = "MiB", enabled = !locked)
                if (f.memoryMiB * MIB > freeMemory && !running) WarnText(t("vms.new.memoryOver", "free" to formatBytes(freeMemory)))
                if (f.template == "windows" && f.memoryMiB < 4096) WarnText(t("vms.new.memoryWindows"))
                Muted("${t("vms.new.cpuMode")} · ${t("vms.new.machine")}", Modifier.padding(top = 4.dp))
            }
            Divider(Modifier.padding(vertical = 6.dp))
            Choice(
                t("vms.form.firmware"),
                listOf("uefi" to t("vms.form.uefi"), "bios" to t("vms.form.bios")),
                f.firmware,
                { f.firmware = it; f.edited = true },
                hint = t(if (existing != null) "vms.form.firmwareFixed" else "vms.form.firmwareNote"),
                enabled = existing == null && !busy,
            )
            if (f.secure) Muted(t("vms.form.secureChip"))
            if (f.firmware == "bios" && f.template == "windows") WarnText(t("vms.form.biosWindows"))
        }
    }
}
