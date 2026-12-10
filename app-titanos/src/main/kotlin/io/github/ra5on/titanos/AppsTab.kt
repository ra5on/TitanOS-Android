package io.github.ra5on.titanos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.home.Program
import io.github.ra5on.titanos.home.ProgramIcon
import io.github.ra5on.titanos.home.programLabel
import io.github.ra5on.titanos.ui.components.AppIcon
import io.github.ra5on.titanos.ui.components.BigTitle
import io.github.ra5on.titanos.ui.components.Chip
import io.github.ra5on.titanos.ui.components.Page
import io.github.ra5on.titanos.ui.components.SettingGroup
import io.github.ra5on.titanos.ui.components.SettingRow
import io.github.ra5on.titanos.ui.components.TextInput
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType

/** Eine Docker-App oder VM in der Liste: Schlüssel, Name, läuft. */
internal data class AppsEntry(val key: String, val label: String, val running: Boolean)

/** Filter oben im Reiter „Apps“ wie im Web (Alle, TitanOS, Docker-Apps, VMs). */
internal enum class AppsFilter { All, TitanOS, Docker, Vms }

/**
 * Die Einträge, die zu [query] und [filter] passen. Die Suche findet alle
 * Wörter im Namen, ohne Rücksicht auf Groß- und Kleinschreibung.
 */
internal fun <T> appsMatch(items: List<T>, label: (T) -> String, query: String): List<T> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return if (words.isEmpty()) items else items.filter { i -> label(i).lowercase().let { l -> words.all { it in l } } }
}

