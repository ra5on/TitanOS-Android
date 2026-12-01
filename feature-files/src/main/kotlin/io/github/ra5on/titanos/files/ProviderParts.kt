package io.github.ra5on.titanos.files

import io.github.ra5on.titanos.model.FileRoot
import io.github.ra5on.titanos.net.TitanApi
import io.github.ra5on.titanos.net.Uploader
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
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

/**
 * Speichern einer Datei, die eine andere App über den Anbieter geschrieben
 * hat (F1, App 1.04). Erst direkt hochladen; scheitert das, geht die Datei
 * in den Ausgang und wird ein wiederholbarer Auftrag. Sie wird nie
 * verworfen, ohne dass sie am NAS ist.
 */
internal object ProviderSave {
    /**
     * Lädt [file] nach [root]/[path] ([conflict] „replace“ oder „rename“).
     * true: direkt am NAS, die Kopie ist gelöscht. false: die Datei liegt im
     * Ausgang [outbox] und ist an [queue] übergeben.
     */
    @Throws(IOException::class)
    fun save(outbox: File, api: TitanApi?, root: String, path: String, file: File, conflict: String, queue: (File) -> Unit): Boolean {
        val dir = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val uploaded = api != null && try {
            runBlocking {
                val start = api.uploadStart(root, dir, name, file.length(), conflict = conflict)
                Uploader(api).upload(start, { file.inputStream() })
            }
            true
        } catch (e: Exception) {
            false
        }
        if (uploaded) {
            file.delete()
            return true
        }
        queue(Outbox.adopt(outbox, file, name))
        return false
    }

    /** Ein Name, den es in [taken] noch nicht gibt: „a.txt“, sonst „a (2).txt“ … „a (99).txt“; null, wenn alle vergeben sind. */
    fun freeName(name: String, taken: Set<String>): String? {
        var n = name
        repeat(99) {
            if (n !in taken) return n
            n = otherName(n)
        }
        return null
    }

    /** Freigabe und Ordner für Übertragungen, z. B. „Documents/Briefe“. */
    fun place(rootName: String, dir: String) = (listOf(rootName) + dir.split('/').filter { it.isNotEmpty() }).joinToString("/")
}
