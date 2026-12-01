package io.github.ra5on.titanos.files

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * Eigene Kopien zum Hochladen (`files/outbox/`): für Dateien aus dem
 * Teilen-Menü (deren Leseerlaubnis endet mit der Activity) und für Quellen
 * ohne dauerhafte Leseerlaubnis. Der Auftrag löscht die Kopie danach.
 */
object Outbox {
    fun dir(context: Context) = File(context.filesDir, "outbox").apply { mkdirs() }

    /** Die Datei hinter [uri], wenn sie eine eigene Kopie im Ausgang ist (`file://`, unter [dir]); sonst null. */
    fun own(context: Context, uri: Uri): File? = inside(dir(context), uri.takeIf { it.scheme == "file" }?.path)

    internal fun inside(dir: File, path: String?): File? {
        path ?: return null
        val root = dir.canonicalFile
        val f = File(path).canonicalFile
        return f.takeIf { it.path.startsWith(root.path + File.separator) }
    }

    @Throws(IOException::class)
    fun copy(context: Context, uri: Uri, name: String): File {
        val folder = File(dir(context), System.nanoTime().toString()).apply { mkdirs() }
        val target = File(folder, name.replace('/', '_').ifBlank { "upload" })
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException("cannot read")).use { input ->
                target.outputStream().use { input.copyTo(it) }
            }
        } catch (e: Exception) {
            target.delete()
            folder.delete()
            throw if (e is IOException) e else IOException(e)
        }
        return target
    }

    /** Eine fertige Datei der App in den Ausgang verschieben (Speichern im Anbieter scheiterte). */
    @Throws(IOException::class)
    fun adopt(context: Context, file: File, name: String): File = adopt(dir(context), file, name)

    @Throws(IOException::class)
    internal fun adopt(dir: File, file: File, name: String): File {
        val folder = File(dir, System.nanoTime().toString()).apply { mkdirs() }
        val target = File(folder, name.replace('/', '_').ifBlank { "upload" })
        if (!file.renameTo(target)) {
            try {
                file.copyTo(target, overwrite = true)
            } catch (e: Exception) {
                target.delete()
                folder.delete()
                throw if (e is IOException) e else IOException(e)
            }
            file.delete()
        }
        return target
    }

    /**
     * Kopien, zu denen kein Auftrag mehr gehört (App beendet, Auftrag gelöscht).
     * Gescheiterte Aufträge behalten ihre Kopie, damit „Erneut“ auch nach einem
     * Neustart der App geht; sie geht erst mit dem Auftrag oder nach dem Hochladen.
     */
    fun prune(context: Context, store: TransferStore) = prune(dir(context), store)

    internal fun prune(dir: File, store: TransferStore) {
        val live = synchronized(store) { store.items.filter { it.keepsCopy }.mapNotNull { it.source?.let(Uri::parse)?.path }.toSet() }
        dir.listFiles()?.forEach { folder ->
            val files = folder.listFiles().orEmpty()
            if (files.none { it.path in live }) {
                files.forEach { it.delete() }
                folder.delete()
            }
        }
    }
}
