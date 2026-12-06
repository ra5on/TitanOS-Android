package io.github.ra5on.titanos.photos

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import io.github.ra5on.titanos.net.PhotosApi
import io.github.ra5on.titanos.net.TitanApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Was Worker und Dienst ohne Activity brauchen. Die App setzt [titan] und
 * [photos] beim Start (TitanApp); ohne Kopplung sind beide null und die
 * Worker versuchen es später wieder.
 */
object PhotosRuntime {
    /** Die Verbindung zu einem NAS (Kennung aus der Liste der Kopplungen); null ohne diese Kopplung. */
    @Volatile
    var titan: (nas: String) -> TitanApi? = { null }

    @Volatile
    var photos: (nas: String) -> PhotosApi? = { null }

    /** Alle gekoppelten NAS, in der Reihenfolge der Liste. Jedes hat eigene Einstellungen. */
    @Volatile
    var nasIds: () -> List<String> = { emptyList() }

    /** Anzeigename eines NAS für die Mitteilung „Jetzt sichern“. */
    @Volatile
    var nasName: (nas: String) -> String = { "" }

    /**
     * „Pausieren“ (Schnelleinstellung): hält jede Sicherung an, bis man sie
     * fortsetzt; die Einstellungen bleiben, wie sie sind.
     */
    fun paused(context: Context): Boolean = context.getSharedPreferences(PAUSE, Context.MODE_PRIVATE).getBoolean("paused", false)

    fun setPaused(context: Context, on: Boolean) {
        context.getSharedPreferences(PAUSE, Context.MODE_PRIVATE).edit().putBoolean("paused", on).apply()
        changed()
    }

    /** NAS, an die gerade gesichert wird (Foto-Sicherung eingeschaltet). */
    fun enabledNas(context: Context): List<String> = nasIds().filter { SettingsStore(context, it).load().enabled }

    private const val PAUSE = "photos-pause"

    /** Name des Geräts aus der Kopplung, Vorschlag für den Ordner am NAS. */
    @Volatile
    var deviceName: () -> String = { "" }

    /**
     * Immer nur ein Lauf: „Jetzt sichern“ und ein Upload-Auftrag würden sonst
     * dieselbe Aufnahme zweimal hochladen („IMG_1 (2).jpg“). Worker und Dienst
     * laufen im selben Prozess.
     */
    val runLock = Mutex()

    /** Läuft gerade eine Sicherung (in diesem Prozess)? Und ihr Fortschritt. */
    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress

    /** Zählt jede Änderung am Stand, damit die Oberfläche neu liest. */
    private val _changes = MutableStateFlow(0L)
    val changes: StateFlow<Long> = _changes

    fun report(p: Progress) {
        _progress.value = p
    }

    fun changed() {
        _changes.value = _changes.value + 1
    }
}

/** Fortschritt eines Laufs. */
data class Progress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val current: String = "", val nas: String = "")

/** Netz und Laden, so wie Android sie gerade meldet. */
fun deviceState(context: Context): DeviceState {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
    val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    val unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    val roaming = caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
    val bm = context.getSystemService(BatteryManager::class.java)
    val charging = bm?.isCharging == true
    val battery = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 100
    val powerSave = context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
    return DeviceState(online = online, unmetered = unmetered, roaming = roaming, charging = charging, battery = battery, powerSave = powerSave)
}

/**
 * Was die Sicherung diesen Monat über mobile Daten hochgeladen hat (1.08,
 * alle NAS zusammen); zu Monatsbeginn wieder 0.
 */
object MobileData {
    private const val PREFS = "photos-mobile-data"

    fun used(context: Context, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): Long {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (p.getString("month", null) == monthKey(now)) p.getLong("bytes", 0L) else 0L
    }

    @Synchronized
    fun add(context: Context, bytes: Long, now: java.time.LocalDateTime = java.time.LocalDateTime.now()) {
        if (bytes <= 0) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val month = monthKey(now)
        val before = if (p.getString("month", null) == month) p.getLong("bytes", 0L) else 0L
        p.edit().putString("month", month).putLong("bytes", before + bytes).apply()
    }
}
