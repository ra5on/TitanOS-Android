package io.github.ra5on.titanos.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.ra5on.titanos.model.UploadStatus
import io.github.ra5on.titanos.net.ApiException
import io.github.ra5on.titanos.net.TitanApi
import io.github.ra5on.titanos.net.Uploader
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Was Worker ohne Activity brauchen. Die App setzt es beim Start
 * (TitanApp/AppGraph); ohne Kopplung ist [api] null.
 */
object FilesRuntime {
    @Volatile var api: () -> TitanApi? = { null }
    @Volatile var store: TransferStore? = null
    @Volatile var offline: OfflineStore? = null
    private val uploadedListeners = CopyOnWriteArrayList<(root: String, dir: String) -> Unit>()
    private val cancelAppListeners = CopyOnWriteArrayList<(Long) -> Unit>()

    /** Nach einem fertigen Upload: die offene Ordneransicht lädt neu. */
    @Volatile var onUploaded: ((root: String, dir: String) -> Unit)? = null
    /** Kopplung und Sitzung für die weiteren Dateirouten und die eingebetteten Office-Programme. */
    @Volatile var access: () -> FilesAccess? = { null }
    /** Das gewählte NAS (mehrere NAS); eine Übertragung bleibt bei dem NAS, bei dem sie angelegt wurde. */
    @Volatile var activeNas: () -> String = { "" }
    /** Die Verbindung zu einem bestimmten NAS (leer: die alte Kopplung); null ohne diese Kopplung. */
    @Volatile var apiFor: (String) -> TitanApi? = { api() }
    /** Wie [apiFor], aber immer das gekoppelte NAS selbst, auch mit gewähltem Cluster-Knoten. */
    @Volatile var pairedApiFor: (String) -> TitanApi? = { apiFor(it) }
    /** Bricht eine Übertragung ab, die im Speicher der App läuft (ZIP); setzt das Modell der Dateien. */
    @Volatile var cancelApp: ((Long) -> Unit)? = null

    fun addOnUploaded(listener: (root: String, dir: String) -> Unit) {
        uploadedListeners.addIfAbsent(listener)
    }

    fun removeOnUploaded(listener: (root: String, dir: String) -> Unit) {
        uploadedListeners.remove(listener)
    }

    fun notifyUploaded(root: String, dir: String) {
        onUploaded?.invoke(root, dir)
        uploadedListeners.forEach { it(root, dir) }
    }

    fun addCancelApp(listener: (Long) -> Unit) {
        cancelAppListeners.addIfAbsent(listener)
    }

    fun removeCancelApp(listener: (Long) -> Unit) {
        cancelAppListeners.remove(listener)
    }

    fun dispatchCancelApp(id: Long) {
        cancelApp?.invoke(id)
        cancelAppListeners.forEach { it(id) }
    }
}

/** Uploads und „In Downloads speichern“ als WorkManager-Aufträge. */
object TransferQueue {
    const val TAG = "titanos-transfer"
    private fun unique(id: Long) = "transfer-$id"

    /**
     * Hochladen von [source] nach [root]/[dir]. Die Quelle muss lesbar
     * bleiben, bis der Auftrag fertig ist (dauerhafte Leseerlaubnis oder eine
     * eigene Kopie mit [ownCopy]). Liefert die Id der Übertragung.
     */
    fun enqueueUpload(
        context: Context,
        root: String,
        dir: String,
        place: String,
        name: String,
        size: Long,
        source: Uri,
        conflict: String = "rename",
        ownCopy: Boolean = false,
        userInitiated: Boolean = true,
        nas: String = FilesRuntime.activeNas(),
    ): Long {
        val store = FilesRuntime.store ?: error("FilesRuntime.store not set")
        val t = store.add(
            Transfer(0, name, Direction.Upload, place, root, dir, total = maxOf(size, 0), source = source.toString(), conflict = conflict, ownCopy = ownCopy, nas = nas,
                scope = requireNotNull(FilesRuntime.apiFor(nas)).transferScope),
        )
        schedule(context, t.id, userInitiated)
        return t.id
    }

