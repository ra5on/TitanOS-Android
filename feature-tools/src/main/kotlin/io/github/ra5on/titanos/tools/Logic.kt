package io.github.ra5on.titanos.tools

import java.time.Instant

// Reine Logik der Werkzeuge, übernommen aus dem Web (operations/tasks.ts,
// schedule.ts, taskmanager.ts, activity.ts, problem.ts, hwcheck.ts,
// disktest.ts, scripts.ts). Texte als Schlüssel des Webs; die Seiten setzen sie ein.

/** Ein Text des Webs mit Platzhaltern (wird in der Seite mit t() übersetzt). */
data class Msg(val key: String, val params: Map<String, Any?> = emptyMap())

// ---------------------------------------------------------------- Aufträge

data class TaskAction(val label: String, val path: String, val body: Map<String, Any?> = emptyMap())

data class TaskItem(
    val id: String,
    val name: String,
    val kind: String,
    val state: String,
    val href: String,
    val titleKey: String? = null,
    val detail: String? = null,
    val at: String? = null,
    val progress: Double? = null,
    val actions: List<TaskAction> = emptyList(),
    val wait: String? = null,
    val dockerCode: String? = null,
    val stepKey: String? = null,
)

private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
internal fun percentOf(done: Long, total: Long): Double? = if (total > 0) (done.toDouble() / total * 100).coerceIn(0.0, 100.0) else null

fun needsAttention(task: TaskItem) = task.state == "failed" || task.state == "blocked" || task.state == "unknown"
fun isActive(task: TaskItem) = task.state in setOf("running", "paused", "waiting")

