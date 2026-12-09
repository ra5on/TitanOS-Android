package io.github.ra5on.titanos.update

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class InstallFailure(val status: Int, val message: String?, val timeMillis: Long)

/** Letzte Fehlermeldung des Systeminstallers für eine von dieser App gestartete Sitzung. */
internal class InstallFailureStore(context: Context, kind: AppKind) {
    private val prefs = context.getSharedPreferences("update-install-${kind.name}", Context.MODE_PRIVATE)

    fun read(): InstallFailure? {
        val values = prefs.all
        val status = values["status"] as? Int ?: return null
        val time = values["time"] as? Long ?: return null
        return InstallFailure(status, values["message"] as? String, time)
    }

    fun record(status: Int, message: String?) {
        prefs.edit().putInt("status", status).putString("message", message)
            .putLong("time", System.currentTimeMillis()).apply()
    }

    fun clear() = prefs.edit().clear().apply()

    fun changes() = callbackFlow<InstallFailure?> {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()
}
