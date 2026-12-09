package io.github.ra5on.titanos.tools

// ---------------------------------------------------------------- Task-Manager (taskmanager.ts)

fun sortProcesses(rows: List<ProcessRow>, sort: String, query: String = ""): List<ProcessRow> {
    val q = query.trim().lowercase()
    val found = if (q.isEmpty()) rows else rows.filter { p ->
        listOf(p.name, p.command, p.user, p.owner.name ?: "", p.pid.toString()).any { it.lowercase().contains(q) }
    }
    val byName = compareBy<ProcessRow, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.pid }
    return when (sort) {
        "cpu" -> found.sortedWith(compareByDescending<ProcessRow> { it.cpuPercent }.thenByDescending { it.memoryBytes }.thenBy { it.pid })
        "memory" -> found.sortedWith(compareByDescending<ProcessRow> { it.memoryBytes }.thenBy { it.pid })
        else -> found.sortedWith(byName)
    }
}

fun pushHistory(history: List<Double>, value: Double, capacity: Int = 40): List<Double> =
    (history + (if (value.isFinite()) maxOf(0.0, value) else 0.0)).takeLast(capacity)

fun scaleToPeak(values: List<Double>): List<Double> {
    val peak = (values + 0.0).max()
    return if (peak > 0) values.map { it / peak * 100 } else values.map { 0.0 }
}

fun memberDisk(member: String, disks: List<String>): String {
    val name = member.removePrefix("/dev/")
    if (name in disks) return name
    return disks.filter { name.startsWith(it) }.maxByOrNull { it.length } ?: ""
}

data class VolumeRate(val name: String, val read: Double, val write: Double, val known: Boolean)

fun volumeRates(volumes: List<Volume>, io: List<DiskIO>): List<VolumeRate> {
    val names = io.map { it.name }
    return volumes.map { v ->
        var read = 0.0
        var write = 0.0
        var known = false
        val seen = mutableSetOf<String>()
        for (m in v.members.orEmpty()) {
            val disk = memberDisk(m.disk, names)
            if (disk.isEmpty() || !seen.add(disk)) continue
            val d = io.first { it.name == disk }
            read += d.readBytesPerSecond
            write += d.writeBytesPerSecond
            known = true
        }
        VolumeRate(v.name, read, write, known)
    }
}

// ---------------------------------------------------------------- Aktivität (activity.ts)

