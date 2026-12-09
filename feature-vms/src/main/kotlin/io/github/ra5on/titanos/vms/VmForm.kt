package io.github.ra5on.titanos.vms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.compute.Ask
import io.github.ra5on.titanos.compute.Choice
import io.github.ra5on.titanos.compute.ComputeEnv
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.LocalComputeUi
import io.github.ra5on.titanos.compute.SwitchRow
import io.github.ra5on.titanos.compute.errorText
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.compute.tOr
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.Divider
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.theme.warnInk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val TEMPLATES = listOf("linux", "windows", "other")

/** Schon gelesene Daten des Formulars (Bildtests). */
class FormPreload(val status: VmStatus, val host: VmHost, val hardware: Hardware, val shares: List<Share>, val media: List<MediaEntry>, val volumes: List<Volume>)

/** Werte des Formulars einer VM (VmForm.svelte), als Zustand für die Abschnitte. */
@Stable
class VmFormState(val existing: Vm?) {
    var template by mutableStateOf(existing?.template ?: "linux")
    var chosenDirectory by mutableStateOf(existing?.directory ?: "")
    var reuseImageFolder by mutableStateOf(true)
    var displayName by mutableStateOf(existing?.label ?: "")
    var description by mutableStateOf(existing?.description ?: "")
    var vcpus by mutableStateOf(existing?.vcpus ?: 2)
    var memoryMiB by mutableStateOf(existing?.memoryMiB ?: Math.round(2.0 * GB / MIB))
    var pinning by mutableStateOf(!existing?.cpuPin.isNullOrEmpty())
    var pinned by mutableStateOf(existing?.cpuPin.orEmpty())
    var exclusive by mutableStateOf(existing?.exclusive ?: false)
    var firmware by mutableStateOf(existing?.firmware?.ifEmpty { null } ?: "uefi")
    var secure by mutableStateOf(existing?.tpm ?: false)
    val disks = mutableStateListOf<DiskDraft>()
    var iso by mutableStateOf(existing?.iso ?: "")
    var virtioISO by mutableStateOf(existing?.virtioISO ?: "")
    var virtioPending by mutableStateOf(false)
    var autostart by mutableStateOf(existing?.autostart ?: false)
    var schedule by mutableStateOf(scheduleDraft(existing?.powerSchedule))
    val folders = mutableStateListOf<VmFolder>().apply { addAll(existing?.folders.orEmpty()) }
    var autoGPU by mutableStateOf(existing?.autoGPU ?: false)
    var pci by mutableStateOf(existing?.pci.orEmpty())
    var usb by mutableStateOf(existing?.usb.orEmpty())
    var net by mutableStateOf(existing?.network ?: "user")
    var bridgePending by mutableStateOf(false)
    val grow = mutableStateMapOf<Int, Long>()
    var touched = false
    var edited by mutableStateOf(false)

    val vcpuCount: Int get() = if (pinning) pinned.size else vcpus

    fun snapshot(): String = listOf(
        template, chosenDirectory, reuseImageFolder, displayName, description, vcpus, memoryMiB, pinning, pinned, exclusive,
        firmware, secure, disks.toList(), iso, virtioISO, autostart, schedule, folders.toList(), autoGPU, pci, usb, net,
    ).toString()
}

