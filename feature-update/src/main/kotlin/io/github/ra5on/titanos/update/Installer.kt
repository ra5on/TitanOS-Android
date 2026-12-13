package io.github.ra5on.titanos.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Was gerade passiert; die Seite „Über die App“ liest es. */
sealed interface UpdateStep {
    data object Idle : UpdateStep
    data class Downloading(val kind: AppKind, val done: Long, val total: Long) : UpdateStep
    data class Installing(val kind: AppKind) : UpdateStep
    /** Android wartet auf „Installieren“ im eigenen Dialog. */
    class NeedsConfirm(val kind: AppKind, private val confirmation: Intent) : UpdateStep {
        var launchFailed by mutableStateOf(false)
            private set

        /** Only called by a visible action. Keep the same session if Android cannot open it. */
        fun open(context: Context) {
            if (UpdateState.step !== this) return
            launchFailed = false
            try {
                context.startActivity(confirmation)
            } catch (_: ActivityNotFoundException) {
                launchFailed = true
            } catch (_: SecurityException) {
                launchFailed = true
            }
        }
    }
    data class Failed(val reason: String, val installerStatus: Int? = null) : UpdateStep
}

/** Gemeinsamer Zustand für Seite, Worker und Empfänger (eine App, ein Prozess). */
object UpdateState {
    var step: UpdateStep by mutableStateOf(UpdateStep.Idle)
    val installInProgress: Boolean get() = when (step) {
        is UpdateStep.Downloading, is UpdateStep.Installing, is UpdateStep.NeedsConfirm -> true
        else -> false
    }
    var checking by mutableStateOf(false)
        internal set
    var available: AppRelease? by mutableStateOf(null)
    var lastCheckMs: Long by mutableStateOf(0L)
    var lastError: String? by mutableStateOf(null)
}

/** Einstellungen des Selbst-Updates. Testfassungen ab Werk, solange die App selbst eine ist. */
class UpdateSettings(context: Context) {
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val installedCode = Installer.versionCode(context, AppKind.own(context.packageName))

    var autoCheck: Boolean
        get() = prefs.getBoolean("auto", true)
        set(v) = prefs.edit().putBoolean("auto", v).apply()

    var includeTest: Boolean
        get() = prefs.getBoolean("test", installedCode in 1..99)
        set(v) = prefs.edit().putBoolean("test", v).apply()
}

/**
 * Lädt eine neue Version, prüft sie und übergibt sie dem PackageInstaller.
 * Geprüft wird: SHA-256 gegen SHA256SUMS des Releases, Paketname,
 * versionCode höher als installiert und das Signaturzertifikat gleich dem der
 * installierten TitanOS-App. Nur dann bekommt Android die Datei.
 */
