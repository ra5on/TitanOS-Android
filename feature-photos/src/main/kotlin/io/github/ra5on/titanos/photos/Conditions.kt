package io.github.ra5on.titanos.photos

import java.time.Duration
import java.time.LocalDateTime
import java.time.YearMonth

// Bedingungen der Foto-Sicherung als freie Schalter (1.08, Inhaber: „ob bei
// mobile, wlan, akku lädt hochladen … alles einstellbar“). Ohne Android, damit
// Unit-Tests sie prüfen.

/**
 * Wann eine Art im Hintergrund hochgeladen wird: über WLAN, über mobile
 * Daten, nur beim Laden. Sind WLAN und mobile Daten aus, nur von Hand.
 */
data class Conditions(
    val wifi: Boolean = true,
    val mobile: Boolean = false,
    val charging: Boolean = false,
) {
    /** Überhaupt im Hintergrund, sonst nur „Jetzt sichern“. */
    val auto: Boolean get() = wifi || mobile

    /** Die alte Stufe, damit ältere Fassungen der App dieselben Einstellungen lesen. */
    fun legacy(): When = when {
        !auto -> When.Manual
        charging -> When.WifiCharging
        mobile -> When.Immediate
        else -> When.Wifi
    }

    companion object {
        /** Aus der Stufe bis 1.07 und dem gemeinsamen Schalter „Auch über mobile Daten“. */
        fun from(w: When, mobileData: Boolean): Conditions = when (w) {
            When.Immediate -> Conditions(wifi = true, mobile = mobileData)
            When.Wifi -> Conditions(wifi = true)
            When.WifiCharging -> Conditions(wifi = true, charging = true)
            When.Manual -> Conditions(wifi = false, mobile = false)
        }
    }
}

/**
 * Grenzen für alle Arten: Roaming, Akku, Energiesparen, Zeitfenster und
 * mobile Daten. Ab Werk alles aus wie bis 1.07 (Roaming nie).
 */
data class Limits(
    /** Auch im Ausland über mobile Daten (ab Werk nie). */
    val roaming: Boolean = false,
    /** Nicht unter diesem Akkustand in %, außer beim Laden; 0: aus. */
    val minBattery: Int = 0,
    /** Nicht im Energiesparmodus, außer beim Laden. */
    val notPowerSave: Boolean = false,
    /** Nur zwischen diesen Stunden (0–23, Ende ausgenommen, über Mitternacht möglich); -1: immer. */
    val windowFrom: Int = -1,
    val windowTo: Int = -1,
    /** Videos ab dieser Größe in MB nur über WLAN; 0: keine Grenze. */
    val mobileMaxMb: Int = 0,
    /** Höchstens so viele MB im Monat über mobile Daten (alle NAS zusammen); 0: unbegrenzt. */
    val mobileMonthMb: Int = 0,
) {
    val window: Boolean get() = windowFrom in 0..23 && windowTo in 0..23 && windowFrom != windowTo

    companion object {
        val BATTERY_STEPS = listOf(0, 20, 30, 50, 80)
        val VIDEO_STEPS = listOf(0, 50, 100, 250, 500, 1000)
        val MONTH_STEPS = listOf(0, 500, 1000, 2000, 5000, 10000)
    }
}

/** Ob [hour] im Zeitfenster liegt (ohne Fenster immer). */
fun inWindow(l: Limits, hour: Int): Boolean = when {
    !l.window -> true
    l.windowFrom < l.windowTo -> hour >= l.windowFrom && hour < l.windowTo
    else -> hour >= l.windowFrom || hour < l.windowTo
}

/** Wie lange bis zum Beginn des Zeitfensters; 0 im Fenster oder ohne. */
fun untilWindow(l: Limits, now: LocalDateTime): Duration {
    if (inWindow(l, now.hour)) return Duration.ZERO
    var start = now.withHour(l.windowFrom).withMinute(0).withSecond(0).withNano(0)
    if (!start.isAfter(now)) start = start.plusDays(1)
    return Duration.between(now, start)
}

/** Akku und Energiesparen, wie das Handy sie gerade meldet. */
data class Power(val battery: Int = 100, val charging: Boolean = false, val powerSave: Boolean = false)

/**
 * Was einen Lauf im Hintergrund gerade aufhält, der nicht am Netz hängt:
 * Zeitfenster, Akku, Energiesparen. „Jetzt sichern“ ([manual]) übergeht das.
 */
fun gate(l: Limits, p: Power, now: LocalDateTime, manual: Boolean = false): Wait? = when {
    manual -> null
    !inWindow(l, now.hour) -> Wait.Window
    l.minBattery > 0 && !p.charging && p.battery < l.minBattery -> Wait.Battery
    l.notPowerSave && !p.charging && p.powerSave -> Wait.PowerSave
    else -> null
}

/** Wann der nächste Versuch nach [gate] sinnvoll ist. */
fun retryAfter(wait: Wait, l: Limits, now: LocalDateTime): Duration = when (wait) {
    Wait.Window -> untilWindow(l, now).coerceAtLeast(Duration.ofMinutes(1))
    else -> Duration.ofMinutes(30)
}

/** Kennung des Monats für das Datenlimit, z. B. „2026-12“. */
fun monthKey(now: LocalDateTime): String = YearMonth.from(now).toString()

/**
 * Ob eine Aufnahme gerade über mobile Daten darf: große Videos nur über
 * WLAN, und nicht über das Monatslimit hinaus. Über WLAN immer.
 */
fun mobileAllows(kind: Kind, size: Long, l: Limits, metered: Boolean, usedBytes: Long): Boolean {
    if (!metered) return true
    if (kind == Kind.Video && l.mobileMaxMb > 0 && size > l.mobileMaxMb * MB) return false
    if (l.mobileMonthMb > 0 && usedBytes + size > l.mobileMonthMb * MB) return false
    return true
}

/** Das Monatslimit ist erreicht (nichts geht mehr über mobile Daten). */
fun monthUsedUp(l: Limits, usedBytes: Long): Boolean = l.mobileMonthMb > 0 && usedBytes >= l.mobileMonthMb * MB

const val MB = 1024L * 1024L