/** Alle Aufträge wie taskItems() im Web; fehlende Messungen heißen nie Erfolg. */
fun taskItems(data: Operations): List<TaskItem> {
    val result = mutableListOf<TaskItem>()
    for (job in data.media.orEmpty()) {
        val state = when {
            job.phase == "review" -> "blocked"
            job.phase in setOf("uploading", "downloading", "extracting", "verifying", "publishing", "pausing") -> "running"
            job.phase in setOf("paused", "done", "failed", "cancelled") -> job.phase
            else -> "unknown"
        }
        result += TaskItem(
            "media:${job.id}", job.name, "vm", state, "/vms/media",
            detail = (job.error?.ifEmpty { null } ?: job.output)?.ifEmpty { null },
            progress = if (job.phase in setOf("uploading", "downloading")) percentOf(job.bytes, job.total) else null,
        )
    }
    for (job in data.shareDeletions.orEmpty()) {
        result += TaskItem(
            "share-delete:${job.id}", job.path, "files",
            if (job.phase == "done") "done" else if (job.phase == "failed") "failed" else "running",
            "/shares", detail = job.error?.ifEmpty { null }, at = job.finished ?: job.started,
            progress = if (job.phase == "deleting" && job.totalFiles > 0) percentOf(job.files, job.totalFiles) else null,
        )
    }
    for (job in data.transfers.orEmpty()) {
        val state = when {
            job.blocked == true -> "blocked"
            job.state == "running" -> if (job.paused == true) "paused" else if (job.waiting == true) "waiting" else "running"
            job.state == "done" && (job.failed ?: 0) > 0 -> "failed"
            else -> job.state
        }
        val actions = mutableListOf<TaskAction>()
        if (job.state == "running" && (job.operation == null || job.operation in setOf("copy", "move"))) {
            actions += TaskAction(
                if (job.paused == true) "resume" else "pause",
                "files/jobs/${enc(job.id)}/control",
                mapOf("paused" to (job.paused != true), "priority" to (job.priority ?: 0), "rate" to (job.rate ?: 0L)),
            )
        }
        if (job.state == "running") actions += TaskAction("stop", "files/jobs/${enc(job.id)}/cancel")
        if (job.retryable == true && job.blocked != true) actions += TaskAction("retry", "files/jobs/${enc(job.id)}/retry")
        result += TaskItem(
            "file:${job.id}", "${job.from} → ${job.to}", "files", state, "/files",
            detail = (job.error?.ifEmpty { null } ?: job.current)?.ifEmpty { null },
            progress = percentOf(job.copied, job.bytes), actions = actions,
        )
    }
    val maintenance = data.maintenance
    if (maintenance != null && (maintenance.error.isNotEmpty() || (maintenance.settings.enabled && !maintenance.available))) {
        result += TaskItem("maintenance:error", "maintenance", "maintenance", "blocked", "/tools/maintenance", titleKey = "ops.maintenance", detail = maintenance.error.ifEmpty { null })
    }
    for (view in maintenance?.jobs.orEmpty()) {
        val job = view.job
        val state = view.state
        if (state.running || state.blocked || state.error.isNotEmpty()) {
            result += TaskItem(
                "maintenance:${job.id}", job.name, "maintenance",
                if (state.running) "running" else if (state.blocked) "blocked" else "failed",
                "/tools/maintenance", detail = (state.error.ifEmpty { state.phase }).ifEmpty { null },
                actions = if (state.running) listOf(TaskAction("stop", "maintenance/${enc(job.id)}/stop")) else emptyList(),
            )
        }
        if (maintenance?.settings?.enabled == true && job.enabled && view.next != null) {
            result += TaskItem(
                "schedule:${job.id}", job.name, "maintenance",
                if (view.wait != null && view.wait.isNotEmpty() && view.wait !in setOf("window", "disabled")) "waiting" else "scheduled",
                "/tools/maintenance", at = view.next, wait = view.wait?.ifEmpty { null },
            )
        }
    }
    for (run in maintenance?.history.orEmpty()) {
        result += TaskItem(
            "history:${run.id}:${run.started}", run.name, "maintenance", if (run.error.isNotEmpty()) "failed" else "done",
            "/tools/maintenance", detail = run.error.ifEmpty { null }, at = run.finished,
        )
    }
    for (view in data.backups.orEmpty()) {
        val job = view.job
        val state = view.state
        if (view.stateKnown == false && !state.running) {
            result += TaskItem("backup-unknown:${job.id}", job.id, "backup", "unknown", "/settings/backups/data", detail = state.statusError?.ifEmpty { null })
        }
        val error = state.lastError.ifEmpty { state.checkError }.ifEmpty { state.probe?.error.orEmpty() }
        if (state.running || error.isNotEmpty() || state.lastOK != null) {
            result += TaskItem(
                "backup:${job.id}", job.id, "backup",
                if (state.running) "running" else if (error.isNotEmpty()) "failed" else "done",
                "/settings/backups/data",
                detail = error.ifEmpty { state.warning.orEmpty() }.ifEmpty { state.phase }.ifEmpty { null },
                at = state.lastRun ?: state.lastOK,
                actions = if (state.running) listOf(TaskAction("stop", "backups/${enc(job.id)}/stop")) else listOf(TaskAction("retry", "backups/${enc(job.id)}/run")),
            )
        }
        state.applicationRestore?.let { restore ->
            result += TaskItem(
                "restore:${job.id}:${restore.at}", job.id, "recovery", if (restore.verified) "done" else "failed",
                "/settings/backups/applications?job=${enc(job.id)}", detail = restore.error.ifEmpty { restore.target }.ifEmpty { null }, at = restore.at,
            )
        }
        if (view.next != null) result += TaskItem("backup-next:${job.id}", job.id, "backup", "scheduled", "/settings/backups/data", at = view.next)
    }
    for ((name, job) in data.docker.orEmpty()) {
        result += TaskItem(
            "docker:$name", name, "docker",
            if (job.state == "running") "running" else if (job.state == "failed") "failed" else "done",
            "/docker", detail = if (job.state == "failed") job.output else null, dockerCode = if (job.state == "failed") job.code else null,
        )
    }
    for (machine in data.vms.orEmpty()) {
        val job = machine.job ?: continue
        result += TaskItem(
            "vm:${machine.name}", machine.displayName?.ifEmpty { null } ?: machine.name, "vm",
            if (job.state == "failed") "failed" else if (job.state == "running") "running" else "done",
            "/vms?vm=${enc(machine.name)}", detail = job.text?.ifEmpty { null },
        )
    }
    for (job in data.diskTests.orEmpty()) {
        result += TaskItem(
            "disk:${job.disk}", job.disk, "disk",
            when (job.result) {
                "" -> "running"
                "passed" -> "done"
                "cancelled" -> "cancelled"
                "interrupted" -> "paused"
                else -> "failed"
            },
            "/tools/disks", detail = job.result.ifEmpty { job.phase }.ifEmpty { null }, progress = job.percent,
        )
    }
    for (op in data.plugins.orEmpty()) {
        val step = op.steps.firstOrNull { it.state == "running" } ?: op.steps.firstOrNull { it.state == "failed" }
        val download = op.steps.firstOrNull { it.id == "download" }
        result += TaskItem(
            "plugin:${op.id}", op.title?.ifEmpty { null } ?: op.plugin, "plugin", op.state, "/plugins",
            detail = if (op.state == "failed") (step?.error?.ifEmpty { null } ?: op.error)?.ifEmpty { null } else null,
            at = op.finished ?: op.started,
            progress = if (download?.state == "running") percentOf(op.bytes, op.total) else null,
            stepKey = step?.let { "plugins.step.${it.id}" },
        )
    }
    for (job in data.snapshotRestores.orEmpty()) {
        val progress = when {
            job.state == "done" -> 100.0
            job.phase != "copying" -> null
            job.totalBytes > 0 -> percentOf(job.bytes, job.totalBytes)
            else -> percentOf(job.files, job.totalFiles)
        }
        result += TaskItem(
            "snapshot-restore:${job.id}", "${job.volume}/${job.path}", "restore", job.state, "/storage/manage?mode=snapshots",
            detail = job.error?.ifEmpty { null } ?: if (job.state == "done") "${job.volume}/${job.target}" else null,
            at = job.finished ?: job.started,
            progress = if (job.state == "running") progress else null,
            actions = if (job.state == "running") listOf(TaskAction("stop", "storage/snapshot-restores/${enc(job.id)}/cancel")) else emptyList(),
        )
    }
    data.growth?.takeIf { it.pending }?.let { g ->
        result += TaskItem(
            "growth", g.operation.volume, "maintenance", if (g.active == true) "running" else "blocked", "/storage/manage?mode=grow",
            detail = g.error.ifEmpty { data.growthError.orEmpty() }.ifEmpty { g.operation.error }.ifEmpty { null },
        )
    }
    data.applicationRecovery?.operation?.let { op ->
        result += TaskItem("application-recovery", op.job, "recovery", if (data.applicationRecovery.active) "running" else "blocked", "/tools/tasks")
    }
    for (u in data.uploads.orEmpty()) {
        result += TaskItem("upload:${u.id}", u.name, "upload", if (u.busy == true) "running" else "waiting", "/files", progress = percentOf(u.offset, u.size))
    }
    for (clone in data.clones.orEmpty()) {
        val running = data.vms.orEmpty().any { it.name == clone.source && it.job?.state == "running" && it.job.operation == "clone" }
        result += TaskItem("clone:${clone.id}", clone.vm.name, "recovery", if (running) "running" else "blocked", "/tools/tasks", detail = clone.error?.ifEmpty { null } ?: clone.phase.ifEmpty { null })
    }
    if (data.storageActive == true) result += TaskItem("storage-active", "storage", "maintenance", "running", "/storage", titleKey = "tasks.storageAction")
    val sources = mapOf("docker" to "nav.docker", "application-recovery" to "ops.appRecover", "vm-clones" to "ops.cloneRecovery")
    for (source in data.unavailable.orEmpty()) {
        result += TaskItem("unavailable:$source", source, "system", "blocked", "/tools/tasks", titleKey = sources[source])
    }
    return result
}