class Installer(
    private val context: Context,
    private val client: OkHttpClient,
    /** Dateien, Netz und Prüfung der APK laufen hier, nie im UI-Thread (F6, App 1.04). */
    private val io: CoroutineContext = Dispatchers.IO,
) {

    suspend fun install(release: AppRelease, kind: AppKind) {
        UpdateState.step = UpdateStep.Downloading(kind, 0, release.sizes[kind] ?: 0)
        val url = release.apks[kind] ?: throw IOException("no ${kind.name} in ${release.tag}")
        val sumsUrl = release.sums ?: throw IOException("no SHA256SUMS in ${release.tag}")
        val dir = File(context.cacheDir, "updates")
        withContext(io) {
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
        }
        val apk = File(dir, "${kind.assetPrefix}${release.versionName}.apk")
        val expected = withContext(io) { sumFor(sumsUrl, apk.name) }
        val actual = withContext(io) { download(url, apk, kind) }
        check(apk, kind, release.versionCode, expected, actual)
        UpdateState.step = UpdateStep.Installing(kind)
        withContext(io) { commit(apk, kind) }
    }

    /** Prüfsumme, Paketname, Version und Signatur; scheitert eine, ist die Datei gelöscht. */
    internal suspend fun check(apk: File, kind: AppKind, code: Int, expected: String, actual: String) = withContext(io) {
        try {
            if (!actual.equals(expected, ignoreCase = true)) throw IOException("checksum")
            verifyArchive(apk, kind, code)
        } catch (e: IOException) {
            apk.delete()
            throw e
        }
    }

    private fun sumFor(url: String, name: String): String {
        val parsed = ReleaseSource.requireAllowedUrl(url)
        client.newCall(Request.Builder().url(parsed).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("SHA256SUMS ${r.code}")
            if (!ReleaseSource.isAllowedUrl(r.request.url)) throw IOException("redirected to insecure URL")
            val body = ReleaseSource.readBoundedUtf8(r.body, ReleaseSource.MAX_SUMS_BYTES)
            return ReleaseSource.sumIn(body, name) ?: throw IOException("$name not in SHA256SUMS")
        }
    }

    private fun download(url: String, to: File, kind: AppKind): String {
        val parsed = ReleaseSource.requireAllowedUrl(url)
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            client.newCall(Request.Builder().url(parsed).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("download ${r.code}")
                if (!ReleaseSource.isAllowedUrl(r.request.url)) throw IOException("redirected to insecure URL")
                val total = r.body.contentLength()
                if (total > ReleaseSource.MAX_APK_BYTES) throw IOException("APK too large")
                var done = 0L
                r.body.byteStream().use { input ->
                    to.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            done += n
                            if (done > ReleaseSource.MAX_APK_BYTES) throw IOException("APK too large")
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            UpdateState.step = UpdateStep.Downloading(kind, done, total)
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            to.delete()
            throw e
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Paketname, höhere Version und dasselbe Signaturzertifikat wie diese App. */
    private fun verifyArchive(apk: File, kind: AppKind, code: Int) {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            ?: throw IOException("not an APK")
        if (info.packageName != kind.packageName) throw IOException("package ${info.packageName}")
        if (info.longVersionCode.toInt() != code || code <= versionCode(context, kind)) throw IOException("version ${info.longVersionCode}")
        val theirs = certs(info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty())
        if (theirs.isEmpty() || theirs != ownCerts(context)) throw IOException("signature")
    }

    private fun commit(apk: File, kind: AppKind) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(kind.packageName)
            // Die eigene App ohne Rückfrage, wenn Android es zulässt (Handy oder Uhr).
            if (kind.packageName == context.packageName) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            setSize(apk.length())
        }
        var id = -1
        try {
            id = installer.createSession(params)
            installer.openSession(id).use { session ->
                try {
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        apk.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val intent = Intent(context, InstallReceiver::class.java).putExtra(InstallReceiver.KIND, kind.name)
                    val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    session.commit(pending.intentSender)
                } catch (e: Throwable) {
                    runCatching { session.abandon() }
                    throw e
                }
            }
        } catch (e: Throwable) {
            if (id >= 0) runCatching { installer.abandonSession(id) }
            throw e
        } finally {
            apk.delete()
        }
    }

    companion object {
        fun start(context: Context, release: AppRelease, kind: AppKind) {
            if (UpdateState.installInProgress) return
            if (!canInstall(context)) {
                context.startActivity(allowInstallIntent(context))
                return
            }
            val app = context.applicationContext
            UpdateRunner.start { Installer(app, UpdateCheck.client).install(release, kind) }
        }

        fun versionCode(context: Context, kind: AppKind): Int = runCatching {
            context.packageManager.getPackageInfo(kind.packageName, 0).longVersionCode.toInt()
        }.getOrDefault(0)

        fun versionName(context: Context, kind: AppKind): String? = runCatching {
            context.packageManager.getPackageInfo(kind.packageName, 0).versionName
        }.getOrNull()

        /** Darf die App Pakete installieren („Unbekannte Apps installieren“)? */
        fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

        fun allowInstallIntent(context: Context) =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        private fun certs(raw: List<ByteArray>): Set<String> = raw.map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it) }
        }.toSet()

        fun ownCerts(context: Context): Set<String> {
            val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            return certs(info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty())
        }
    }
}

/** Antwort des PackageInstallers: fertig, Rückfrage von Android nötig oder gescheitert. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = runCatching { AppKind.valueOf(intent.getStringExtra(KIND).orEmpty()) }.getOrDefault(AppKind.TitanOS)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm == null) {
                    UpdateState.step = UpdateStep.Failed(context.getString(R.string.upd_confirm_unavailable))
                    return
                }
                UpdateState.step = UpdateStep.NeedsConfirm(kind, confirm)
                Notifier.confirm(context, confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Notifier.clearConfirmation(context)
                InstallFailureStore(context, kind).clear()
                UpdateState.step = UpdateStep.Idle
                UpdateState.available = null
            }
            else -> {
                Notifier.clearConfirmation(context)
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.takeIf { it.isNotBlank() }
                val reported = status.takeIf { intent.hasExtra(PackageInstaller.EXTRA_STATUS) }
                if (reported != null) InstallFailureStore(context, kind).record(reported, message)
                UpdateState.step = UpdateStep.Failed(message ?: "install", reported)
            }
        }
    }

    companion object {
        const val KIND = "kind"

    }
}

/** Mitteilungen des Updates (Kanal „Updates“). */
object Notifier {
    private const val CHANNEL = "updates"
    private const val ID_AVAILABLE = 7_116_100
    private const val ID_CONFIRM = 7_116_101

    private fun channel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.upd_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun available(context: Context, release: AppRelease, open: Intent) {
        if (!allowed(context)) return
        channel(context)
        val pi = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.upd_note_title, release.versionName))
            .setContentText(context.getString(R.string.upd_note_text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching { NotificationManagerCompat.from(context).notify(ID_AVAILABLE, n) }
    }

    fun clearConfirmation(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_CONFIRM)
    }

    fun confirm(context: Context, confirm: Intent) {
        if (!allowed(context)) return
        channel(context)
        val pi = PendingIntent.getActivity(context, 1, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.upd_confirm_title))
            .setContentText(context.getString(R.string.upd_confirm_text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching { NotificationManagerCompat.from(context).notify(ID_CONFIRM, n) }
    }
}
