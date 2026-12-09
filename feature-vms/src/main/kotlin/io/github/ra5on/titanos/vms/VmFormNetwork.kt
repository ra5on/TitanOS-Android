package io.github.ra5on.titanos.vms

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.compute.Choice
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.SwitchRow
import io.github.ra5on.titanos.compute.errorText
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.compute.tOr
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.ui.components.Divider
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConnectionsSection(
    api: VmApi,
    f: VmFormState,
    status: VmStatus?,
    hardware: Hardware?,
    shares: List<Share>,
    existing: Vm?,
    running: Boolean,
    hardwareError: String?,
    sharesError: String?,
    onRetry: () -> Unit,
    onBridgeReady: () -> Unit,
) {
    fun usedElsewhere(id: String) = hardware?.usedBy?.get(id).orEmpty().filter { it != existing?.name }
    Group(t("vms.form.connections")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            val options = buildList {
                add("user" to t("vms.form.netUser"))
                if (status?.bridge == true || f.net == "bridge") add("bridge" to t("vms.form.netBridge"))
                status?.networks.orEmpty().filter { it.bridge }.forEach { add("network:${it.id}" to it.name + if (it.vlan != 0) " · VLAN ${it.vlan}" else "") }
            }
            Choice(t("vms.form.network"), options, f.net, { f.net = it; f.edited = true }, enabled = !running, hint = if (status?.bridge != true) t("vms.form.netNoBridge") + " " + t("netcfg.title") else null)
            if (!running) BridgeSetup(api, onState = { ready, pending ->
                f.bridgePending = pending
                if (ready) onBridgeReady()
            })
        }
        Divider()
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(t("vms.form.step4") + " (${f.pci.size + f.usb.size})", style = TitanType.rowTitle, color = Titan.colors.text, modifier = Modifier.padding(vertical = 6.dp))
            Muted(t("vms.form.explicitDevices"))
            hardwareError?.let { NoticeBox(NoticeLevel.Error, it) { Tool(t("common.retry"), TitanIcons.restart, onRetry) } }
            val hw = hardware?.hardware
            if (hw != null && !hw.iommu && hw.pci.isNotEmpty()) WarnText(t("hardware.noIommu"))
            hw?.pci.orEmpty().forEach { device ->
                val elsewhere = usedElsewhere(device.address)
                val notes = buildList {
                    add(device.address + " · ${device.vendor}:${device.device}" + if (device.companions.isNotEmpty()) " · " + t("hardware.companions", "list" to device.companions.joinToString(", ")) else "")
                    if (!device.passable) add(tOr("hardware.reason.${device.reason}", device.reason))
                    else {
                        if (device.primary) add(t("hardware.warnPrimary"))
                        if (device.kind == "igpu") add(t("hardware.warnIgpu"))
                        if (elsewhere.isNotEmpty()) add(t("hardware.alsoIn", "vms" to elsewhere.joinToString(", ")))
                    }
                }
                SwitchRow(
                    "${t("hardware.kind.${device.kind}")} · ${device.vendorName.ifEmpty { device.vendor }}",
                    device.address in f.pci,
                    { f.pci = togglePci(f.pci, device.address, device.companions); f.edited = true },
                    sub = notes.joinToString("\n"),
                    enabled = device.passable && !running,
                )
                if (device.address in f.pci) {
                    for (address in device.companions) {
                        SwitchRow(
                            t("vms.form.companion", "address" to address),
                            address in f.pci,
                            { f.pci = toggle(f.pci, address); f.edited = true },
                            sub = t("vms.form.requiredCompanions", "list" to device.companions.joinToString(", ")),
                            enabled = !running,
                        )
                    }
                }
            }
            hw?.usb.orEmpty().forEach { device ->
                val elsewhere = usedElsewhere(device.id)
                val notes = buildList {
                    add(device.id + " · " + t("hardware.port", "port" to device.port))
                    if (device.stick) add(t("hardware.stick"))
                    if (device.duplicate) add(t("hardware.duplicate"))
                    if (elsewhere.isNotEmpty()) add(t("hardware.alsoIn", "vms" to elsewhere.joinToString(", ")))
                }
                SwitchRow("USB · ${device.name.ifEmpty { device.id }}", device.id in f.usb, { f.usb = toggle(f.usb, device.id); f.edited = true }, sub = notes.joinToString("\n"), enabled = !device.stick && !running)
            }
            if (hw != null && hw.pci.isEmpty() && hw.usb.isEmpty()) Muted(t("vms.form.noDevices"))
            SwitchRow(t("hardware.autoGPU"), f.autoGPU, { f.autoGPU = it; f.edited = true }, sub = t("hardware.autoGPUHint"), enabled = !running)
            if (f.pci.isNotEmpty()) Muted(t("vms.form.passNote"))
        }
        Divider()
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(t("vms.form.step5") + " (${f.folders.size})", style = TitanType.rowTitle, color = Titan.colors.text, modifier = Modifier.padding(vertical = 6.dp))
            sharesError?.let { NoticeBox(NoticeLevel.Error, it) { Tool(t("common.retry"), TitanIcons.restart, onRetry) } }
            if (f.folders.isEmpty()) Muted(t("vms.form.noFolders"))
            f.folders.forEachIndexed { index, folder ->
                if (index > 0) Divider(Modifier.padding(vertical = 6.dp))
                val issue = if (folder.path.isNotEmpty() || folder.tag.isNotEmpty()) folderProblem(f.folders, folder, index) else null
                if (shares.isNotEmpty()) {
                    Choice(t("vms.form.folderOnNas"), (shares.map { it.path to "${it.name} · ${it.path}" } + listOf(folder.path to folder.path)).distinctBy { it.first }, folder.path, { p ->
                        f.folders[index] = folder.copy(path = p); f.edited = true
                    }, enabled = !running)
                }
                Field(t("vms.form.folderOnNas"), folder.path, { f.folders[index] = folder.copy(path = it); f.edited = true }, placeholder = "/mnt/…", enabled = !running)
                Field(t("vms.form.folderInVm"), folder.tag, { f.folders[index] = folder.copy(tag = it); f.edited = true }, placeholder = t("vms.form.folderName"), enabled = !running, error = issue?.let { t(it) })
                Choice(t("vms.form.folderAccess"), listOf("rw" to t("editor.readWrite"), "ro" to t("editor.readOnly")), if (folder.readOnly) "ro" else "rw", { f.folders[index] = folder.copy(readOnly = it == "ro"); f.edited = true }, enabled = !running)
                Tool(t("vms.form.folderRemove"), TitanIcons.trash, { f.folders.removeAt(index); f.edited = true }, enabled = !running, danger = true)
            }
            Tool("+ " + t("vms.form.addFolder"), null, {
                f.folders += VmFolder(shares.firstOrNull()?.path.orEmpty(), shares.firstOrNull()?.name.orEmpty(), false)
                f.edited = true
            }, enabled = !running && f.folders.size < 8)
            if (f.folders.isNotEmpty()) {
                Muted(t(if (f.template == "windows") "vms.form.folderWindows" else "vms.form.folderLinux"), Modifier.padding(top = 6.dp))
                if (f.template != "windows") {
                    Text("mount -t virtiofs ${f.folders[0].tag.ifEmpty { "<name>" }} /mnt", style = TitanType.small.copy(fontFamily = io.github.ra5on.titanos.ui.generated.TitanFonts.mono), color = Titan.colors.text)
                }
            }
        }
    }
}

