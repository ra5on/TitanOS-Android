package io.github.ra5on.titanos

import io.github.ra5on.titanos.compute.personalCatalog

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.ra5on.titanos.home.HOME_WIDGET_KINDS
import io.github.ra5on.titanos.home.HomeModel
import io.github.ra5on.titanos.home.HomeScreen
import io.github.ra5on.titanos.home.PhonePrefs
import io.github.ra5on.titanos.home.WidgetItem
import io.github.ra5on.titanos.home.homePrograms
import io.github.ra5on.titanos.home.programKey
import kotlinx.coroutines.launch

@Composable
internal fun homeModel(graph: AppGraph, api: io.github.ra5on.titanos.net.TitanApi, pairing: io.github.ra5on.titanos.net.Pairing): HomeModel {
    // Je Kopplung (und Cluster-Knoten) ein eigenes Modell, sonst behielte es nach neuem Koppeln die alte Verbindung.
    return viewModel(key = "home-" + graph.activeId + "-" + pairing.device + "-" + pairing.node + "-" + pairing.addresses.hashCode()) {
        val compute = io.github.ra5on.titanos.compute.ComputeAccess.forPairing(graph.shared, pairing, graph.sessions)
        HomeModel(api, { graph.sessions.user?.role ?: "user" }, pairing.nodeName.ifBlank { pairing.hostname }, ownApps = {
            compute.personalCatalog(direct = pairing.node.isEmpty())
        }) { kind ->
            // Widgets „Container“ und „VMs“ mit denselben Listen wie am Arbeitsplatz.
            val data = io.github.ra5on.titanos.workspace.DeskData(compute)
            if (kind == "docker") {
                data.dockerList()
                data.docker?.map { WidgetItem(it.key, it.label, it.running) }
            } else {
                data.vmList()
                data.vms?.map { WidgetItem(it.key, it.label, it.running) }
            }
        }
    }
}

@Composable
internal fun WorkspaceHomeEditor(graph: AppGraph, close: () -> Unit) {
    val api = graph.api ?: return
    val pairing = graph.pairing ?: return
    val home = homeModel(graph, api, pairing)
    val store = rememberHomeStore(graph)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<PhonePrefs?>(null) }
    var saving by remember { mutableStateOf(false) }
    val programs = homePrograms(home.state.programs)
    LaunchedEffect(home) { home.load() }
    val current = draft
    if (current == null) {
        HomeDockSettingsHost(graph, store, programs, onEdit = {
            val keys = programs.map { programKey(it.id) }
            val own = store.own.copy(useWeb = false)
            draft = io.github.ra5on.titanos.home.ownLayout(own, io.github.ra5on.titanos.home.phoneLayout(own, keys, 10_000), keys)
        }, onBack = close, editReady = !home.state.loading && home.state.problem == null)
    } else {
        io.github.ra5on.titanos.ui.components.ProtectWindow(true, saving)
        HomeScreen(
            state = home.state, prefs = store.shown, draft = current, onDraft = { if (!saving) draft = it },
            onDone = { value ->
                if (!saving) scope.launch {
                    saving = true
                    if (store.save(value)) draft = null
                    else Toast.makeText(context, io.github.ra5on.titanos.home.R.string.home_save_failed, Toast.LENGTH_LONG).show()
                    saving = false
                }
            },
            onProgram = {}, onSearch = {}, onNotifications = {}, onMenu = {}, showMenu = false,
            widgetsAllowed = HOME_WIDGET_KINDS.filter { it !in setOf("docker", "vms") || programs.any { p -> p.id == it } },
        )
    }
}
