package io.github.ra5on.titanos.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

val ALL_PROGRAMS = listOf(
    Program("shares", "shares", "yellow"),
    Program("storage", "storage", "dark"),
    Program("docker", "docker", "blue"),
    Program("vms", "vm", "violet"),
    Program("lxc", "lxc", "teal"),
    Program("mail", "mail", "blue"),
    Program("calendar", "calendar", "violet"),
    Program("contacts", "contacts", "green"),
    Program("notes", "notes", "yellow"),
    Program("nod", "agent", "teal"),
    // Kyce (TitanOS 1.92) mit der Kennung des alten KI-Agenten wie im Web (apps.ts), nur mit `services.kyce`.
    Program("agent", "agent", "ember"),
    Program("backup", "backup", "green"),
    Program("nvr", "nvr", "red"),
    Program("terminal", "terminal", "dark"),
    Program("users", "users", "blue"),
    // Ablage und Werkzeuge wie apps.ts: Plugins (dort im App-Center), Monitor, Protokolle, Aufgabenplaner.
    Program("plugins", "store", "pink"),
    Program("monitor", "monitor", "dark"),
    Program("logs", "logs", "grey"),
    Program("planner", "planner", "teal"),
    // Wie apps.ts: Sicherheit (Firewall der Systemsteuerung) und Mein Konto.
    Program("security", "shield", "green"),
    Program("account", "account", "grey"),
    Program("settings", "settings", "grey"),
)

/**
 * Wie web/src/lib/desktop/apps.ts appAllowed(): Admin-Programme nur für
 * Besitzer/Administrator, Mail/Kalender/Kontakte nur mit `services[id] == true`,
 * Kyce (`agent`) nur mit `services.kyce == true`,
 * Docker/VMs ausgeblendet, wenn der Dienst aus ist.
 */
fun visiblePrograms(role: String, services: Map<String, Boolean>): List<Program> {
    val admin = role == "owner" || role == "admin"
    val adminOnly = setOf("shares", "storage", "docker", "vms", "lxc", "backup", "terminal", "users", "security")
    val optIn = setOf("mail", "calendar", "contacts", "agent", "notes", "nod")
    val service = mapOf("docker" to "docker", "vms" to "vms", "lxc" to "lxc")
    // Der Schalter, der ein Programm einschaltet, wenn er anders heißt als das Programm.
    val switch = mapOf("agent" to "kyce")
    return ALL_PROGRAMS.filter { p ->
        when {
            (p.id in adminOnly || p.id in ADMIN_TOOL_PROGRAMS) && !admin -> false
            p.id in optIn -> services[switch[p.id] ?: p.id] == true
            service[p.id]?.let { services[it] == false } == true -> false
            else -> true
        }
    }
}

/** Programme von „Ablage und Werkzeuge“ nur für Besitzer/Administratoren (roles: ADMIN in apps.ts). */
val ADMIN_TOOL_PROGRAMS = setOf("plugins", "monitor", "logs", "planner")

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
    /** Listen für die Widgets „docker“ und „vms“ (über die App, sie kennt die Rechenprogramme); null: keine. */
    private val directNas: Boolean = true,
    private val ownApps: (suspend () -> List<OwnedApp>)? = null,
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
        try {
            val system = async { api.system() }
            val services = async { runCatching { api.services() }.getOrDefault(emptyMap()) }
            val nod = async { directNas && api.hasNod() }
            val own = async { runCatching { ownApps?.invoke() }.getOrNull().orEmpty() }
            val storage = async { runCatching { api.storage().volumes }.getOrNull() }
            val kinds = widgetKinds
            val docker = async { if ("docker" in kinds) runCatching { lists?.invoke("docker") }.getOrNull() else null }
            val vms = async { if ("vms" in kinds) runCatching { lists?.invoke("vms") }.getOrNull() else null }
            val s = system.await()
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
                programs = visiblePrograms(role(), services.await() + ("nod" to nod.await())) +
                    own.await().map { Program(it.key, if (it.docker) "docker" else "store", if (it.docker) "blue" else "teal", it) },
                loading = false,
                problem = null,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val cert = e.certificateChange()
            state = state.copy(
                loading = false,
                uptimeSeconds = null,
                changedPin = cert?.seenSpki,
                programs = state.programs.filter { it.ownedApp == null },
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
