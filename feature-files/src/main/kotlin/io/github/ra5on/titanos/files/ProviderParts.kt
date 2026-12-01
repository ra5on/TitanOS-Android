package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.model.FileRoot
import java.util.concurrent.ConcurrentHashMap

/**
 * Ablagen je NAS für den Dokumenten-Anbieter (F3, App 1.04): ein Abruf
 * gilt [ttlMs] lang. Ein gescheiterter Abruf wird nie als leere Liste
 * gemerkt; dann gilt der letzte gelungene Stand dieses NAS, sonst null
 * („unbekannt“). Nach einem Fehler wird [retryMs] lang nicht neu gefragt,
 * damit eine Liste mit vielen Zeilen das NAS nicht je Zeile anfragt.
 */
internal class RootsCache(
    private val fetch: (nas: String) -> List<FileRoot>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = 30_000,
    private val retryMs: Long = 5_000,
) {
    private class Entry(val at: Long, val list: List<FileRoot>)

    private val good = ConcurrentHashMap<String, Entry>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    fun get(nas: String): List<FileRoot>? {
        val now = clock()
        val known = good[nas]
        if (known != null && now - known.at < ttlMs) return known.list
        failedAt[nas]?.let { if (now - it < retryMs) return known?.list }
        val list = try {
            fetch(nas)
        } catch (e: Exception) {
            failedAt[nas] = now
            return known?.list
        }
        failedAt.remove(nas)
        good[nas] = Entry(now, list)
        return list
    }

    companion object {
        /** Nur Freigaben, Volumes und USB-Laufwerke erscheinen in der Dateiauswahl. */
        fun visible(list: List<FileRoot>) = list.filter { it.kind == "share" || it.kind == "volume" || it.kind == "usb" }

        /**
         * Löschen über den Anbieter: false in den Papierkorb, true endgültig (nur
         * wenn die Ablage sicher keinen hat). null: die Ablagen sind unbekannt
         * oder die Ablage fehlt darin; dann wird nicht gelöscht.
         */
        fun permanentDelete(roots: List<FileRoot>?, root: String, path: String): Boolean? {
            val r = roots?.firstOrNull { it.id == root } ?: return null
            val trash = r.recycle || r.bins.orEmpty().any { path.startsWith("$it/") }
            return !trash
        }
    }
}