private val NAMED: Map<String, String> = mapOf(
    "login" to "login", "logout" to "logout", "login_failed" to "loginFailed", "login_blocked" to "loginBlocked",
    "ssh_login" to "sshLogin", "ssh_login_blocked" to "sshLoginBlocked", "firewall_block" to "firewallBlock",
    "firewall_reverted" to "firewallReverted", "PUT /api/v1/firewall" to "firewallChange", "PUT /api/v1/app-icon" to "appIcon",
    "PUT /api/v1/system/fans" to "fans", "PUT /api/v1/docker/auto-update" to "autoUpdate",
    "POST /api/v1/storage/volumes/{name}/replace" to "diskReplace", "PUT /api/v1/health-report" to "healthReport",
    "POST /api/v1/health-report/send" to "healthReportSend", "PUT /api/v1/network/wireguard" to "wireguardChange",
    "POST /api/v1/network/wireguard/peers" to "wireguardAdd", "POST /api/v1/network/wireguard/peers/remove" to "wireguardRemove",
    "POST /api/v1/notifications/push" to "pushAdd", "DELETE /api/v1/notifications/push/{id}" to "pushRemove",
    "POST /api/v1/firewall/confirm" to "firewallConfirm", "POST /api/v1/firewall/revert" to "firewallRevert",
    "PUT /api/v1/firewall/autoblock" to "firewallAutoBlock", "POST /api/v1/firewall/unblock" to "firewallUnblock",
    "login_disabled" to "loginDisabled", "iphone_profile" to "iphoneProfile", "setup" to "setup",
    "POST /api/v1/files/delete" to "fileDelete", "POST /api/v1/files/rename" to "fileRename",
    "POST /api/v1/files/rename-batch" to "fileRename", "POST /api/v1/files/copy" to "fileCopy",
    "POST /api/v1/files/mkdir" to "fileMkdir", "POST /api/v1/files/create" to "fileCreate", "PUT /api/v1/files/text" to "fileEdit",
    "PUT /api/v1/files/content" to "fileContent", "POST /api/v1/webapps/{id}/install" to "webappInstall",
    "DELETE /api/v1/webapps/{id}" to "webappRemove", "POST /api/v1/webapps/defaults/install" to "webappDefaults",
    "POST /api/v1/webapps/migrate" to "webappMigrate", "POST /api/v1/files/uploads" to "fileUpload",
    "POST /api/v1/files/url-download" to "fileDownloadLink", "POST /api/v1/files/extract" to "fileExtract",
    "POST /api/v1/files/trash/{action}" to "fileTrash", "POST /api/v1/files/undo/{id}" to "fileUndo",
    "POST /api/v1/users" to "userCreate", "PUT /api/v1/users/{name}" to "userChange", "DELETE /api/v1/users/{name}" to "userDelete",
    "POST /api/v1/users/{name}/lock" to "userLock", "POST /api/v1/users/{name}/unlock" to "userUnlock",
    "POST /api/v1/users/{name}/password" to "userPassword", "POST /api/v1/shares" to "shareCreate",
    "PUT /api/v1/shares/{name}" to "shareChange", "DELETE /api/v1/shares/{name}" to "shareDelete",
    "POST /api/v1/shares/{name}/delete-data" to "shareDeleteData", "share_data_deleted" to "shareDataDeleted",
    "share_data_delete_failed" to "shareDataDeleteFailed", "POST /api/v1/storage/volumes" to "volumeCreate",
    "DELETE /api/v1/storage/volumes/{name}" to "volumeDelete", "POST /api/v1/storage/volumes/{name}/unlock" to "volumeUnlock",
    "POST /api/v1/storage/volumes/{name}/lock" to "volumeLock", "POST /api/v1/storage/volumes/{name}/passwords" to "volumePasswords",
    "GET /api/v1/storage/volumes/{name}/luks-header" to "volumeHeaderBackup",
    "POST /api/v1/storage/volumes/{name}/snapshots/{snapshot}/folders/restore" to "snapshotFolderRestore",
    "GET /api/v1/terminal/shell" to "consoleShell", "GET /api/v1/docker/containers/{id}/console" to "consoleContainer",
    "GET /api/v1/vms/{name}/serial" to "consoleSerial", "GET /api/v1/vms/{name}/screen" to "consoleScreen",
    "GET /api/v1/lxc/{name}/console" to "consoleLxc", "GET /api/v1/config-backup/download" to "configDownload",
    "GET /api/v1/diagnostics/bundle" to "diagnostics", "POST /api/v1/system/power" to "power",
    "PUT /api/v1/hardware/intel-gpu" to "intelGuc", "PUT /api/v1/login-appearance" to "loginAppearance",
    "DELETE /api/v1/login-appearance" to "loginAppearanceReset", "DELETE /api/v1/docker/images/{id}" to "dockerImageDelete",
    "POST /api/v1/docker/images/prune" to "dockerImagesPrune", "DELETE /api/v1/docker/volumes/{name}" to "dockerVolumeDelete",
    "POST /api/v1/docker/volumes/prune" to "dockerVolumesPrune", "POST /api/v1/docker/builder/prune" to "dockerBuilderPrune",
    "POST /api/v1/update/{action}" to "update", "POST /api/v1/vms/{name}/{action}" to "vmAction",
    "POST /api/v1/docker/containers/{id}/{action}" to "containerAction", "POST /api/v1/account/2fa/enable" to "twoFactorOn",
    "POST /api/v1/account/2fa/disable" to "twoFactorOff", "POST /api/v1/account/tokens" to "tokenCreate",
    "DELETE /api/v1/account/tokens/{id}" to "tokenDelete", "PUT /api/v1/system/mcp" to "mcpSettings", "mcp_tool" to "mcpTool",
    "PUT /api/v1/activity" to "activitySettings", "vm_schedule_start" to "vmScheduleStart", "vm_schedule_stop" to "vmScheduleStop",
    "vm_schedule_poweroff" to "vmSchedulePoweroff", "letsencrypt_issued" to "letsencryptIssued", "letsencrypt_failed" to "letsencryptFailed",
    "ddns_updated" to "ddnsUpdated", "ddns_failed" to "ddnsFailed",
    "session_lock" to "lock.activity.locked", "session_autolock" to "lock.activity.autolocked",
    "session_unlock" to "lock.activity.unlocked", "session_unlock_failed" to "lock.activity.unlockFailed",
    "session_unlock_blocked" to "lock.activity.unlockBlocked",
)