/**
 * Reiter „Apps“ (1.04, PLAN §148 C11/E, Entwurf B aus §121 wie im Web
 * `PhoneApps.svelte`): großer Titel, Suche, Filter als Pillen, dann die
 * Gruppen Docker-Apps (mit Zustand in Worten), TitanOS (alle Programme des
 * Kontos) und VMs (mit Zustand). Antippen öffnet das Programm, eine Docker-App
 * in Docker, eine VM unter Virtuelle Maschinen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppsTab(
    programs: List<Program>,
    docker: List<AppsEntry>?,
    vms: List<AppsEntry>?,
    canDocker: Boolean,
    canVms: Boolean,
    onProgram: (String) -> Unit,
    onDocker: (String) -> Unit,
    onVm: (String) -> Unit,
    load: suspend () -> Pair<Boolean, Boolean>,
    bottomBar: @Composable () -> Unit = {},
    disabled: List<Program> = emptyList(),
    catalog: io.github.ra5on.titanos.model.PersonalCatalog = io.github.ra5on.titanos.model.PersonalCatalog(),
    onChooseNas: () -> Unit = {},
) {
    val c = Titan.colors
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(AppsFilter.All) }
    var attempt by remember { mutableStateOf(0) }
    var result by remember(canDocker, canVms, attempt) { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    val hasDocker = canDocker || catalog.entries.any { it.docker } || programs.any { it.ownedApp?.docker == true }
    LaunchedEffect(canDocker, canVms, attempt) { result = load() }
    LaunchedEffect(hasDocker, canVms) {
        if (filter == AppsFilter.Docker && !hasDocker || filter == AppsFilter.Vms && !canVms) filter = AppsFilter.All
    }
    val failed = result?.let { (dockerOk, vmsOk) ->
        !dockerOk && filter in setOf(AppsFilter.Docker, AppsFilter.All) ||
            !vmsOk && filter in setOf(AppsFilter.Vms, AppsFilter.All)
    } == true
    val running = stringResource(R.string.apps_running)
    val stopped = stringResource(R.string.apps_stopped)
    val labels = programs.associate { it.id to programLabel(it) }
    val shownPrograms = if (filter == AppsFilter.All || filter == AppsFilter.TitanOS) appsMatch(programs.filter { it.ownedApp == null }.sortedBy { labels[it.id].orEmpty().lowercase() }, { labels[it.id].orEmpty() }, query) else emptyList()
    val own = programs.filter { it.ownedApp != null }
    val showOwn = if (filter == AppsFilter.All || filter == AppsFilter.Docker)
        appsMatch(own.filter { filter != AppsFilter.Docker || it.ownedApp?.docker == true }, { labels[it.id].orEmpty() }, query)
    else emptyList()
    val personalKeys = catalog.entries.mapTo(mutableSetOf()) { it.key }
    personalKeys += own.map { it.id }
    val shownDocker = if (canDocker && (filter == AppsFilter.All || filter == AppsFilter.Docker)) appsMatch(docker.orEmpty().filter { it.key !in personalKeys }, { it.label }, query) else emptyList()
    val shownVms = if (canVms && (filter == AppsFilter.All || filter == AppsFilter.Vms)) appsMatch(vms.orEmpty(), { it.label }, query) else emptyList()
    Page(
        topBar = { Box(Modifier.statusBarsPadding()) },
        bottomBar = bottomBar,
    ) {
        BigTitle(stringResource(R.string.apps_title))
        TextInput(query, { query = it }, stringResource(R.string.apps_search), leading = TitanIcons.search, placeholder = stringResource(R.string.apps_search))
        FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val filters = buildList {
                add(AppsFilter.All to R.string.apps_filter_all)
                add(AppsFilter.TitanOS to R.string.apps_filter_titanos)
                if (hasDocker) add(AppsFilter.Docker to R.string.apps_filter_docker)
                if (canVms) add(AppsFilter.Vms to R.string.apps_filter_vms)
            }
            for ((f, res) in filters) Chip(stringResource(res), on = filter == f) { filter = f }
        }
        if (showOwn.isNotEmpty()) {
            SettingGroup(stringResource(R.string.own_app_group)) {
                for (p in showOwn) SettingRow(
                    title = labels[p.id].orEmpty(),
                    leading = { ProgramIcon(p, 30.dp) },
                    onClick = { onProgram(p.id) },
                )
            }
        }
        if (shownDocker.isNotEmpty()) {
            SettingGroup(stringResource(R.string.apps_filter_docker)) {
                for (e in shownDocker) {
                    SettingRow(
                        title = e.label,
                        desc = if (e.running) running else stopped,
                        onClick = { onDocker(e.key.removePrefix("docker:")) },
                        leading = { LetterTile(e.label) },
                    )
                }
            }
        }
        if (shownPrograms.isNotEmpty()) {
            SettingGroup(stringResource(R.string.apps_filter_titanos)) {
                for (p in shownPrograms) {
                    SettingRow(
                        title = labels[p.id].orEmpty(),
                        onClick = { onProgram(p.id) },
                        leading = { AppIcon(p.glyph, p.gradient, 30.dp) },
                    )
                }
            }
        }
        if (shownVms.isNotEmpty()) {
            SettingGroup(stringResource(R.string.apps_filter_vms)) {
                for (e in shownVms) {
                    SettingRow(title = e.label, desc = if (e.running) running else stopped, onClick = { onVm(e.key) }, leading = { LetterTile(e.label) })
                }
            }
        }
        val unavailable = appsMatch(catalog.entries.filter {
            it.unavailable != null && (filter == AppsFilter.All || filter == AppsFilter.Docker && it.docker)
        }, { it.label }, query)
        val disabledLabels = disabled.map { programLabel(it) }.filter { it.contains(query, ignoreCase = true) }
        if (filter in setOf(AppsFilter.All, AppsFilter.TitanOS) && disabledLabels.isNotEmpty()) {
            SettingGroup(stringResource(R.string.apps_disabled_group)) {
                for (title in disabledLabels) SettingRow(title = title, desc = stringResource(R.string.apps_disabled_service))
            }
        }
        if (unavailable.isNotEmpty()) {
            SettingGroup(stringResource(R.string.apps_unavailable)) {
                for (app in unavailable) SettingRow(title = app.label, desc = stringResource(when (app.unavailable) {
                    io.github.ra5on.titanos.model.AppAvailability.NotInstalled -> R.string.apps_not_installed
                    io.github.ra5on.titanos.model.AppAvailability.Preparing -> R.string.apps_preparing
                    io.github.ra5on.titanos.model.AppAvailability.Starting -> R.string.apps_starting
                    io.github.ra5on.titanos.model.AppAvailability.Updating -> R.string.apps_updating
                    io.github.ra5on.titanos.model.AppAvailability.Locked -> R.string.apps_locked
                    io.github.ra5on.titanos.model.AppAvailability.Failed -> R.string.apps_start_failed
                    io.github.ra5on.titanos.model.AppAvailability.Stopped -> R.string.apps_stopped
                    io.github.ra5on.titanos.model.AppAvailability.NoViewer -> R.string.apps_no_viewer
                    else -> R.string.own_app_unreachable
                }))
            }
        }
        if (catalog.denied) Text(stringResource(R.string.apps_catalog_denied), color = c.text)
        if (catalog.remoteNode) {
            SettingRow(title = stringResource(io.github.ra5on.titanos.ui.R.string.ui_webapps_pair_action), desc = stringResource(io.github.ra5on.titanos.ui.R.string.ui_webapps_pair_reason), onClick = onChooseNas)
        }
        if (failed || catalog.incomplete) {
            Text(stringResource(R.string.apps_load_failed), color = c.text)
            io.github.ra5on.titanos.ui.components.TitanButton(stringResource(io.github.ra5on.titanos.ui.R.string.ui_retry), { attempt++ })
        } else if (shownPrograms.isEmpty() && shownDocker.isEmpty() && shownVms.isEmpty() && showOwn.isEmpty() && unavailable.isEmpty()) {
            val loading = result == null && (canDocker && filter == AppsFilter.Docker || canVms && filter == AppsFilter.Vms)
            Text(
                stringResource(if (loading) R.string.apps_loading else R.string.apps_none),
                style = TitanType.body,
                color = c.muted,
                modifier = Modifier.padding(top = 24.dp, start = 4.dp),
            )
        }
    }
}

/** Erster Buchstabe auf einer Kachel (Docker-Apps und VMs haben kein eigenes Symbol in der App). */
@Composable
private fun LetterTile(label: String) {
    Box(
        Modifier.size(30.dp).clip(RoundedCornerShape(8.5.dp)).background(Titan.colors.accent.copy(alpha = .22f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(label.trim().take(1).uppercase(), style = TitanType.rowTitle, fontWeight = FontWeight.SemiBold, color = Titan.colors.text)
    }
}
