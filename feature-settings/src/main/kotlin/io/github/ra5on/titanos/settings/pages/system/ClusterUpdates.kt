package io.github.ra5on.titanos.settings.pages.system

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.settings.common.LocalEnv
import io.github.ra5on.titanos.settings.common.a
import io.github.ra5on.titanos.settings.common.bool
import io.github.ra5on.titanos.settings.common.errorOf
import io.github.ra5on.titanos.settings.common.jobj
import io.github.ra5on.titanos.settings.common.o
import io.github.ra5on.titanos.settings.common.objects
import io.github.ra5on.titanos.settings.common.str
import io.github.ra5on.titanos.ui.components.Banner
import io.github.ra5on.titanos.ui.components.RadioList
import io.github.ra5on.titanos.ui.components.CheckRow
import io.github.ra5on.titanos.ui.components.DialogAction
import io.github.ra5on.titanos.ui.components.ConfirmDialog
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.LocalOverlays
import io.github.ra5on.titanos.ui.components.SettingGroup
import io.github.ra5on.titanos.ui.components.SettingRow
import io.github.ra5on.titanos.ui.components.SmallButton
import io.github.ra5on.titanos.ui.components.Tone
import io.github.ra5on.titanos.ui.guard.Guard
import io.github.ra5on.titanos.ui.guard.GuardAction
import io.github.ra5on.titanos.ui.i18n.t
import io.github.ra5on.titanos.ui.i18n.tr
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanType
import io.github.ra5on.titanos.ui.web.WebIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Die Knoten des Clusters (ClusterUpdates.svelte): Version, neuere Version, Stand von „Alle Knoten aktualisieren“. */
@Composable
internal fun ClusterUpdates() {
    val env = LocalEnv.current
    val ov = LocalOverlays.current
    var cluster by remember { mutableStateOf("") }
    var nodes by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var available by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var run by remember { mutableStateOf<JsonObject?>(null) }
    suspend fun load() {
        try {
            val res = env.api.obj("cluster/nodes")
            nodes = if (res.bool("manages")) res.a("nodes").objects() else emptyList()
            if (nodes.isNotEmpty() && cluster.isEmpty()) cluster = env.api.obj("cluster").o("cluster").str("name")
            run = env.api.obj("cluster/update")["run"] as? JsonObject
        } catch (_: Exception) {
            nodes = emptyList()
        }
    }
    LaunchedEffect(Unit) {
        load()
        for (node in nodes) {
            if (!node.bool("online")) continue
            runCatching { nodeUpdate(env, node) }.getOrNull()?.let { available = available + (node.str("id") to it.second) }
        }
        while (true) {
            delay(4000)
            if (run?.bool("running") == true) load()
        }
    }
    if (nodes.size <= 1) return
    SettingGroup(t("cluster.updatesOf", "name" to cluster), tools = {
        SmallButton(t("cluster.updateAll"), { ov.show { close -> UpdateAllDialog(nodes, close) { run = it } } }, kind = ButtonKind.Primary, icon = WebIcons["download"], enabled = run?.bool("running") != true)
    }) {
        for (node in nodes) {
            val r = run?.a("nodes")?.objects()?.firstOrNull { it.str("id") == node.str("id") }
            val next = r?.str("to")?.ifEmpty { null } ?: available[node.str("id")].orEmpty()
            SettingRow(
                node.str("name"),
                icon = WebIcons["tailnet"],
                badge = if (node.bool("self")) t("cluster.thisNode") else null,
                desc = "${t("cluster.updateNow")}: ${node.str("version").ifEmpty { "–" }}" + if (next.isNotEmpty()) " · ${t("cluster.updateNew")}: $next" else "",
                control = {
                    when {
                        r != null -> Text(
                            t("cluster.run.${r.str("state")}") + r.str("error").let { if (it.isNotEmpty()) ": $it" else "" },
                            style = TitanType.rowSub, color = if (r.str("state") == "failed") Titan.colors.errorText else Titan.colors.text,
                        )
                        !node.bool("online") -> ToneChip(t("cluster.offline"), Tone.Error)
                        available[node.str("id")].orEmpty().isNotEmpty() -> ToneChip(t("cluster.updateAvailable"), Tone.Info)
                        else -> ToneChip(t("cluster.updateCurrent"), Tone.Ok)
                    }
                },
            )
        }
        if (run?.bool("running") == true) Muted(t(if (run.bool("parallel")) "cluster.runningParallel" else "cluster.runningSerial"))
    }
}