/** VM anlegen oder bearbeiten (VmForm.svelte und seine Abschnitte). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VmForm(
    env: ComputeEnv,
    api: VmApi,
    existing: Vm?,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
    onStartFailed: (String, Throwable) -> Unit = { _, _ -> },
    preload: FormPreload? = null,
) {
    val ui = LocalComputeUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val f = remember(existing?.name) { VmFormState(existing) }
    var status by remember { mutableStateOf(preload?.status) }
    var host by remember { mutableStateOf(preload?.host ?: VmHost()) }
    var hardware by remember { mutableStateOf(preload?.hardware) }
    var shares by remember { mutableStateOf(preload?.shares.orEmpty()) }
    var media by remember { mutableStateOf(preload?.media.orEmpty()) }
    var volumes by remember { mutableStateOf(preload?.volumes) }
    val partErrors = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Pair<String, String>?>(null) }
    var baseline by remember { mutableStateOf("") }
    var browsing by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    val running = existing?.running == true
    val mounted = volumes.orEmpty().filter { it.mounted }
    val free = { v: String -> freeOn(mounted, v) }

    suspend fun part(key: String, block: suspend () -> Unit) {
        partErrors.remove(key)
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            partErrors[key] = context.errorText(e)
        }
    }
    LaunchedEffect(reload) {
        launch {
            try {
                val res = api.status()
                status = res
                if (existing == null && !f.edited) {
                    f.vcpus = minOf(2, res.host.cpus)
                    f.net = if (res.bridge) "bridge" else "user"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = context.errorText(e) to ""
            }
        }
        launch { part("host") { host = api.host() } }
        launch { part("hardware") { hardware = api.hardware() } }
        launch { part("shares") { shares = api.shares() } }
        launch { part("media") { media = api.media() } }
        launch { runCatching { volumes = api.storage().volumes } }
    }
    // Eine erste Platte, sobald bekannt ist, wo sie liegen kann.
    LaunchedEffect(mounted.size) {
        if (existing == null && f.disks.isEmpty() && mounted.isNotEmpty() && !f.touched) {
            f.disks += DiskDraft("new", "qcow2", 64.0, mounted[0].name, "")
        }
    }
    // Windows 11 will TPM und Secure Boot: mit der Vorlage an, bei den anderen nicht angeboten.
    LaunchedEffect(f.template, f.firmware) {
        if (existing == null) f.secure = f.template == "windows" && f.firmware == "uefi"
        if (f.template != "windows") {
            f.virtioISO = ""
            f.virtioPending = false
        }
    }
    val snap = f.snapshot()
    LaunchedEffect(snap) { if (!f.edited) baseline = snap }
    val dirty = snap != baseline

    val taken = status?.vms.orEmpty().map { it.name }
    val name = existing?.name ?: newVmIdentifier(f.displayName, taken)
    val direct = directFolder(f.disks)
    val directory = f.chosenDirectory.trim().ifEmpty { if (f.reuseImageFolder) direct?.second ?: name else name }
    val duplicate = status?.vms.orEmpty().any { it.name != existing?.name && it.label.lowercase() == f.displayName.trim().lowercase() }
    val nameProblem = when {
        f.displayName.isEmpty() -> null
        !validVmDisplayName(f.displayName) -> t("vms.displayNameInvalid")
        duplicate -> t("vms.new.nameExists")
        else -> null
    }
    val openPoints = buildList {
        if (f.displayName.isBlank()) add(t("vms.form.openName")) else if (nameProblem != null) add(nameProblem)
        if (existing == null && f.disks.isEmpty() && f.iso.isBlank()) add(t("vms.form.openDisk"))
        f.disks.forEachIndexed { i, d -> if (diskBlocked(d, host.images, free)) add(t("vms.form.openDiskInvalid", "n" to i + 1)) }
        if (f.pinning && f.pinned.isEmpty()) add(t("vms.form.warnNone"))
        f.folders.forEachIndexed { i, folder -> folderProblem(f.folders, folder, i)?.let { add(t("vms.form.openFolder", "n" to i + 1, "problem" to t(it))) } }
        if (f.bridgePending) add(t("vms.form.openBridgePending")) else if (f.net == "bridge" && status?.bridge != true) add(t("vms.form.openBridge"))
        if (f.virtioPending) add(t("vms.form.openVirtio"))
        for (p in scheduleProblems(f.schedule)) add(t("vms.form.openSchedule", "problem" to t("vms.sched.problem.${p.key}", "n" to p.n)))
    }
    val blocked = busy || openPoints.isNotEmpty()

    fun problem(e: Throwable) {
        val code = (e as? ApiException)?.code ?: "internal"
        val detail = if (code in setOf("vm_failed", "hardware_incomplete_group", "invalid_folder")) e.message?.substringAfter(": ", "").orEmpty() else ""
        error = context.errorText(e) to detail
    }

    fun hardwareSettings() = VmUpdate(
        displayName = f.displayName.trim(),
        description = f.description,
        autostart = f.autostart,
        powerSchedule = schedulePayload(f.schedule),
        vcpus = f.vcpuCount,
        memoryMiB = f.memoryMiB,
        cpuPin = if (f.pinning) f.pinned else emptyList(),
        exclusive = f.pinning && f.exclusive,
        iso = f.iso.trim(),
        virtioISO = f.virtioISO.trim(),
        folders = f.folders.map { VmFolder(it.path.trim().trimEnd('/'), it.tag, it.readOnly) },
        pci = f.pci,
        autoGPU = f.autoGPU,
        usb = f.usb,
        network = f.net,
    )

    fun create(start: Boolean) {
        busy = true
        error = null
        scope.launch {
            try {
                val h = hardwareSettings()
                val made = api.create(
                    VmCreate(
                        name = name,
                        directory = directory.takeIf { it != name },
                        volume = if (f.reuseImageFolder && direct != null) direct.first else null,
                        displayName = h.displayName,
                        description = h.description,
                        template = f.template,
                        firmware = f.firmware,
                        autostart = h.autostart,
                        powerSchedule = h.powerSchedule,
                        tpm = f.secure,
                        secureBoot = f.secure,
                        vcpus = h.vcpus,
                        memoryMiB = h.memoryMiB,
                        cpuPin = h.cpuPin,
                        exclusive = h.exclusive,
                        iso = h.iso,
                        virtioISO = h.virtioISO,
                        folders = h.folders,
                        pci = h.pci,
                        autoGPU = h.autoGPU,
                        usb = h.usb,
                        network = h.network,
                        disks = f.disks.map { d ->
                            if (d.mode == "direct" || d.mode == "block") NewDisk(path = d.path)
                            else NewDisk(format = d.format, sizeBytes = Math.round(d.sizeGB * GB), volume = d.volume, source = d.path.takeIf { d.mode == "copy" })
                        },
                        start = start && f.disks.none { it.mode == "copy" },
                    ),
                )
                made.startError?.let { onStartFailed(name, ApiException(409, it.code, it.message)) }
                baseline = f.snapshot()
                onDone(name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem(e)
            } finally {
                busy = false
            }
        }
    }

    fun save() {
        val vm = existing ?: return
        busy = true
        error = null
        scope.launch {
            try {
                api.update(vm.name, hardwareSettings())
                baseline = f.snapshot()
                onDone(vm.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem(e)
            } finally {
                busy = false
            }
        }
    }

    fun growDisk(index: Int) {
        val vm = existing ?: return
        val gb = f.grow[index] ?: return
        busy = true
        error = null
        scope.launch {
            try {
                api.grow(vm.name, index, gb * GB)
                f.grow.remove(index)
                reload++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem(e)
            } finally {
                busy = false
            }
        }
    }

    io.github.ra5on.titanos.ui.components.ProtectWindow(dirty, busy)
    fun leave() {
        if (dirty && !busy) {
            ui.confirm(Ask(ui.text("shares.unsaved"), ui.text(if (existing != null) "vms.form.unsavedEdit" else "vms.form.unsavedNew"), ui.text("shares.discard")) { onCancel() })
        } else {
            onCancel()
        }
    }
    BackHandler(enabled = dirty && !busy) { leave() }

    val wide = currentWidthIsWide()
    Box(Modifier.fillMaxSize()) {
        val summary: @Composable () -> Unit = {
            Summary(f, existing, status, mounted, error, openPoints, busy, blocked, onSave = ::save, onCreate = ::create, onCancel = ::leave)
        }
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)
                    .semantics { },
            ) {
                host.virt?.let { v -> virtAdvice(v).forEach { NoticeBox(NoticeLevel.Warn, tOr(it, it)) } }
                if (host.virt == null && status?.kvm == false) NoticeBox(NoticeLevel.Warn, t("vms.noKvm"))
                if (volumes != null && mounted.isEmpty()) NoticeBox(NoticeLevel.Warn, t("vms.new.needVolume"))
                if (running) NoticeBox(NoticeLevel.Warn, t("vms.form.running"))
                GeneralSection(f, existing, nameProblem, busy, directory, direct)
                CpuSection(f, status, host, existing, running, busy, partErrors["host"]) { reload++ }
                DiskSection(f, existing, host, mounted, directory, running, busy, partErrors["host"], ::growDisk) { reload++ }
                InstallSection(api, f, media, running, existing, mounted, partErrors["media"], onBrowse = { browsing = true }) { reload++ }
                ConnectionsSection(api, f, status, hardware, shares, existing, running, partErrors["hardware"], partErrors["shares"], onRetry = { reload++ }, onBridgeReady = {
                    scope.launch { runCatching { status = api.status().also { if (existing == null && it.bridge) f.net = "bridge" } } }
                })
                Group(t("vms.sched.title")) { ScheduleSection(f) }
                if (!wide) summary()
            }
            if (wide) {
                Column(Modifier.widthIn(max = 340.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(end = 16.dp, top = 8.dp, bottom = 24.dp)) { summary() }
            }
        }
    }
    if (browsing) {
        IsoPickerSheet(api, t("vms.iso.title"), initial = f.iso, submit = t("vms.iso.pick"), onPick = { f.iso = it; f.edited = true; browsing = false }, onClose = { browsing = false })
    }
}

/** Ob neben dem Formular Platz für die Zusammenfassung ist (ab 900 dp). */
@Composable
private fun currentWidthIsWide(): Boolean = io.github.ra5on.titanos.ui.currentWidth().sidebar