    fun enqueueDownload(context: Context, root: String, dir: String, place: String, name: String, size: Long, paired: Boolean = false): Long {
        val store = FilesRuntime.store ?: error("FilesRuntime.store not set")
        val nas = FilesRuntime.activeNas()
        val api = if (paired) FilesRuntime.pairedApiFor(nas) else FilesRuntime.apiFor(nas)
        val t = store.add(Transfer(0, name, Direction.Download, place, root, dir, total = size, nas = nas, paired = paired, scope = requireNotNull(api).transferScope))
        schedule(context, t.id, userInitiated = true)
        return t.id
    }

    internal data class LegacyTarget(val id: Long, val scope: String, val label: String)

    internal fun legacyTarget(t: Transfer): LegacyTarget? {
        val legacy = io.github.ra5on.titanos.net.NasRegistry.LEGACY_ID
        if (t.scope != null || t.nas.ifEmpty { legacy } != FilesRuntime.activeNas().ifEmpty { legacy }) return null
        val pairing = FilesRuntime.access()?.pairing ?: return null
        val api = (if (t.paired) FilesRuntime.pairedApiFor(t.nas) else FilesRuntime.apiFor(t.nas)) ?: return null
        val target = if (t.paired) pairing.withoutNode() else pairing
        val label = listOf(target.user, target.hostname.ifBlank { target.addresses.firstOrNull()?.server.orEmpty() },
            target.nodeName.ifBlank { target.node }).filter(String::isNotBlank).joinToString(" · ")
        return LegacyTarget(t.id, api.transferScope, label)
    }

    internal fun confirmLegacy(context: Context, target: LegacyTarget) {
        val store = FilesRuntime.store ?: return
        val t = store.get(target.id) ?: return
        if (legacyTarget(t) != target || !t.retryable) return
        store.update(t.id) { it.copy(scope = target.scope, finishing = it.finishing || it.uploadId != null) }
        retry(context, t.id)
    }

    /** Neuer Versuch einer gescheiterten Übertragung (macht beim Stand des NAS weiter). */
    fun retry(context: Context, id: Long) {
        val store = FilesRuntime.store ?: return
        if (store.get(id)?.scope == null) return
        store.update(id) { it.copy(state = TransferState.Waiting, reason = null, offline = false, finishedAtMs = null) }
        schedule(context, id, userInitiated = true)
    }

    fun cancel(context: Context, id: Long, api: TitanApi?) {
        val store = FilesRuntime.store ?: return
        val t = store.get(id) ?: return
        store.update(id) { it.copy(state = TransferState.Cancelled, finishedAtMs = System.currentTimeMillis()) }
        WorkManager.getInstance(context).cancelUniqueWork(unique(id))
        if (t.ownCopy) t.source?.let { runCatching { File(Uri.parse(it).path!!).delete() } }
        releaseSource(context, store, t)
        val upload = t.uploadId
        // Am NAS der Übertragung aufräumen, nicht beim gerade gewählten.
        @Suppress("NAME_SHADOWING") val api = if (t.nas == FilesRuntime.activeNas()) api else FilesRuntime.apiFor(t.nas)
        if (upload != null && api != null && t.scope == api.transferScope) {
            // Am NAS aufräumen; scheitert es, räumt das NAS liegengebliebene Uploads selbst ab.
            Thread { runCatching { kotlinx.coroutines.runBlocking { api.uploadAbort(upload) } } }.start()
        }
    }

