package io.github.ra5on.titanos.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

/** Freie Bedingungen der Sicherung (1.08). */
class ConditionsTest {
    private val noon = LocalDateTime.of(2026, 12, 6, 12, 30)

    @Test
    fun oldStepsBecomeSwitchesAndBack() {
        assertEquals(Conditions(wifi = true, mobile = true), Conditions.from(When.Immediate, mobileData = true))
        assertEquals(Conditions(wifi = true), Conditions.from(When.Immediate, mobileData = false))
        assertEquals(Conditions(wifi = true), Conditions.from(When.Wifi, mobileData = true))
        assertEquals(Conditions(wifi = true, charging = true), Conditions.from(When.WifiCharging, mobileData = true))
        assertFalse(Conditions.from(When.Manual, mobileData = true).auto)
        // Rückweg für ältere Fassungen der App.
        for (w in When.entries) assertEquals(w, Conditions.from(w, mobileData = true).legacy())
        assertEquals(When.Wifi, Conditions.from(When.Immediate, mobileData = false).legacy())
    }

    @Test
    fun storeReadsOldAndNewKeys() {
        // Update von 1.07: Fotos „Sofort“ mit mobilen Daten, Videos „Nur von Hand“.
        val old = mapOf("photos" to "Immediate", "videos" to "Manual")
        val s = SettingsStore.read({ k, d -> if (k == "mobileData") true else d }, { old[it] }, { 0L }, { null })
        assertEquals(Conditions(wifi = true, mobile = true), s.photoCond)
        assertFalse(s.videoCond.auto)
        assertEquals(Limits(), s.limits)
        // Ab 1.08 gelten die neuen Schlüssel, auch wenn die alten anders lauten.
        val bools = mapOf("photoWifi" to false, "photoMobile" to true, "photoCharging" to true, "videoWifi" to true, "roaming" to true)
        val ints = mapOf("minBattery" to 30, "windowFrom" to 22, "windowTo" to 6, "mobileMonthMb" to 2000)
        val n = SettingsStore.read(
            { k, d -> bools[k] ?: d }, { old[it] }, { 0L }, { null },
            { k, d -> ints[k] ?: d }, { it in bools || it in ints || it == "videoWifi" },
        )
        assertEquals(Conditions(wifi = false, mobile = true, charging = true), n.photoCond)
        assertEquals(Conditions(wifi = true), n.videoCond)
        assertEquals(Limits(roaming = true, minBattery = 30, windowFrom = 22, windowTo = 6, mobileMonthMb = 2000), n.limits)
        assertTrue(n.mobileData)
    }

    @Test
    fun networkFollowsTheSwitches() {
        assertEquals(Need(NetNeed.Unmetered, false), needFor(Conditions(wifi = true)))
        assertEquals(Need(NetNeed.NotRoaming, false), needFor(Conditions(wifi = true, mobile = true)))
        assertEquals(Need(NetNeed.Connected, false, roamingOk = true), needFor(Conditions(wifi = true, mobile = true), Limits(roaming = true)))
        assertEquals(Need(NetNeed.Metered, true), needFor(Conditions(wifi = false, mobile = true, charging = true)))
        assertEquals(Need(NetNeed.Unmetered, false, batteryNotLow = true), needFor(Conditions(), Limits(minBattery = 20)))
        assertNull(needFor(Conditions(wifi = false, mobile = false)))
        assertEquals(Need(NetNeed.Connected, false), needForNow(mobileData = true, roaming = true))
    }

