package io.github.ra5on.titanos.vms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.compute.Choice
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.SwitchRow
import io.github.ra5on.titanos.compute.errorText
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.compute.webText
import io.github.ra5on.titanos.ui.components.Divider
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiskSection(
    f: VmFormState,
    existing: Vm?,
    host: VmHost,
    volumes: List<Volume>,
    directory: String,
    running: Boolean,
    busy: Boolean,
    hostError: String?,
    onGrow: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    val locked = running || busy
    Group(t("vms.new.step3")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            hostError?.let { NoticeBox(NoticeLevel.Error, it) { Tool(t("common.retry"), TitanIcons.restart, onRetry) } }
            if (existing != null) {
                existing.disks.forEachIndexed { index, disk ->
                    if (index > 0) Divider(Modifier.padding(vertical = 6.dp))
                    Text(disk.path ?: disk.file, style = TitanType.rowTitle, color = Titan.colors.text)
                    Muted(
                        (disk.path?.let { t(if (it.startsWith("/dev/")) "vms.form.wholeDisk" else "vms.form.existingImage") } ?: "${if (disk.format == "raw") "img" else "qcow2"} · ${disk.volume}") +
                            " · " + formatBytes(disk.sizeBytes),
                    )
                    if (disk.path?.startsWith("/dev/") != true) {
                        val min = (disk.sizeBytes + GB - 1) / GB + 1
                        NumberField(t("vms.form.growTo"), f.grow[index] ?: 0, { f.grow[index] = it }, hint = t("vms.form.growNote"), unit = "GB", enabled = !locked)
                        Tool(t("vms.form.grow"), TitanIcons.plus, { onGrow(index) }, enabled = !busy && !running && (f.grow[index] ?: 0) >= min && (f.grow[index] ?: 0) <= 16384)
                    }
                }
            } else {
                val newDisks = f.disks.filter { it.mode == "new" || it.mode == "copy" }
                f.disks.forEachIndexed { index, disk ->
                    if (index > 0) Divider(Modifier.padding(vertical = 8.dp))
                    DiskEditor(f, index, disk, newDisks.indexOf(disk), host, volumes, directory, locked)
                }
                FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val freeDisks = host.disks.filter { it.usedBy.isEmpty() }
                    val last = f.disks.lastOrNull { it.volume.isNotEmpty() }?.volume ?: volumes.firstOrNull()?.name.orEmpty()
                    Tool("+ " + t("vms.form.addNew"), null, { f.touched = true; f.edited = true; f.disks += DiskDraft("new", "qcow2", 64.0, last) }, enabled = !locked && volumes.isNotEmpty() && f.disks.size < 8)
                    Tool("+ " + t("vms.form.addImage"), null, {
                        f.touched = true
                        f.edited = true
                        val image = host.images.firstOrNull()
                        f.disks += DiskDraft("copy", "qcow2", maxOf(1.0, Math.ceil((image?.virtualBytes ?: 0).toDouble() / GB)), last, image?.path.orEmpty())
                    }, enabled = !locked && volumes.isNotEmpty() && host.images.isNotEmpty() && f.disks.size < 8)
                    Tool("+ " + t("vms.form.addBlock"), null, {
                        f.touched = true
                        f.edited = true
                        f.disks += DiskDraft("block", "raw", 0.0, "", freeDisks.firstOrNull()?.path.orEmpty())
                    }, enabled = !locked && freeDisks.isNotEmpty() && f.disks.size < 8)
                }
                if (host.images.isEmpty()) Muted(t("vms.form.noImages"))
                Muted(t("vms.form.diskHelp") + ": " + t("vms.new.formats"), Modifier.padding(top = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiskEditor(f: VmFormState, index: Int, disk: DiskDraft, newIndex: Int, host: VmHost, volumes: List<Volume>, directory: String, locked: Boolean) {
    fun set(next: DiskDraft) {
        f.disks[index] = next
        f.edited = true
    }
    val file = diskFileName(0, maxOf(0, newIndex), disk.format)
    val path = if (disk.mode == "direct" || disk.mode == "block") disk.path else "/mnt/${disk.volume}/vms/${directory.ifEmpty { "<name>" }}/$file"
    val image = imageOf(host.images, disk)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                when (disk.mode) {
                    "block" -> t("vms.form.wholeDisk")
                    "direct" -> t("vms.form.existingImage")
                    else -> file
                },
                style = TitanType.rowTitle,
                color = Titan.colors.text,
            )
            Muted(t(if (index == 0) "vms.new.systemDisk" else "vms.new.dataDisk"))
        }
        Tool(t("vms.new.removeDisk", "file" to path), TitanIcons.trash, { f.touched = true; f.disks.removeAt(index); f.edited = true }, enabled = !locked, danger = true)
    }
    if (disk.mode == "new" || disk.mode == "copy") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { RadioRow("qcow2", disk.format == "qcow2", { set(disk.copy(format = "qcow2")) }, enabled = !locked) }
            Box(Modifier.weight(1f)) { RadioRow("img (raw)", disk.format == "raw", { set(disk.copy(format = "raw")) }, enabled = !locked) }
        }
    }
    if (disk.mode == "copy" || disk.mode == "direct") {
        val candidates = if (disk.mode == "direct") host.images.filter { (it.format == "qcow2" || it.format == "raw") && it.usedBy.isEmpty() } else host.images
        Choice(
            t("vms.form.image"),
            candidates.map { it.path to "${it.path} · ${it.format} · ${formatBytes(it.virtualBytes)}" + if (it.usedBy.isNotEmpty()) " · " + t("vms.form.usedBy", "vm" to it.usedBy) else "" },
            disk.path,
            { p ->
                val img = host.images.firstOrNull { it.path == p }
                set(disk.copy(path = p, sizeGB = if (img != null) maxOf(disk.sizeGB, Math.ceil(img.virtualBytes.toDouble() / GB)) else disk.sizeGB))
            },
            enabled = !locked,
        )
        Muted(t("vms.form.use"))
        RadioRow(t("vms.form.useCopy"), disk.mode == "copy", { set(disk.copy(mode = "copy", volume = disk.volume.ifEmpty { volumes.firstOrNull()?.name.orEmpty() })) }, enabled = !locked)
        RadioRow(
            t("vms.form.useDirect"),
            disk.mode == "direct",
            { set(disk.copy(mode = "direct")) },
            enabled = !locked && image != null && (image.format == "qcow2" || image.format == "raw") && image.usedBy.isEmpty(),
        )
    }
    if (disk.mode == "block") {
        Choice(t("vms.form.disk"), host.disks.filter { it.usedBy.isEmpty() }.map { it.path to "${it.device} · ${it.path}" }, disk.path, { set(disk.copy(path = it)) }, enabled = !locked)
    }
    if (disk.mode == "new" || disk.mode == "copy") {
        Text(t("vms.new.sizeOf", "file" to file) + ": ${formatDecimal(disk.sizeGB)} GB", style = TitanType.body, color = Titan.colors.text)
        Slider(
            value = disk.sizeGB.toFloat().coerceIn(8f, 2048f),
            onValueChange = { set(disk.copy(sizeGB = (Math.round(it / 8f) * 8).toDouble().coerceAtLeast(8.0))) },
            valueRange = 8f..2048f,
            enabled = !locked,
            colors = SliderDefaults.colors(),
        )
        NumberField(t("vms.new.size"), disk.sizeGB.toLong(), { set(disk.copy(sizeGB = it.toDouble().coerceAtMost(16384.0))) }, unit = "GB", enabled = !locked)
        if (disk.mode == "new") {
            Muted(t("vms.form.sizePresets"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (size in DISK_SIZES) Tool((if (disk.sizeGB == size.toDouble()) "✓ " else "") + "$size GB", null, { set(disk.copy(sizeGB = size.toDouble())) }, enabled = !locked)
            }
        }
        Muted(t("vms.new.place"), Modifier.padding(top = 6.dp))
        volumes.forEach { v ->
            RadioRow(t("vms.new.volume", "name" to v.name, "free" to formatBytes(v.free)), disk.volume == v.name, { set(disk.copy(volume = v.name)) }, enabled = !locked)
        }
    }
    val (note, warn) = diskNote(disk, host, volumes)
    if (warn) WarnText(note) else Muted(note)
    Muted("→ $path")
}

