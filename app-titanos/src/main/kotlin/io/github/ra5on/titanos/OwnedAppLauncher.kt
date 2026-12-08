package io.github.ra5on.titanos

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.docker.RemoteViewPage
import io.github.ra5on.titanos.files.OfficeHome
import io.github.ra5on.titanos.home.OwnedApp
import io.github.ra5on.titanos.home.OwnDockerApps
import io.github.ra5on.titanos.home.OwnWebApps
import io.github.ra5on.titanos.home.ownedApps
import io.github.ra5on.titanos.net.PinnedOrigin
import io.github.ra5on.titanos.net.appIconBytes
import io.github.ra5on.titanos.ui.components.NasAppIcon
import io.github.ra5on.titanos.ui.components.AppIcon
import io.github.ra5on.titanos.ui.components.ButtonKind
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.dangerInk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal suspend fun ownApps(access: ComputeAccess, direct: Boolean): List<OwnedApp> {
    suspend fun <T> read(fallback: T, load: suspend () -> T): T = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        fallback
    }
    val docker = read(OwnDockerApps()) { access.get<OwnDockerApps>("/apps/mine") }
    val web = if (direct) read(OwnWebApps()) { access.get<OwnWebApps>("/webapps") } else OwnWebApps()
    return ownedApps(docker, web)
}

@Composable
internal fun OwnedAppLauncher(graph: AppGraph, app: OwnedApp, onClose: () -> Unit) {
    val pairing = graph.pairing ?: return
    BackHandler(onBack = onClose)
    if (app.docker) {
        val access = remember(pairing) { ComputeAccess.forPairing(graph.shared, pairing, graph.sessions) }
        RemoteViewPage(access, app.name, onClose)
        return
    }
    // A standalone Web-App must not inherit the Android app session. Its
    // path comes from the current NAS catalog and stays below /webapps.
    val path = app.path
    if (path == null || pairing.node.isNotEmpty()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(app.label, onBack = onClose, backLabel = stringResource(R.string.feature_back))
            Text(stringResource(R.string.own_app_unreachable), color = Titan.colors.dangerInk, modifier = Modifier.padding(16.dp))
        }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember(app) { mutableStateOf(false) }
    var problem by remember(app) { mutableStateOf(false) }
    fun browser() {
        if (loading) return
        loading = true
        problem = false
        scope.launch {
            try {
                val origin = withContext(Dispatchers.IO) { PinnedOrigin.resolve(graph.shared, pairing) }
                val href = origin?.base?.resolve(path)?.takeIf { origin.owns(it) }
                if (href == null) problem = true
                else context.startActivity(Intent(Intent.ACTION_VIEW, href.toString().toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problem = true
            } finally {
                loading = false
            }
        }
    }
    val page: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(app.label, onBack = onClose, backLabel = stringResource(R.string.feature_back))
            Text(stringResource(R.string.own_app_web_note), color = Titan.colors.muted, modifier = Modifier.padding(16.dp))
            if (problem) Text(stringResource(R.string.own_app_unreachable), color = Titan.colors.dangerInk, modifier = Modifier.padding(horizontal = 16.dp))
            TitanButton(stringResource(R.string.own_app_browser), ::browser, Modifier.padding(16.dp), kind = ButtonKind.Primary, enabled = !loading)
        }
    }
    // 1.09: Office-Programme (T-Word, T-Exel, T-PDF …) laufen in der App, mit
    // der Sitzung der App wie beim Öffnen aus „Dateien“ (OfficeScreen).
    val files = graph.files
    if (files != null) OfficeHome(files, app.name, onBrowser = ::browser, onClose = onClose, fallback = page)
    else page()
}

@Composable
internal fun PhoneOwnAppIcon(graph: AppGraph, app: OwnedApp, size: Dp) {
    val profile = graph.activeId
    val pairing = graph.pairing
    val nas = remember(profile, pairing) { graph.connection() }
    val sourceKey = "$profile/${pairing?.node.orEmpty()}"
    NasAppIcon(app.icon, sourceKey, { path -> nas?.appIconBytes(path) }, Modifier.size(size)) {
        AppIcon(if (app.docker) "docker" else "store", if (app.docker) "blue" else "teal", size)
    }
}
