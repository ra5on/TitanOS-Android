package io.github.ra5on.titanos

import android.content.Intent
import android.os.Bundle
import androidx.core.content.edit
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ra5on.titanos.net.PairLink
import io.github.ra5on.titanos.ui.theme.TitanTheme

class MainActivity : ComponentActivity() {
    /** Ein Kopplungslink aus dem Browser („Auf diesem Handy öffnen“); gekoppelt wird erst nach Tippen. */
    private var pendingLink by mutableStateOf<PairLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) take(intent)
        val graph = (application as TitanApp).graph
        setContent {
            TitanTheme {
                AppRoot(graph, pendingLink, onLinkTaken = { pendingLink = null })
            }
        }
    }

    /**
     * Strg/⌘+K öffnet „Schnell finden“ (wie im Web), wo die Oberfläche die Taste
     * nicht selbst braucht: Terminal und VM-Bildschirm nehmen sie zuerst, die
     * Systemsteuerung setzt damit die Tastatur in ihre Suche.
     */
    /** Beim Kommen in den Vordergrund kurz nach einer neuen Version sehen (1.02; höchstens alle 6 h, 10 s Zeitgrenze). */
    override fun onStart() {
        super.onStart()
        io.github.ra5on.titanos.update.UpdateHint.onForeground(this, (application as TitanApp).graph.scope)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        // Kommt nur hier an, wenn keine Ansicht die Taste genommen hat.
        if (keyCode == android.view.KeyEvent.KEYCODE_K && (event.isCtrlPressed || event.isMetaPressed) && !event.isAltPressed && !event.isShiftPressed) {
            val graph = (application as TitanApp).graph
            if (graph.pairing != null) {
                graph.openPalette = !graph.openPalette
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val graph = (application as TitanApp).graph
        // Widget, Kachel, Gerätesteuerung oder Mitteilung eines bestimmten NAS: dorthin wechseln, bevor sich etwas öffnet.
        val nas = intent.getStringExtra(io.github.ra5on.titanos.net.NasRegistry.EXTRA_NAS)
            ?: io.github.ra5on.titanos.notify.NotifyRuntime.nasOf(intent)
        if (nas != null) {
            intent.removeExtra(io.github.ra5on.titanos.net.NasRegistry.EXTRA_NAS)
            if (graph.registry.profile(nas) != null) graph.switchTo(nas)
        }
        // Kurzbefehl oder Gerätesteuerung: ein Programm der Startseite.
        intent.getStringExtra(Shortcuts.EXTRA_PROGRAM)?.let {
            intent.removeExtra(Shortcuts.EXTRA_PROGRAM)
            graph.openShortcut = it
        }
        if (intent.getBooleanExtra(io.github.ra5on.titanos.update.UpdateWorker.EXTRA_OPEN_ABOUT, false)) {
            intent.removeExtra(io.github.ra5on.titanos.update.UpdateWorker.EXTRA_OPEN_ABOUT)
            graph.openAbout = true
        }
        // Mitteilung einer Übertragung (laufend, fertig, gescheitert): Dateien › Übertragungen.
        if (intent.getBooleanExtra(io.github.ra5on.titanos.files.TransferNotices.EXTRA_OPEN_TRANSFERS, false)) {
            intent.removeExtra(io.github.ra5on.titanos.files.TransferNotices.EXTRA_OPEN_TRANSFERS)
            graph.openTransfers = true
        }
        if (intent.getBooleanExtra(io.github.ra5on.titanos.widgets.PhotosWidget.EXTRA_OPEN_PHOTOS, false)) {
            intent.removeExtra(io.github.ra5on.titanos.widgets.PhotosWidget.EXTRA_OPEN_PHOTOS)
            graph.openPhotos = true
        }
        // Mitteilung oder Kachel des VPN: die Seite „VPN“.
        if (intent.getBooleanExtra(io.github.ra5on.titanos.vpn.VpnNotify.EXTRA_OPEN_VPN, false)) {
            intent.removeExtra(io.github.ra5on.titanos.vpn.VpnNotify.EXTRA_OPEN_VPN)
            graph.openVpn = true
        }
        // Tippen auf eine Mitteilung: die Liste der Mitteilungen.
        io.github.ra5on.titanos.notify.NotifyRuntime.take(intent, this)
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.dataString ?: return
        val link = PairLink.parse(data) ?: return
        val used = getSharedPreferences("pair-links", MODE_PRIVATE)
        if (used.getBoolean(link.code, false)) return
        used.edit { putBoolean(link.code, true) }
        // Erster Start nach dem Update auf mehrere NAS: Android liefert den Link, mit dem die alte
        // Fassung gekoppelt wurde, noch einmal. Gehört er zum übernommenen NAS, nicht neu koppeln.
        val pins = link.addresses.map { it.spki }.filter { it.isNotEmpty() }.toSet()
        if (graph.registry.migrated && graph.registry.profiles.any { p -> p.pairing.addresses.any { it.spki in pins } }) return
        pendingLink = link
    }
}
