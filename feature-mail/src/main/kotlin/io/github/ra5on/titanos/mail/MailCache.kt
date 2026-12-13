package io.github.ra5on.titanos.mail

import android.content.Context
import io.github.ra5on.titanos.net.NasConnection
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** Die erste Seite einer Liste, wie sie zuletzt vom NAS kam. */
@Serializable
data class ListSnap(val rows: List<MessageRow> = emptyList(), val total: Int = 0, val next: Long = 0, val cursor: String = "")

/**
 * Zwischenspeicher von Mail auf dem Handy (1.09): Postfächer, Ordner, die
 * erste Seite jeder Liste und zuletzt gelesene Nachrichten. Beim Öffnen
 * steht sofort der letzte Stand da; das NAS liefert danach still nur, was
 * sich geändert hat. Liegt im App-Speicher ohne Sicherung, getrennt je Konto
 * und Gerät der Kopplung, und geht mit der Kopplung.
 */
class MailCache internal constructor(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val writeLock = Any()

    fun accounts(): List<MailAccount>? = read("accounts.json", ListSerializer(MailAccount.serializer()))
    fun saveAccounts(list: List<MailAccount>) = write("accounts.json", ListSerializer(MailAccount.serializer()), list)

    fun folders(account: String): List<MailFolder>? = read("folders-${hash(account)}.json", ListSerializer(MailFolder.serializer()))
    fun saveFolders(account: String, list: List<MailFolder>) = write("folders-${hash(account)}.json", ListSerializer(MailFolder.serializer()), list)

    fun list(account: String, folder: String): ListSnap? = read("list-${hash("$account\u0000$folder")}.json", ListSnap.serializer())
    fun saveList(account: String, folder: String, snap: ListSnap) = write("list-${hash("$account\u0000$folder")}.json", ListSnap.serializer(), snap)

    fun message(account: String, folder: String, uid: Long): Message? =
        read("msg/${hash("$account\u0000$folder\u0000$uid")}.json", Message.serializer())

    /** Gelesene Nachricht merken; es bleiben die [MAX_MESSAGES] zuletzt geöffneten. */
    fun saveMessage(account: String, folder: String, m: Message) {
        write("msg/${hash("$account\u0000$folder\u0000${m.uid}")}.json", Message.serializer(), m)
        val all = File(dir, "msg").listFiles().orEmpty()
        if (all.size > MAX_MESSAGES) all.sortedBy { it.lastModified() }.take(all.size - MAX_MESSAGES).forEach { it.delete() }
    }

    /** Verschoben oder gelöscht: am alten Ort nicht mehr zeigen. */
    fun forgetMessages(account: String, folder: String, uids: Collection<Long>) {
        for (uid in uids) File(dir, "msg/${hash("$account\u0000$folder\u0000$uid")}.json").delete()
    }

    private fun <T> read(name: String, s: KSerializer<T>): T? = runCatching {
        val f = File(dir, name)
        if (!f.isFile) null else json.decodeFromString(s, f.readText()).also { f.setLastModified(System.currentTimeMillis()) }
    }.getOrNull()

    private fun <T> write(name: String, s: KSerializer<T>, value: T) {
        synchronized(writeLock) {
            runCatching {
                val f = File(dir, name)
                f.parentFile?.mkdirs()
                val prefix = if (f.name.length >= 3) f.name else "${f.name}___"
                val tmp = File.createTempFile(prefix, ".tmp", f.parentFile)
                var renamed = false
                try {
                    tmp.writeText(json.encodeToString(s, value))
                    renamed = tmp.renameTo(f) || (f.delete() && tmp.renameTo(f))
                } finally {
                    if (!renamed) tmp.delete()
                }
            }
        }
    }

    companion object {
        const val MAX_MESSAGES = 200
        private const val ROOT = "mail-cache"

        internal fun hash(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

        /** Zwischenspeicher des Kontos dieser Verbindung; null ohne Kopplung oder Kontext. */
        fun of(context: Context?, nas: NasConnection): MailCache? {
            val owner = nas.owner ?: return null
            return context?.let { MailCache(File(it.noBackupFilesDir, "$ROOT/${hash(owner)}")) }
        }

        /** Beim Entkoppeln: den Stand dieses Kontos löschen ([owner] wie [NasConnection.owner]). */
        fun forget(context: Context, owner: String) {
            runCatching { File(context.noBackupFilesDir, "$ROOT/${hash(owner)}").deleteRecursively() }
            runCatching { File(context.cacheDir, "mail").deleteRecursively() }
        }

        /** Mit der letzten Kopplung: alles. */
        fun clearAll(context: Context) {
            runCatching { File(context.noBackupFilesDir, ROOT).deleteRecursively() }
            runCatching { File(context.cacheDir, "mail").deleteRecursively() }
        }
    }
}