    /**
     * Die dauerhafte Leseerlaubnis einer Quelle (Upload aus der Dateiauswahl)
     * zurückgeben, sobald kein anderer Auftrag sie noch braucht. Android hält
     * nur eine begrenzte Zahl solcher Erlaubnisse je App.
     */
    internal fun releaseSource(context: Context, store: TransferStore, t: Transfer) {
        if (t.ownCopy || t.direction != Direction.Upload) return
        val src = t.source ?: return
        val uri = Uri.parse(src)
        if (uri.scheme != "content") return
        val needed = synchronized(store) { store.items.any { it.id != t.id && it.source == src && (it.active || it.state == TransferState.Failed) } }
        if (needed) return
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    private fun schedule(context: Context, id: Long, userInitiated: Boolean) {
        val request = OneTimeWorkRequestBuilder<TransferWorker>()
            .setInputData(workDataOf(TransferWorker.KEY_ID to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag(TAG)
            .apply { if (userInitiated) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(unique(id), ExistingWorkPolicy.REPLACE, request)
    }
}

/**
 * Führt eine Übertragung aus. Ein Upload macht nach einem Abbruch (App
 * beendet, Netz weg, NAS neu gestartet) beim Stand des NAS weiter; kennt das
 * NAS den Upload nicht mehr, beginnt er neu. Ein Download beginnt immer neu.
 */
class TransferWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1)
        val store = FilesRuntime.store ?: return Result.retry()
        val t = store.get(id) ?: return Result.failure()
        if (t.state == TransferState.Cancelled || t.state == TransferState.Done) return Result.success()
        val api = (if (t.paired) FilesRuntime.pairedApiFor(t.nas) else FilesRuntime.apiFor(t.nas)) ?: run {
            fail(store, id, "not paired", offline = false)
            return Result.failure()
        }
        if (t.scope == null) {
            fail(store, id, applicationContext.getString(R.string.tr_legacy_hint), offline = false)
            return Result.failure()
        }
        if (t.scope != api.transferScope) {
            fail(store, id, applicationContext.getString(R.string.tr_scope_changed), offline = false)
            return Result.failure()
        }
        store.update(id) { it.copy(state = TransferState.Running, waiting = WaitReason.None) }
        promote(store)
        return try {
            when (t.direction) {
                Direction.Upload -> upload(store, api, t)
                Direction.Download -> download(store, api, t)
                Direction.Share -> Unit
            }
            store.update(id) { it.copy(state = TransferState.Done, done = it.total, finishedAtMs = System.currentTimeMillis()) }
            if (t.ownCopy) t.source?.let { runCatching { File(Uri.parse(it).path!!).delete() } }
            TransferQueue.releaseSource(applicationContext, store, t)
            FilesRuntime.notifyUploaded(t.root, t.dir)
            Result.success()
        } catch (e: CancellationException) {
            // Von WorkManager gestoppt (Netz weg, Akku) oder vom Nutzer abgebrochen.
            if (store.get(id)?.state != TransferState.Cancelled) {
                store.update(id) { it.copy(state = TransferState.Waiting, waiting = WaitReason.Network) }
            }
            throw e
        } catch (_: UnconfirmedUpload) {
            fail(store, id, applicationContext.getString(R.string.tr_finish_unknown), offline = false)
            Result.failure()
        } catch (e: ApiException) {
            if (retryable(e) && runAttemptCount < MAX_ATTEMPTS) {
                store.update(id) { it.copy(state = TransferState.Waiting, waiting = WaitReason.Nas) }
                Result.retry()
            } else {
                fail(store, id, "${e.status} ${e.code}".trim(), offline = false)
                Result.failure()
            }
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) {
                store.update(id) { it.copy(state = TransferState.Waiting, waiting = WaitReason.Nas) }
                Result.retry()
            } else {
                fail(store, id, null, offline = true)
                Result.failure()
            }
        } catch (e: Exception) {
            // Etwa SecurityException: die Leseerlaubnis der Quelle ist weg. Gescheitert (mit „Erneut“),
            // nicht für immer „Läuft“.
            fail(store, id, if (e is SecurityException) "no access" else e.javaClass.simpleName, offline = false)
            Result.failure()
        }
    }

    /**
     * Als Vordergrund-Auftrag (Typ dataSync) mit der gemeinsamen laufenden
     * Mitteilung, damit Android ihn beim Verlassen der App nicht beendet. Aus
     * dem Hintergrund (ein neuer Versuch nach Netzwechsel) erlaubt Android
     * das ab 12 nicht immer; dann läuft er als gewöhnlicher Auftrag weiter.
     */
    private suspend fun promote(store: TransferStore) {
        try {
            setForeground(foregroundInfo(store))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException oder IllegalStateException: ohne Vordergrund weiter.
        }
    }