    @Test
    fun windowAlsoOverMidnight() {
        val night = Limits(windowFrom = 22, windowTo = 6)
        assertTrue(inWindow(night, 23))
        assertTrue(inWindow(night, 2))
        assertFalse(inWindow(night, 6))
        assertFalse(inWindow(night, 12))
        assertEquals(Duration.ofMinutes(9 * 60 + 30), untilWindow(night, noon))
        val day = Limits(windowFrom = 9, windowTo = 17)
        assertTrue(inWindow(day, 12))
        assertFalse(inWindow(day, 17))
        assertEquals(Duration.ZERO, untilWindow(day, noon))
        assertEquals(Duration.ofHours(15).plusMinutes(30), untilWindow(day, noon.withHour(17)))
        // Ohne Fenster (oder gleiche Stunden) immer.
        assertTrue(inWindow(Limits(), 3))
        assertTrue(inWindow(Limits(windowFrom = 5, windowTo = 5), 3))
    }

    @Test
    fun gateNamesWhatHoldsBack() {
        val l = Limits(minBattery = 30, notPowerSave = true, windowFrom = 22, windowTo = 6)
        val night = noon.withHour(23)
        assertEquals(Wait.Window, gate(l, Power(), noon))
        assertEquals(Wait.Battery, gate(l, Power(battery = 20), night))
        assertNull(gate(l, Power(battery = 20, charging = true), night))
        assertEquals(Wait.PowerSave, gate(l, Power(powerSave = true), night))
        assertNull(gate(l, Power(battery = 20, powerSave = true), noon, manual = true))
        assertNull(gate(l, Power(), night))
        assertEquals(Duration.ofMinutes(30), retryAfter(Wait.Battery, l, night))
    }

    @Test
    fun mobileDataLimits() {
        val l = Limits(mobileMaxMb = 100, mobileMonthMb = 500)
        assertTrue(mobileAllows(Kind.Video, 900 * MB, l, metered = false, usedBytes = 0))
        assertFalse(mobileAllows(Kind.Video, 101 * MB, l, metered = true, usedBytes = 0))
        assertTrue(mobileAllows(Kind.Photo, 101 * MB, l, metered = true, usedBytes = 0))
        assertFalse(mobileAllows(Kind.Photo, 10 * MB, l, metered = true, usedBytes = 495 * MB))
        assertTrue(monthUsedUp(l, 500 * MB))
        assertFalse(monthUsedUp(Limits(), Long.MAX_VALUE))
    }

    @Test
    fun waitReasonKnowsTheNewGrounds() {
        val wifi = DeviceState(online = true, unmetered = true, roaming = false, charging = false)
        val mobile = wifi.copy(unmetered = false)
        fun w(c: Conditions = Conditions(wifi = true, mobile = true), l: Limits = Limits(), d: DeviceState = wifi, now: LocalDateTime = noon, used: Long = 0) =
            waitReason(3, true, true, true, c, l, d, null, now, used)
        assertEquals(Wait.Android, w())
        assertEquals(Wait.Window, w(l = Limits(windowFrom = 1, windowTo = 5)))
        assertEquals(Wait.Battery, w(l = Limits(minBattery = 50), d = wifi.copy(battery = 10)))
        assertEquals(Wait.PowerSave, w(l = Limits(notPowerSave = true), d = wifi.copy(powerSave = true)))
        assertEquals(Wait.DataLimit, w(l = Limits(mobileMonthMb = 100), d = mobile, used = 100 * MB))
        assertEquals(Wait.Android, w(l = Limits(mobileMonthMb = 100), d = wifi, used = 100 * MB))
        assertEquals(Wait.Mobile, w(c = Conditions(wifi = false, mobile = true)))
        assertEquals(Wait.Roaming, w(d = mobile.copy(roaming = true)))
        assertEquals(Wait.Android, w(l = Limits(roaming = true), d = mobile.copy(roaming = true)))
        assertEquals(Wait.Manual, w(c = Conditions(wifi = false)))
        // Nur mobile Daten: im Ausland wartet es, außer Roaming ist erlaubt.
        assertEquals(Wait.Roaming, w(c = Conditions(wifi = false, mobile = true), d = mobile.copy(roaming = true)))
        assertEquals(Wait.Android, w(c = Conditions(wifi = false, mobile = true), l = Limits(roaming = true), d = mobile.copy(roaming = true)))
    }
}
