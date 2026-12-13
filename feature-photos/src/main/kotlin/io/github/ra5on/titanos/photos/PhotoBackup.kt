package io.github.ra5on.titanos.photos

import android.content.Context
import io.github.ra5on.titanos.model.PhotoCheckRequest
import io.github.ra5on.titanos.model.PhotoItem
import io.github.ra5on.titanos.model.PhotoVerifyRequest
import io.github.ra5on.titanos.model.UploadStatus
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.NasNotReadyException
import io.github.ra5on.titanos.net.PhotosApi
import io.github.ra5on.titanos.net.SessionLockedException
import io.github.ra5on.titanos.net.TitanApi
import io.github.ra5on.titanos.net.Uploader
import io.github.ra5on.titanos.net.certificateChange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Wie ein Lauf endete. */
enum class Outcome { Done, Skipped, RetryLater }

/**
 * Ein Lauf der Sicherung: Aufnahmen lesen, Prüfsummen bilden, beim NAS
 * fragen, was schon da ist (`app/photos/check`), den Rest über den Upload in
 * Stücken hochladen und mit der Prüfsumme abschließen. Was ein Lauf schafft,
 * bleibt: der nächste macht beim selben Upload weiter.
 */
class PhotoBackup(
    private val context: Context,
    private val titan: TitanApi,
    private val photos: PhotosApi,
    /** Das NAS, an das gesichert wird (eigene Einstellungen und eigener Stand je NAS). */
    private val nas: String = io.github.ra5on.titanos.net.NasRegistry.LEGACY_ID,
    private val settings: PhotoSettings = SettingsStore(context, nas).load(),
    private val store: BackupStore = BackupStore.get(context, nas),
    private val scanner: MediaScanner = MediaScanner(context),
) {
    /** [manual]: „Jetzt sichern“ übergeht Zeitfenster, Akku und Energiesparen (nicht das Datenlimit). */
    suspend fun run(kinds: Set<Kind>, stopped: () -> Boolean = { false }, manual: Boolean = false): Outcome =
        PhotosRuntime.runLock.withLock { runLocked(kinds, stopped, manual) }

    private suspend fun runLocked(kinds: Set<Kind>, stopped: () -> Boolean, manual: Boolean): Outcome = withContext(Dispatchers.IO) {
        if (!settings.enabled || !settings.hasTarget || MediaAccess.access(context) == Access.None) return@withContext Outcome.Skipped
        if (PhotosRuntime.paused(context)) return@withContext Outcome.Skipped
        // 1.08: Zeitfenster, Akku und Energiesparen; dann später noch einmal.
        val now = java.time.LocalDateTime.now()
        gate(settings.limits, deviceState(context).power, now, manual)?.let { w ->
            PhotoScheduler.wakeLater(context, retryAfter(w, settings.limits, now))
            return@withContext Outcome.Skipped
        }
        // Was über mobile Daten nicht darf (große Videos, Datenlimit), wartet aufs WLAN.
        val waitsForWifi = HashSet<Kind>()
        val (gens, versions) = scanner.generations()
        val items = scanner.scan()
        val byId = items.associateBy { it.id }
        val todo = selectForUpload(items.map { it.media }, store.snapshot().handled(), settings, kinds)
            .mapNotNull { byId[it.id] }
        val device = PhotosRuntime.deviceName()
        PhotosRuntime.report(Progress(running = true, total = todo.size, nas = nas))
        var done = 0
        val made = HashSet<String>()
        // Was das NAS in diesem Lauf abgeschlossen hat, und wohin (Mitteilung und Karte).
        val uploaded = BatchCounter()
        try {
            for (batch in todo.chunked(BATCH)) {
                if (stopped()) return@withContext Outcome.RetryLater
                // Eine Aufnahme, die sich nicht lesen lässt (gerade gelöscht), wird übersprungen;
                // das ist kein Fehler des NAS.
                val sums = batch.mapNotNull { item -> localSum(item)?.let { item to it } }.toMap()
                // Je Ziel fragen (Videos können ein eigenes haben).
                val answers = if (settings.skipDuplicates) {
                    sums.entries.groupBy { (it, _) -> it.media.kind.let { k -> settings.rootOf(k) to settings.dirOf(k) } }
                        .flatMap { (target, list) ->
                            photos.check(
                                PhotoCheckRequest(target.first, target.second, list.map { (it, sum) -> PhotoItem(sum.first, sum.second, pathInDir(it, device)) }),
                            ).items
                        }.associateBy { it.sha256 }
                } else {
                    emptyMap()
                }
                for (item in batch) {
                    if (stopped()) return@withContext Outcome.RetryLater
                    val (sha, size) = sums[item] ?: run { done++; null } ?: continue
                    val known = answers[sha]
                    if (known?.state == "saved") {
                        mark(item, sha, known.path)
                    } else if (!mayUseNetwork(item.media.kind, size, manual)) {
                        waitsForWifi += item.media.kind
                    } else {
                        PhotosRuntime.report(Progress(running = true, done = done, total = todo.size, current = item.media.name, nas = nas))
                        try {
                            upload(item, sha, size, made, device, uploaded)
                        } catch (_: java.io.FileNotFoundException) {
                            // Am Handy gelöscht, während sie wartete: nichts zu sichern.
                        }
                    }
                    done++
                    PhotosRuntime.report(Progress(running = true, done = done, total = todo.size, nas = nas))
                }
            }
            for (k in waitsForWifi) if (settings.condOf(k).wifi) PhotoScheduler.enqueueWifiFollowUp(context, nas, k)
            val advanceGen = kinds.containsAll(settings.kindsOn()) && waitsForWifi.isEmpty()
            store.update {
                it.copy(
                    generations = if (advanceGen) gens else it.generations,
                    versions = if (advanceGen) versions else it.versions,
                    problem = null,
                    lastRun = System.currentTimeMillis(),
                )
            }
            if (!stopped()) recheck(items.mapTo(HashSet()) { it.id })
            Outcome.Done
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val problem = problemOf(e)
            store.update { it.copy(problem = problem, lastRun = System.currentTimeMillis()) }
            if (problem == Problem.Failed) Outcome.Done else Outcome.RetryLater
        } finally {
            if (uploaded.count > 0) {
                val last = uploaded.result(System.currentTimeMillis())
                store.update { it.copy(lastBatch = last) }
                runCatching { UploadNotice.post(context, nas, last) }
                // Auch unter Übertragungen (Filter „Fotos“, Entwurf 23), mit dem Zielordner.
                runCatching { recordRun(last) }
            }
            runCatching { store.flush() }
            PhotosRuntime.report(Progress())
            PhotosRuntime.changed()
        }
    }

    /**
     * Ob diese Aufnahme gerade über das aktuelle Netz darf: über WLAN immer;
     * über mobile Daten nur Arten mit „Über mobile Daten“ (von Hand: wenn
     * irgendeine Art darf, wie bis 1.07), nicht im Ausland ohne Erlaubnis,
     * keine großen Videos und nicht über das Monatslimit.
     */
    private fun mayUseNetwork(kind: Kind, size: Long, manual: Boolean): Boolean {
        val d = deviceState(context)
        // Über WLAN nur, wenn die Art es darf („Über WLAN“ aus heißt: nur mobile Daten); von Hand immer.
        if (d.unmetered) return manual || settings.condOf(kind).wifi
        val mobileOk = settings.condOf(kind).mobile || (manual && settings.mobileData)
        if (!mobileOk) return false
        if (d.roaming && !settings.limits.roaming) return false
        return mobileAllows(kind, size, settings.limits, metered = true, usedBytes = MobileData.used(context))
    }

    /** Gesichertes beim NAS nachprüfen (1.03, Recheck.kt); ein Fehler ändert nichts. */
    private suspend fun recheck(present: Set<Long>) {
        val changed = recheckSaved(store, present, System.currentTimeMillis()) { asked ->
            photos.verify(PhotoVerifyRequest(asked)).items.associate { it.sha256 to it.state }
        }
        if (changed) PhotosRuntime.changed()
    }

    private fun recordRun(last: LastBatch) {
        val store = io.github.ra5on.titanos.files.FilesRuntime.store ?: return
        val (folder, _) = summaryFolder(last.folders)
        store.add(
            io.github.ra5on.titanos.files.Transfer(
                0, "", io.github.ra5on.titanos.files.Direction.Upload, folder, "", "",
                state = io.github.ra5on.titanos.files.TransferState.Done,
                finishedAtMs = last.at,
                nas = nas,
                runner = io.github.ra5on.titanos.files.TransferSource.Backup,
                photos = last.photos,
                videos = last.videos,
            ),
        )
    }

    /** Ort relativ zum Ordner der Sicherung, z. B. `2026/11/IMG_1.jpg`. */
    private fun pathInDir(item: MediaItem, device: String): String {
        val (sub, name) = pathInTarget(settings, item.media, device)
        return if (sub.isEmpty()) name else "$sub/$name"
    }

    private fun localSum(item: MediaItem): Pair<String, Long>? = try {
        sumOf(item)
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (_: SecurityException) {
        null
    }

    private fun sumOf(item: MediaItem): Pair<String, Long> {
        val m = item.media
        store.snapshot().hashes[m.id]?.let {
            if (it.size == m.size && it.modified == m.modified) {
                return it.sha256 to (if (it.streamSize >= 0L) it.streamSize else it.size)
            }
        }
        val (sha, size) = scanner.hash(item)
        store.update { it.copy(hashes = it.hashes + (m.id to Hashed(m.size, m.modified, sha, streamSize = size))) }
        return sha to size
    }

    private fun mark(item: MediaItem, sha: String, path: String) {
        val m = item.media
        store.update {
            it.copy(
                saved = it.saved + (m.id to Saved(m.size, m.modified, sha, settings.targetOf(m.kind), path, verifiedAt = System.currentTimeMillis())),
                uploads = it.uploads - m.id,
                skipped = it.skipped - m.id,
                missing = it.missing - m.id,
                missingDismissed = it.missingDismissed - m.id,
                lastSaved = System.currentTimeMillis(),
            )
        }
        PhotosRuntime.changed()
    }

    /** Bei „Überspringen“: am NAS heißt schon eine andere Datei so; merken, nicht als gesichert. */
    private fun skip(item: MediaItem, sha: String, path: String) {
        val m = item.media
        store.update { it.copy(skipped = it.skipped + (m.id to Saved(m.size, m.modified, sha, settings.targetOf(m.kind), path)), uploads = it.uploads - m.id) }
    }

    private suspend fun upload(item: MediaItem, sha: String, size: Long, made: MutableSet<String>, device: String, batch: BatchCounter) {
        val kind = item.media.kind
        val root = settings.rootOf(kind)
        val (sub, name) = pathInTarget(settings, item.media, device)
        val dir = listOf(settings.dirOf(kind), sub).filter { it.isNotEmpty() }.joinToString("/")
        for (p in parents(dir)) {
            if ("$root|$p" !in made) {
                photos.mkdir(root, p)
                made += "$root|$p"
            }
        }
        val start = resume(item, root, dir, name, sha, size) ?: try {
            titan.uploadStart(root, dir, name, size, conflict = settings.sameName.wire)
        } catch (e: ApiException) {
            if (e.status == 409 && e.code == "file_exists" && settings.sameName == SameName.Skip) {
                skip(item, sha, "$dir/$name")
                return
            }
            throw e
        }.also { s ->
            store.update { it.copy(uploads = it.uploads + (item.id to Started(s.id, dir, name, size, sha, root))) }
        }
        val metered = !deviceState(context).unmetered
        val sent = Uploader(titan).send(start, { scanner.open(item) })
        if (metered) MobileData.add(context, size)
        try {
            // Bei gleichem Namen mit anderem Inhalt vergibt das NAS „IMG_1 (2).jpg“ (collisionName).
            val finished = photos.finish(sent.id, sha)
            mark(item, finished.sha256, finished.path)
            batch.add(kind, shownFolder(settings.rootNameOf(kind), root, finished.path.ifEmpty { "$dir/$name" }))
        } catch (e: ApiException) {
            if (e.status == 409 && e.code == "upload_hash_mismatch") {
                // Die Aufnahme hat sich beim Hochladen geändert: neu, mit neuer Prüfsumme.
                runCatching { titan.uploadAbort(sent.id) }
                store.update { it.copy(uploads = it.uploads - item.id, hashes = it.hashes - item.id) }
                return
            }
            throw e
        }
    }

    /** Der Upload eines früheren Laufs, wenn das NAS ihn noch kennt. */
    private suspend fun resume(item: MediaItem, root: String, dir: String, name: String, sha: String, size: Long): UploadStatus? {
        val started = store.snapshot().uploads[item.id] ?: return null
        if (started.root != root || started.dir != dir || started.name != name || started.size != size || started.sha256 != sha) {
            runCatching { titan.uploadAbort(started.id) }
            store.update { it.copy(uploads = it.uploads - item.id) }
            return null
        }
        return try {
            titan.uploadStatus(started.id)
        } catch (e: ApiException) {
            if (e.status != 404) throw e
            // Nach einem Neustart des NAS: in seinem Ordner wiederfinden.
            photos.uploads(settings.rootOf(item.media.kind), dir).firstOrNull { it.id == started.id }
                ?: null.also { store.update { s -> s.copy(uploads = s.uploads - item.id) } }
        }
    }

    companion object {
        const val BATCH = 50

        fun problemOf(e: Throwable): Problem = when {
            e.certificateChange() != null -> Problem.Certificate
            e is SessionLockedException -> Problem.Locked
            e is NasNotReadyException && e.code == "photos_unavailable" -> Problem.NoVolume
            e is NasNotReadyException -> Problem.NasUnreachable
            e is ApiException -> Problem.Failed
            e is IOException -> Problem.NasUnreachable
            else -> Problem.Failed
        }
    }
}