private val AREAS: Map<String, String> = mapOf(
    "account" to "account", "session" to "account", "users" to "users", "shares" to "shares", "files" to "files",
    "storage" to "storage", "docker" to "apps", "apps" to "apps", "vms" to "vms", "vm-clones" to "vms", "lxc" to "lxc",
    "plugins" to "plugins", "network" to "network", "firewall" to "network", "ipv64" to "network", "system" to "system",
    "backups" to "backups", "config-backup" to "backups", "update" to "updates", "homeassistant" to "homeassistant",
    "terminal" to "console", "activity" to "activity", "notifications" to "notifications", "maintenance" to "maintenance",
    "scripts" to "scripts", "monitoring" to "monitoring", "ups" to "ups", "usb" to "usb", "hardware" to "hardware",
    "diagnostics" to "system",
)

/** Was ein Eintrag des Aktivitätsprotokolls getan hat, als Text des Webs. */
fun activityText(action: String): Msg {
    NAMED[action]?.let { key -> return Msg(if (key.startsWith("lock.")) key else "activity.do.$key") }
    val parts = action.split(' ', limit = 2)
    val method = parts.getOrElse(0) { "" }
    val path = parts.getOrElse(1) { "" }
    val segment = Regex("""^/api/v1/([^/]+)""").find(path)?.groupValues?.get(1) ?: ""
    val area = AREAS[segment] ?: "other"
    val verb = when (method) {
        "DELETE" -> "remove"
        "PUT", "PATCH" -> "change"
        "GET" -> "open"
        else -> "run"
    }
    return Msg("activity.generic", mapOf("area" to Msg("activity.area.$area"), "verb" to Msg("activity.verb.$verb")))
}

/** Alle Kennungen benannter Aktionen (für den Test der Schlüssel). */
internal val activityNamedKeys: Collection<String> get() = NAMED.values.map { if (it.startsWith("lock.")) it else "activity.do.$it" }
internal val activityAreas: Collection<String> get() = AREAS.values.toSet() + "other"

// ---------------------------------------------------------------- Protokoll (logs.ts)

/** Prüft eine Antwort des Journals wie parseLogs(); sonst Fehler „invalid_response“. */
fun validLogs(logs: Logs): Boolean = logs.entries.all { e ->
    instantOf(e.time) != null && e.priority in 0..7
}

val LOG_SOURCES = listOf("", "titand", "kernel", "storage", "shares", "docker", "vms", "network")
val LOG_LEVELS = listOf(3 to "tools.level.error", 4 to "tools.level.warning", 6 to "tools.level.info", 7 to "tools.level.debug")
val LOG_RANGES = listOf("" to "tools.range.boot", "24h" to "tools.range.24h", "1h" to "tools.range.1h", "15m" to "tools.range.15m")
fun rangeSeconds(range: String): Long = when (range) {
    "15m" -> 900
    "1h" -> 3600
    "24h" -> 86400
    else -> 0
}
const val LOG_KEEP = 2000

private val HARMLESS: List<Pair<Regex, String>> = listOf(
    Regex("portmapper: failed to get PCP mapping") to "tools.harmless",
    Regex("PCP is implemented but not enabled") to "tools.harmless",
    Regex("^vmd [0-9a-f:.]+: Unknown Bus Offset Setting") to "tools.harmlessFirmware",
    Regex("""^ACPI BIOS Error \(bug\)""") to "tools.harmlessFirmware",
    Regex("^ACPI Error: .*AE_NOT_FOUND") to "tools.harmlessFirmware",
)

fun harmlessNote(message: String): String? = HARMLESS.firstOrNull { it.first.containsMatchIn(message) }?.second