/** Filter der Auftragsliste (Knöpfe „Alle“, „Aktiv“, …) und Suche. */
fun filterTasks(tasks: List<TaskItem>, filter: String, search: String): List<TaskItem> = tasks.filter { task ->
    if (!task.name.lowercase().contains(search.lowercase())) return@filter false
    when (filter) {
        "active" -> isActive(task)
        "scheduled" -> task.state == "scheduled"
        "done" -> task.state == "done" || task.state == "cancelled"
        "failed" -> needsAttention(task)
        else -> true
    }
}

fun upcomingTasks(tasks: List<TaskItem>): List<TaskItem> = tasks
    .filter { it.state == "scheduled" || (it.state == "waiting" && it.at != null) }
    .sortedBy { instantOf(it.at)?.toEpochMilli() ?: Long.MAX_VALUE }

internal fun instantOf(s: String?): Instant? = io.github.ra5on.titanos.admin.AdminFormat.instant(s)

/** Ziel eines Verweises des Webs in der App: (Programm, Seite) oder null, wenn die App ihn nicht hat. */
fun appTarget(href: String): Pair<String, String?>? {
    val path = href.substringBefore('?')
    return when {
        path == "/tools" -> "tools" to null
        path.startsWith("/tools/") -> "tools" to path.removePrefix("/tools/")
        path.startsWith("/shares") -> "shares" to null
        path.startsWith("/storage") -> "storage" to null
        path.startsWith("/plugins") -> "plugins" to null
        path.startsWith("/users") -> "users" to null
        else -> null
    }
}

