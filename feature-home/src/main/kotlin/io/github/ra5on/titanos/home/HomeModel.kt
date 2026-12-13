package io.github.ra5on.titanos.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.ra5on.titanos.model.PersonalCatalog
import io.github.ra5on.titanos.model.SystemApp
import io.github.ra5on.titanos.model.SYSTEM_APPS
import io.github.ra5on.titanos.model.allowedSystemApps
import io.github.ra5on.titanos.model.Volume
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.certificateChange
import io.github.ra5on.titanos.net.NasNotReadyException
import io.github.ra5on.titanos.net.SessionLockedException
import io.github.ra5on.titanos.net.TitanApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Ein Programm im Raster (Entwurf 10); welche erscheinen, entscheidet [visiblePrograms] wie appAllowed() im Web. */
data class Program(val id: String, val glyph: String, val gradient: String, val ownedApp: OwnedApp? = null)

private fun List<SystemApp>.phonePrograms(): List<Program> = filterNot { it.id == "files" }.map {
    // Existing phone layouts use the "plugins" alias for the App Center.
    Program(if (it.id == "appcenter") "plugins" else it.id, it.glyph, it.gradient)
}

val ALL_PROGRAMS = SYSTEM_APPS.phonePrograms()

fun visiblePrograms(role: String, services: Map<String, Boolean>): List<Program> =
    allowedSystemApps(role, services).phonePrograms()

@androidx.compose.runtime.Composable
fun HomePolling(home: HomeModel, visible: Boolean, onResume: () -> Unit) {
    androidx.lifecycle.compose.LifecycleResumeEffect(home, visible) {
        if (visible) { home.start(); onResume() }
        onPauseOrDispose { home.stop() }
    }
}

enum class HomeProblem { Offline, NotReady, Locked, Certificate }

/** Eine Zeile der Widgets „Container“ und „VMs“: Name und ob es läuft (in Worten angezeigt). */
data class WidgetItem(val key: String, val label: String, val running: Boolean)

/**
 * Programme, die es nur auf der Startseite der App gibt: Dateien und Fotos sind
 * zugleich Plätze im Dock (ab Werk nicht im Raster, unter „Hinzufügen“).
 */
val HOME_ONLY_PROGRAMS = listOf(Program("files", "files", "orange"), Program("photos", "photos", "green"))

/** Die Programme des Startbildschirms: Dateien, Fotos und die nach Rolle und Diensten erlaubten. */
fun homePrograms(programs: List<Program>): List<Program> = HOME_ONLY_PROGRAMS + programs

data class HomeState(
    val hostname: String = "",
    val loading: Boolean = true,
    val problem: HomeProblem? = null,
    /** null: noch nicht geladen oder nicht erlaubt. */
    val volumes: List<Volume>? = null,
    val uptimeSeconds: Long? = null,
    val lastSeen: Long? = null,
    val changedPin: String? = null,
    val notificationsLatest: Long = 0,
    val version: String = "",
    val programs: List<Program> = emptyList(),
    val catalog: PersonalCatalog = PersonalCatalog(),
    val disabled: List<Program> = emptyList(),
    /** Für die Widgets „Container“ und „VMs“ (nur geladen, wenn eines davon auf dem Startbildschirm steht); null: noch nicht. */
    val docker: List<WidgetItem>? = null,
    val vms: List<WidgetItem>? = null,
) {
    val volumesWithProblems: Int get() = volumes?.count { it.state != "ok" } ?: 0

    /** Das größte eingebundene Volume für die Kachel Speicher. */
    val mainVolume: Volume? get() = volumes?.filter { it.mounted && it.sizeBytes > 0 }?.maxByOrNull { it.sizeBytes }
}

/**
 * Liest dieselben Routen wie die Statuskarte im Web: `/storage` (Volumes,
 * Befund), `/system` (Laufzeit, Name), `/services/state` (Programme). Fragt
 * wie das Web regelmäßig nach, aber seltener (alle 15 Sekunden).
 */
class HomeModel(
    private val api: TitanApi,
    private val role: () -> String,
    hostname: String,
    private val ownApps: (suspend () -> PersonalCatalog)? = null,
    /** Listen für die Widgets „docker“ und „vms“ (über die App, sie kennt die Rechenprogramme); null: keine. */
    private val lists: (suspend (String) -> List<WidgetItem>?)? = null,
) : ViewModel() {
    /** Welche Widgets gerade auf dem Startbildschirm stehen; nur deren Daten werden geholt. */
    var widgetKinds: Set<String> = emptySet()
    var state by mutableStateOf(HomeState(hostname = hostname))
        private set
    private var poll: Job? = null

    fun start() {
        if (poll?.isActive == true) return
        poll = viewModelScope.launch {
            while (isActive) {
                load()
                delay(15_000)
            }
        }
    }

    fun stop() {
        poll?.cancel()
    }

    /** Ein Widget kam dazu: gleich neu laden statt bis zur nächsten Runde zu warten. */
    fun refresh() {
        if (poll?.isActive == true) { stop(); start() }
    }

    suspend fun load() = kotlinx.coroutines.supervisorScope {
        val system = async { api.system() }
        val services = async { runCatching { api.services() }.getOrDefault(emptyMap()) }
        val own = async { try { ownApps?.invoke() ?: PersonalCatalog() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { PersonalCatalog(incomplete = true) } }
        val storage = async { runCatching { api.storage().volumes }.getOrNull() }
        val kinds = widgetKinds
        val docker = async { if ("docker" in kinds) runCatching { lists?.invoke("docker") }.getOrNull() else null }
        val vms = async { if ("vms" in kinds) runCatching { lists?.invoke("vms") }.getOrNull() else null }
        // Scheitert der Abruf, warten die übrigen Abfragen nicht noch bis zu ihrer Zeitgrenze.
        fun cancelSiblings() {
            services.cancel()
            own.cancel()
            storage.cancel()
            docker.cancel()
            vms.cancel()
        }
        try {
            val s = system.await()
            val switches = services.await()
            val accountRole = role()
            val disabled = SYSTEM_APPS.filter { app ->
                val key = if (app.optIn) app.id else app.service
                (!app.admin || accountRole in setOf("owner", "admin")) && key != null && switches[key] == false
            }.phonePrograms()
            state = state.copy(
                docker = docker.await() ?: state.docker,
                vms = vms.await() ?: state.vms,
                hostname = s.hostname.ifBlank { state.hostname },
                uptimeSeconds = s.uptimeSeconds,
                version = s.version,
                lastSeen = System.currentTimeMillis(),
                changedPin = null,
                notificationsLatest = s.notificationsLatest,
                volumes = storage.await(),
                catalog = own.await(),
                disabled = disabled,
                programs = visiblePrograms(accountRole, switches) +
                    own.await().available.map { Program(it.key, if (it.docker) "docker" else "store", if (it.docker) "blue" else "teal", it) },
                loading = false,
                problem = null,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            cancelSiblings()
            throw e
        } catch (e: Exception) {
            cancelSiblings()
            val cert = e.certificateChange()
            state = state.copy(
                loading = false,
                uptimeSeconds = null,
                changedPin = cert?.seenSpki,
                programs = state.programs.filter { it.ownedApp == null },
                catalog = PersonalCatalog(incomplete = true),
                disabled = emptyList(),
                problem = when {
                    cert != null -> HomeProblem.Certificate
                    e is SessionLockedException -> HomeProblem.Locked
                    e is ApiException || e !is java.io.IOException -> HomeProblem.NotReady
                    else -> HomeProblem.Offline
                },
            )
        }
    }
}