/** Zeilen als Text (Kopieren), älteste zuerst. */
fun logText(entries: List<LogEntry>): String = entries.joinToString("\n") { e ->
    "${e.time} ${e.source} ${if (e.priority <= 3) "ERROR " else if (e.priority == 4) "WARNING " else ""}${e.message}"
}

// ---------------------------------------------------------------- Hardware (hwcheck.ts)

fun needLabel(need: String): String = when {
    need.startsWith("x86-64-") -> need
    need == "pni" -> "SSE3"
    else -> need.replaceFirst('_', '.').uppercase()
}

fun needList(needs: List<String>) = needs.joinToString(", ") { needLabel(it) }

data class VirtAdvice(val level: String, val key: String)

fun virtAdvice(v: Virtualization): List<VirtAdvice> {
    val list = mutableListOf<VirtAdvice>()
    if (!v.cpuFlag || !v.kvm) {
        list += VirtAdvice("warn", "hwcheck.virt.off.${v.vendor}")
        if (v.disabledByFirmware) list += VirtAdvice("warn", "hwcheck.virt.byFirmware")
        return list
    }
    list += VirtAdvice("ok", "hwcheck.virt.ok")
    list += when {
        v.iommu -> VirtAdvice("ok", "hwcheck.iommu.ok")
        v.iommuTable && v.vendor != "other" -> VirtAdvice("info", "hwcheck.iommu.table.${v.vendor}")
        else -> VirtAdvice("info", "hwcheck.iommu.off.${v.vendor}")
    }
    return list
}

fun attention(devices: List<UnboundDevice>) = devices.filter { it.hint != "not_needed" && it.hint != "unclassified" }

// ---------------------------------------------------------------- Plattentests (disktest.ts)

fun resumeKind(test: DiskTest): String? = if (test.result != "interrupted") null else if (test.mode == "write") "confirm" else "direct"

fun resumeConfirm(test: DiskTest): String = if (test.mode == "write") test.disk else ""

fun restartHint(test: DiskTest): String? {
    if (test.result.isNotEmpty()) return null
    if (test.persistent) return "kept"
    return test.notPersistent?.takeIf { it in setOf("no_serial", "no_volume", "write_failed") }
}

/** Platten, die geprüft werden dürfen (frei oder benutzt, nicht eingebunden, nicht schon in Prüfung). */
fun testCandidates(disks: List<Disk>, tests: List<DiskTest>): List<Disk> = disks.filter { d ->
    (d.role == "free" || d.role == "used") && d.mounted != true && d.testing != true && tests.none { it.disk == d.name }
}

/** Geschätzte Stunden: ein Durchgang mit üblicher Geschwindigkeit, der Selbsttest zählt als einer mehr. */
fun testHours(disk: Disk, mode: String): Long {
    val speed = if (disk.kind == "hdd" || disk.kind == "usb") 150e6 else 400e6
    val passes = if (mode == "write") 3 else 2
    return maxOf(1L, Math.round(disk.sizeBytes.toDouble() * passes / speed / 3600))
}

// ---------------------------------------------------------------- Monitoring

/** Werte eines Diagramms je Messung; null an Lücken (wie chartSegments: nie überbrückt). */
fun chartValues(samples: List<MonitorSample>, value: (MonitorSample) -> Double?): List<Double?> {
    val out = mutableListOf<Double?>()
    var previous = 0L
    for (s in samples) {
        val at = instantOf(s.at)?.toEpochMilli() ?: 0L
        val v = value(s)?.takeIf { it.isFinite() }
        val gap = s.gap == true || (s.gap == null && previous != 0L && at - previous > 150_000)
        if (gap && out.isNotEmpty() && out.last() != null) out += null
        out += v
        previous = at
    }
    return out
}

/** MB für die Anzeige und MiB für das NAS (format.ts). */
fun mibToMB(mib: Long): Long = Math.round(mib * 1024.0 * 1024.0 / 1_000_000.0)
fun mbToMiB(mb: Long): Long = Math.round(mb * 1_000_000.0 / (1024.0 * 1024.0))

/** Die früheste gültige Zeit (für „nächster Lauf“). */
fun earliest(dates: List<String?>): String? = dates.filterNotNull().filter { instantOf(it) != null }.minByOrNull { instantOf(it)!! }