@Composable
private fun diskNote(disk: DiskDraft, host: VmHost, volumes: List<Volume>): Pair<String, Boolean> {
    if (disk.mode == "block") return t("vms.form.blockNote") to true
    if (disk.mode == "direct") return t("vms.form.directNote") to false
    val available = freeOn(volumes, disk.volume)
    val size = disk.sizeGB * GB
    val image = imageOf(host.images, disk)
    if (disk.mode == "copy" && image != null && size < image.virtualBytes) return t("vms.form.copyTooSmall", "size" to formatBytes(image.virtualBytes)) to true
    if (disk.format == "raw") {
        return if (size > available) t("vms.new.rawTooLarge", "free" to formatBytes(available)) to true
        else t("vms.new.rawNote", "free" to formatBytes(available - size.toLong())) to false
    }
    if (disk.mode == "copy" && image != null && size > image.virtualBytes) return t("vms.form.copyGrown") to false
    return if (size > available) t("vms.new.qcowOver", "free" to formatBytes(available)) to true else t("vms.new.qcowNote") to false
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstallSection(
    api: VmApi,
    f: VmFormState,
    media: List<MediaEntry>,
    running: Boolean,
    existing: Vm?,
    volumes: List<Volume>,
    mediaError: String?,
    onBrowse: () -> Unit,
    onRetry: () -> Unit,
) {
    Group(t("vms.form.installation")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            mediaError?.let { NoticeBox(NoticeLevel.Error, it) { Tool(t("common.retry"), TitanIcons.restart, onRetry) } }
            Field(t("vms.new.medium"), f.iso, { f.iso = it; f.edited = true }, placeholder = "/mnt/…/….iso", enabled = !running, hint = t(if (media.isNotEmpty()) "vms.new.mediumHint" else "vms.new.mediumNone"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tool(t("vms.iso.browse"), TitanIcons.folder, onBrowse, enabled = !running)
                if (f.iso.isNotEmpty()) Tool(t("vms.iso.clear"), TitanIcons.x, { f.iso = ""; f.edited = true }, enabled = !running)
            }
            if (f.template == "windows") {
                VirtioDrivers(
                    api = api,
                    volume = f.disks.firstOrNull { it.volume.isNotEmpty() }?.volume ?: volumes.firstOrNull()?.name.orEmpty(),
                    initial = existing?.virtioISO.orEmpty(),
                    defaultAuto = existing == null,
                    disabled = running,
                    onReady = { f.virtioISO = it },
                    onBusy = { f.virtioPending = it },
                )
            }
            SwitchRow(t("vms.autostartLabel"), f.autostart, { f.autostart = it; f.edited = true })
        }
    }
}

/** VirtIO-Treiber für Windows: automatisch laden oder eigenes Abbild (VirtIODrivers.svelte). */
@Composable
private fun VirtioDrivers(api: VmApi, volume: String, initial: String, defaultAuto: Boolean, disabled: Boolean, onReady: (String) -> Unit, onBusy: (Boolean) -> Unit) {
    val context = LocalContext.current
    var automatic by remember { mutableStateOf(defaultAuto) }
    var path by remember { mutableStateOf(initial) }
    var job by remember { mutableStateOf<MediaJob?>(null) }
    var error by remember { mutableStateOf("") }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(volume, automatic, disabled, retry) {
        if (!automatic || volume.isEmpty() || disabled) {
            onBusy(false)
            onReady(path)
            return@LaunchedEffect
        }
        onBusy(true)
        onReady("")
        error = ""
        job = null
        try {
            var current = api.virtio(volume)
            job = current
            while (true) {
                if (current.phase == "done" && !current.output.isNullOrEmpty()) {
                    path = current.output.orEmpty()
                    onReady(path)
                    onBusy(false)
                    break
                }
                if (current.phase in setOf("failed", "review", "cancelled")) {
                    error = current.error ?: context.webErrorText("error.media_failed")
                    break
                }
                kotlinx.coroutines.delay(1500)
                current = api.imports().jobs.orEmpty().firstOrNull { it.id == current.id } ?: current
                job = current
            }
        } catch (e: CancellationException) {
            onBusy(false)
            throw e
        } catch (e: Exception) {
            error = context.errorText(e)
        }
    }
    SwitchRow(t("media.virtioAuto"), automatic, { automatic = it }, sub = t("media.virtioHint"), enabled = !disabled)
    if (automatic && job?.phase != "done") {
        val j = job
        Muted(t("media.virtioLoading") + if (j != null && j.total > 0) " ${formatBytes(j.bytes)} / ${formatBytes(j.total)}" else "")
    }
    if (error.isNotEmpty()) NoticeBox(NoticeLevel.Error, error) { Tool(t("media.virtioRetry"), TitanIcons.restart, { retry++ }) }
    Field(t("media.driverISO"), path, { if (!automatic) { path = it; onReady(it) } }, enabled = !automatic && !disabled)
}

private fun android.content.Context.webErrorText(key: String): String = webText(key)