/** Netzwerkbrücke für eine eigene Adresse der VM einrichten (NetworkBridgeSetup.svelte). */
@Composable
private fun BridgeSetup(api: VmApi, onState: (ready: Boolean, pending: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<BridgeStatus?>(null) }
    var busy by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf(false) }
    var choosePort by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var until by remember { mutableStateOf(0L) }
    val ready = status?.bridgeReady == true && status?.pending == null
    val pending = busy || waiting || status?.pending != null || (status == null && error.isEmpty())
    LaunchedEffect(ready, pending) { onState(ready, pending) }

    suspend fun load() {
        try {
            status = api.network()
            waiting = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (System.currentTimeMillis() < until) waiting = true else {
                waiting = false
                error = context.errorText(e)
            }
        }
    }
    LaunchedEffect(Unit) {
        load()
        while (true) {
            kotlinx.coroutines.delay(2000)
            if (!busy && (status?.pending != null || waiting)) load()
        }
    }
    fun enable() {
        if (busy || status?.pending != null) return
        busy = true
        error = ""
        until = System.currentTimeMillis() + 150_000
        scope.launch {
            try {
                // Die Umstellung kann diese Verbindung unterbrechen: dann weiter nachfragen.
                val res = kotlinx.coroutines.withTimeoutOrNull(8000) { api.enableBridge(port, false) }
                if (res != null) {
                    status = res
                    waiting = false
                    choosePort = false
                } else {
                    waiting = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                when (e.code) {
                    "network_bridge_port" -> choosePort = true
                    "unreachable", "network_pending" -> waiting = true
                    else -> {
                        error = context.errorText(e)
                        until = 0
                    }
                }
            } catch (e: Exception) {
                waiting = true
            } finally {
                busy = false
            }
        }
    }
    val st = status
    when {
        ready -> Muted("✓ " + t("bridge.ready"))
        st?.pending != null -> NoticeBox(NoticeLevel.Info, t("netcfg.pending", "seconds" to st.pendingSeconds)) {
            Tool(t("netcfg.keep"), TitanIcons.check, { settling = true; scope.launch { runCatching { api.settleNetwork("confirm") }.onFailure { error = context.errorText(it) }; load(); settling = false } }, enabled = !settling, primary = true)
            Tool(t("netcfg.back"), TitanIcons.back, { settling = true; scope.launch { runCatching { api.settleNetwork("revert") }.onFailure { error = context.errorText(it) }; load(); settling = false } }, enabled = !settling)
        }
        pending -> Muted(t("bridge.connecting"))
        st != null -> {
            Muted(t("bridge.hint"))
            if (choosePort) {
                Choice(t("bridge.port"), listOf("" to t("bridge.choosePort")) + st.interfaces.map { it.name to it.name + if (it.carrier) " · " + t("netcfg.linkUp") else "" }, port, { port = it })
            }
            Tool(t("bridge.enable"), TitanIcons.nodes, ::enable, enabled = !busy && (!choosePort || port.isNotEmpty()))
        }
    }
    if (error.isNotEmpty()) NoticeBox(NoticeLevel.Error, error) { Tool(t("ui.retry"), TitanIcons.restart, { error = ""; scope.launch { load() } }) }
}