/** Version und neuere Version eines Knotens (nodeUpdate im Web): (version, available, kind). */
private suspend fun nodeUpdate(env: io.github.ra5on.titanos.settings.common.SettingsEnv, node: JsonObject): Triple<String, String, String> {
    val st = env.api.obj(if (node.bool("self")) "update" else "cluster/nodes/" + java.net.URLEncoder.encode(node.str("id"), "UTF-8").replace("+", "%20") + "/api/update")
    val v = st.str("version")
    val av = (st["available"] as? JsonObject)?.str("version")?.takeIf { it != v }.orEmpty()
    return Triple(v, av, st.str("kind"))
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.UpdateAllDialog(nodes: List<JsonObject>, close: () -> Unit, onStarted: (JsonObject) -> Unit) {
    val env = LocalEnv.current
    val tr = tr()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(nodes.associate { it.str("id") to Triple("", "", "loading") }) }
    var chosen by remember { mutableStateOf<List<String>>(emptyList()) }
    var parallel by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        for (n in nodes) launch {
            val id = n.str("id")
            try {
                val (_, av, kind) = nodeUpdate(env, n)
                rows = rows + (id to Triple(av, kind, "ok"))
                if (av.isNotEmpty() && id !in chosen) chosen = chosen + id
            } catch (_: Exception) {
                rows = rows + (id to Triple("", "", "failed"))
            }
        }
    }
    ConfirmDialog(
        title = t("cluster.updateAllTitle"),
        text = null,
        actions = listOf(
            DialogAction(t("cluster.updateStart", "count" to chosen.size)) {
                if (busy || chosen.isEmpty()) return@DialogAction
                Guard.require(context, GuardAction.Updates) {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            val answer = env.api.post("cluster/update", jobj("nodes" to chosen, "parallel" to parallel)) as? JsonObject
                            answer?.get("run")?.let { it as? JsonObject }?.let(onStarted)
                            close()
                        } catch (e: Exception) {
                            error = tr.errorOf(e)
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            DialogAction(t("common.cancel")) { if (!busy) close() },
        ),
        onDismiss = { if (!busy) close() },
        body = {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in nodes) {
                    val id = n.str("id")
                    val (av, kind, state) = rows[id] ?: Triple("", "", "loading")
                    val info = when {
                        !n.bool("online") -> t("cluster.offline")
                        state == "loading" -> t("common.loading")
                        state == "failed" -> t("cluster.updateUnknown")
                        av.isNotEmpty() -> t(if (kind == "app") "cluster.updateKindApp" else "cluster.updateKindSystem")
                        else -> t("cluster.updateCurrent")
                    }
                    CheckRow(
                        id in chosen,
                        { on -> chosen = if (on) chosen + id else chosen - id },
                        n.str("name") + if (n.bool("self")) " · " + t("cluster.thisNode") else "",
                        desc = "${t("cluster.updateNow")}: ${n.str("version").ifEmpty { "–" }} · ${t("cluster.updateNew")}: ${if (state == "loading") "–" else av.ifEmpty { "–" }} · $info",
                        enabled = n.bool("online"),
                    )
                }
                Text(t("cluster.updateOrder"), style = TitanType.body.copy(fontWeight = FontWeight.SemiBold), color = Titan.colors.text)
                RadioList(parallel, listOf(
                    Triple(false, t("cluster.updateSerial"), t("cluster.updateSerialHint")),
                    Triple(true, t("cluster.updateParallel"), t("cluster.updateParallelHint")),
                ), { parallel = it })
                Muted(t("cluster.updateAllHint"))
                if (error.isNotEmpty()) Banner(error, tone = Tone.Error)
            }
        },
    )
}

/** Kernel-Namen wie „6.12.57+deb13-amd64“ dürfen nach „+“ umbrechen (wie nach „-“), nie mitten in einer Zahl. */
internal fun breakable(kernel: String): String = kernel.replace("+", "+\u200B")