/** Hinweise zur Virtualisierung wie virtAdvice im Web (nur Probleme). */
fun virtAdvice(v: Virtualization): List<String> {
    if (!v.cpuFlag || !v.kvm) return listOfNotNull("hwcheck.virt.off.${v.vendor}", "hwcheck.virt.byFirmware".takeIf { v.disabledByFirmware })
    if (v.iommu) return emptyList()
    return listOf(if (v.iommuTable && v.vendor != "other") "hwcheck.iommu.table.${v.vendor}" else "hwcheck.iommu.off.${v.vendor}")
}

/** Zeitplan im Formular (VmSchedule.svelte). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSection(f: VmFormState) {
    val d = f.schedule
    fun set(next: ScheduleDraft) {
        f.schedule = next
        f.edited = true
    }
    SwitchRow(t("vms.sched.enabled"), d.enabled, { set(d.copy(enabled = it)) }, sub = t("vms.sched.hint"))
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (d.rules.isEmpty()) Muted(t("vms.sched.none"))
        d.rules.forEachIndexed { index, rule ->
            if (index > 0) Divider(Modifier.padding(vertical = 6.dp))
            fun setRule(r: PowerRule) = set(d.copy(rules = d.rules.toMutableList().also { it[index] = r }))
            Choice(t("vms.sched.action", "n" to index + 1), listOf("start" to t("vms.sched.start"), "stop" to t("vms.sched.stop")), rule.action, { setRule(rule.copy(action = it)) })
            TimeField(t("vms.sched.time", "n" to index + 1), rule.time) { setRule(rule.copy(time = it)) }
            Muted(t("vms.sched.days", "n" to index + 1))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (day in WEEK) {
                    val on = day in rule.days
                    Tool((if (on) "✓ " else "") + t("backup.dayShort.$day"), null, { setRule(rule.copy(days = if (on) rule.days - day else (rule.days + day).distinct())) })
                }
            }
            Tool(t("vms.sched.remove", "n" to index + 1), TitanIcons.trash, { set(d.copy(rules = d.rules.toMutableList().also { it.removeAt(index) })) }, danger = true)
        }
        Tool(t("vms.sched.add"), TitanIcons.plus, { set(d.copy(rules = d.rules + newRule(d.rules), enabled = true)) }, enabled = d.rules.size < MAX_RULES)
    }
    if (d.rules.any { it.action == "stop" }) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Choice(
                t("vms.sched.timeout"),
                timeoutChoices(d.stopTimeout).map { sec -> sec.toString() to if (sec % 60 == 0) t("vms.sched.minutes", "n" to sec / 60) else t("vms.sched.seconds", "n" to sec) },
                d.stopTimeout.toString(),
                { set(d.copy(stopTimeout = it.toInt())) },
                hint = t("vms.sched.timeoutHint"),
            )
        }
        SwitchRow(t("vms.sched.forceOff"), d.forceOff, { set(d.copy(forceOff = it)) }, sub = if (d.forceOff) t("vms.sched.forceOffHint") else null)
    }
}

/** Uhrzeit hh:mm als Textfeld mit Prüfung. */
@Composable
fun TimeField(label: String, value: String, onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    val valid = Regex("^([01]\\d|2[0-3]):[0-5]\\d$").matches(text)
    Field(label, text, { v ->
        val digits = v.filter { it.isDigit() || it == ':' }.take(5)
        text = if (digits.length == 4 && ':' !in digits) digits.substring(0, 2) + ":" + digits.substring(2) else digits
        if (Regex("^([01]\\d|2[0-3]):[0-5]\\d$").matches(text)) onChange(text)
    }, placeholder = "07:00", keyboard = KeyboardOptions(keyboardType = KeyboardType.Number), error = if (!valid) s(R.string.vms_time_invalid) else null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(
    f: VmFormState,
    existing: Vm?,
    status: VmStatus?,
    volumes: List<Volume>,
    error: Pair<String, String>?,
    openPoints: List<String>,
    busy: Boolean,
    blocked: Boolean,
    onSave: () -> Unit,
    onCreate: (Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    Group(t("vms.new.summary")) {
        FactRow(t("vms.new.name"), f.displayName.trim().ifEmpty { "–" })
        FactRow(t("vms.new.template"), t("vms.template.${f.template}"), divider = true)
        FactRow(t("vms.new.vcpus"), "${f.vcpuCount}" + if (f.pinning) " (CPU ${f.pinned.joinToString(", ").ifEmpty { "–" }})" else "", divider = true, mono = true)
        FactRow(t("vms.new.memory"), formatBytes(f.memoryMiB * MIB), divider = true, mono = true)
        if (existing == null) {
            FactRow(
                t("vms.new.step3"),
                f.disks.joinToString(", ") { d -> if (d.mode == "block" || d.mode == "direct") d.path.substringAfterLast('/') else "${formatDecimal(d.sizeGB)} GB ${if (d.format == "raw") "img" else "qcow2"} (${d.volume})" }.ifEmpty { "–" },
                divider = true,
                mono = true,
            )
        }
        val netText = if (f.net.startsWith("network:")) status?.networks?.firstOrNull { "network:${it.id}" == f.net }?.name ?: f.net else t(if (f.net == "bridge") "vms.form.netBridge" else "vms.form.netUser")
        FactRow(t("vms.form.network"), netText, divider = true)
        FactRow(t("vms.autostart"), t(if (f.autostart) "vms.ov.yes" else "vms.ov.no"), divider = true)
        FactRow(t("vms.sched.title"), if (f.schedule.enabled) t("vms.sched.count", "n" to f.schedule.rules.size) else t("vms.ov.no"), divider = true)
        FactRow(t("vms.new.medium"), f.iso.trim().substringAfterLast('/').ifEmpty { "–" }, divider = true, mono = true)
        FactRow(t("vms.form.step4"), (f.pci + f.usb).joinToString(", ").ifEmpty { "–" }, divider = true, mono = true)
        FactRow(t("vms.form.step5"), f.folders.joinToString(", ") { it.tag }.ifEmpty { "–" }, divider = true, mono = true)
    }
    error?.let { (text, detail) -> NoticeBox(NoticeLevel.Error, text, detail = detail) }
    if (openPoints.isNotEmpty() && !busy) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(t("vms.form.open"), style = TitanType.body, color = Titan.colors.warnInk)
            openPoints.forEach { Text("• $it", style = TitanType.body, color = Titan.colors.warnInk) }
        }
    }
    FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (existing != null) {
            TitanButton(t("vms.submit.edit"), onSave, kind = ButtonKind.Primary, enabled = !blocked)
            TitanButton(t("common.cancel"), onCancel, enabled = !busy)
        } else {
            if (f.disks.any { it.mode == "copy" }) Muted(t("vms.form.copyNote"))
            TitanButton(t("vms.new.createStart"), { onCreate(true) }, kind = ButtonKind.Primary, enabled = !blocked && status?.kvm == true && f.disks.none { it.mode == "copy" })
            TitanButton(t("vms.new.createOnly"), { onCreate(false) }, enabled = !blocked)
            TitanButton(t("common.cancel"), onCancel, enabled = !busy)
        }
    }
}