// ---------------------------------------------------------------- Probleme (problem.ts)

data class Problem(val text: Msg, val detail: String)

private val KNOWN: List<Pair<Regex, String>> = listOf(
    Regex("^previous execution outcome is unknown", RegexOption.IGNORE_CASE) to "ops.err.unknownOutcome",
    Regex("^could not persist execution outcome", RegexOption.IGNORE_CASE) to "ops.err.persist",
    Regex("disabled in development mode", RegexOption.IGNORE_CASE) to "ops.err.devMode",
    Regex("^maintenance unavailable|^service unavailable", RegexOption.IGNORE_CASE) to "ops.err.unavailable",
    Regex("^maintenance volume changed", RegexOption.IGNORE_CASE) to "ops.err.volumeChanged",
    Regex("^(another maintenance job|maintenance) is running", RegexOption.IGNORE_CASE) to "ops.err.running",
    Regex("^waiting", RegexOption.IGNORE_CASE) to "ops.err.waiting",
    Regex("dependency cycle", RegexOption.IGNORE_CASE) to "ops.err.cycle",
    Regex("dependency is missing", RegexOption.IGNORE_CASE) to "ops.err.dependencyMissing",
    Regex("^review the interrupted job", RegexOption.IGNORE_CASE) to "ops.err.reviewFirst",
    Regex("^choose weekdays", RegexOption.IGNORE_CASE) to "ops.err.weekdays",
    Regex("^snapshot retention must be confirmed", RegexOption.IGNORE_CASE) to "ops.err.pruneConsent",
    Regex("^(cancelled|canceled|context canceled)$", RegexOption.IGNORE_CASE) to "ops.err.cancelled",
    Regex("budget exhausted|exceeds budget|exceeds limit", RegexOption.IGNORE_CASE) to "ops.err.budget",
    Regex("too many observation gaps", RegexOption.IGNORE_CASE) to "ops.err.gaps",
    Regex("^invalid ", RegexOption.IGNORE_CASE) to "ops.err.invalid",
)

/** Übersetzter Text für einen englischen Problemtext des NAS; das Original bleibt als Detail. */
fun problemText(raw: String): Problem {
    val message = raw.trim()
    for ((pattern, key) in KNOWN) {
        if (pattern.containsMatchIn(message)) {
            val keep = key == "ops.err.waiting" || key == "ops.err.persist" || key == "ops.err.invalid"
            return Problem(Msg(key), if (keep) message else "")
        }
    }
    return Problem(Msg("ops.err.failed"), message)
}

// ---------------------------------------------------------------- Zeitplan (schedule.ts)

sealed interface Simple {
    data class Minutes(val every: Int) : Simple
    data class Hourly(val minute: Int) : Simple
    data class Daily(val time: String) : Simple
    data class Weekdays(val days: List<Int>, val time: String) : Simple
    /** [day] 0 = letzter Tag des Monats. */
    data class Monthly(val day: Int, val time: String) : Simple
}

val Simple.kind: String get() = when (this) {
    is Simple.Minutes -> "minutes"
    is Simple.Hourly -> "hourly"
    is Simple.Daily -> "daily"
    is Simple.Weekdays -> "weekdays"
    is Simple.Monthly -> "monthly"
}

val Simple.timeOrNull: String? get() = when (this) {
    is Simple.Daily -> time
    is Simple.Weekdays -> time
    is Simple.Monthly -> time
    else -> null
}

val MINUTE_STEPS = listOf(5, 10, 15, 30)

/** Montag zuerst; 0 ist Sonntag. */
val WEEK = listOf(1, 2, 3, 4, 5, 6, 0)
const val LAST_DAY = 0