    private fun foregroundInfo(store: TransferStore): ForegroundInfo {
        TransferNotices.channel(applicationContext)
        return ForegroundInfo(
            TransferNotices.ONGOING_ID,
            TransferNotices.ongoing(applicationContext, store.summary()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(FilesRuntime.store ?: TransferStore(null))

    private fun retryable(e: ApiException) = e.status >= 500 || e.status == 423 || e.status == 429 || e.status == 401

    private fun fail(store: TransferStore, id: Long, reason: String?, offline: Boolean) {
        store.update(id) { it.copy(state = TransferState.Failed, reason = reason, offline = offline, finishedAtMs = System.currentTimeMillis()) }
    }

    private suspend fun upload(store: TransferStore, api: TitanApi, t: Transfer) {
        val source = Uri.parse(t.source ?: throw IOException("no source"))
        val open: () -> InputStream = {
            // file:// nur für die eigenen Kopien im Ausgang (Outbox); alles andere über den ContentResolver.
            if (source.scheme == "file") FileInputStream(Outbox.own(applicationContext, source) ?: throw IOException("not in outbox"))
            else applicationContext.contentResolver.openInputStream(source) ?: throw IOException("cannot read")
        }
        val total = if (t.total > 0) t.total else measureSource(source, open)
        store.update(t.id) { it.copy(total = total) }
        var status: UploadStatus? = t.uploadId?.let { known ->
            try {
                api.uploadStatus(known)
            } catch (e: ApiException) {
                if (e.status != 404) throw e
                if (t.finishing) throw UnconfirmedUpload()
                null
            }
        }
        if (status == null) {
            status = api.uploadStart(t.root, t.dir, t.name, total, conflict = t.conflict)
            val started = status
            store.update(t.id) { it.copy(uploadId = started.id, name = started.name.ifEmpty { it.name }) }
        }
        val sent = Uploader(api).send(status, open) { d, all ->
            store.update(t.id) { it.copy(done = d, total = if (all > 0) all else it.total) }
        }
        store.update(t.id) { it.copy(finishing = true) }
        val done = api.uploadFinish(sent.id)
        store.update(t.id) { it.copy(name = done.name.ifEmpty { it.name }) }
    }

    private class UnconfirmedUpload : IOException()

    private fun measureSource(source: Uri, open: () -> InputStream): Long {
        if (source.scheme == "file") {
            val f = Outbox.own(applicationContext, source) ?: throw IOException("not in outbox")
            val stat = runCatching { ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { it.statSize } }.getOrDefault(-1L)
            if (stat >= 0L) return stat
            return f.length()
        }
        if (source.scheme == "content") {
            val stat = runCatching { applicationContext.contentResolver.openFileDescriptor(source, "r")?.use { it.statSize } ?: -1L }.getOrDefault(-1L)
            if (stat >= 0L) return stat
        }
        return open().use { input ->
            val buf = ByteArray(64 * 1024)
            var count = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                count += n
            }
            count
        }
    }

    private suspend fun download(store: TransferStore, api: TitanApi, t: Transfer) {
        val resolver = applicationContext.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, t.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeOf(t.name))
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no Downloads")
        try {
            resolver.openOutputStream(uri)!!.use { out ->
                val path = if (t.dir.isEmpty()) t.name else "${t.dir}/${t.name}"
                api.download(t.root, path, out) { d, all -> store.update(t.id) { it.copy(done = d, total = if (all > 0) all else it.total) } }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            // Android benennt bei gleichem Namen um („x (1).pdf“): Öffnen und Zeigen brauchen die Adresse selbst.
            store.update(t.id) { it.copy(uri = uri.toString()) }
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    companion object {
        const val KEY_ID = "id"
        /** Danach gilt eine Übertragung als gescheitert (mit Backoff gut einen Tag). */
        const val MAX_ATTEMPTS = 12

        fun mimeOf(name: String): String =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
    }
}
