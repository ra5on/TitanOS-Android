package io.github.ra5on.titanos.files

import android.content.Context
import io.github.ra5on.titanos.model.FileRoot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.UUID

/** Original and edited content stay together with the NAS revision used for conditional writes. */
@Serializable
internal data class TextDraft(
    val root: FileRoot,
    val path: String,
    val original: String,
    val text: String,
    val version: String,
    val copyId: String = UUID.randomUUID().toString(),
) {
    val copyPath: String get() {
        val name = path.substringAfterLast('/')
        val stem = name.substringBeforeLast('.', name).take(100)
        val ext = name.removePrefix(name.substringBeforeLast('.', name))
        return path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } +
            "$stem ($copyId)$ext"
    }
}

internal class TextDrafts(context: Context, scope: String) {
    internal val prefs = context.getSharedPreferences("text-drafts-" + hash(scope), Context.MODE_PRIVATE)

    fun list(): List<TextDraft> = prefs.all.values.filterIsInstance<String>().map { Json.decodeFromString<TextDraft>(it) }
    fun get(root: String, path: String, id: String? = null): TextDraft? {
        val primary = read(key(root, path))
        if (primary != null && (id == null || primary.copyId == id)) return primary
        if (id != null) return read(id)?.takeIf { it.root.id == root && it.path == path }
        return list().firstOrNull { it.root.id == root && it.path == path }
    }

    /** Two separate windows may edit the same file before either one writes to the NAS. */
    fun put(d: TextDraft, previous: TextDraft?): TextDraft = synchronized(prefs) {
        val primaryKey = key(d.root.id, d.path)
        val primary = read(primaryKey)
        val existing = if (primary?.copyId == d.copyId) primary else read(d.copyId)
        val next = if (existing != null && existing != previous) d.copy(copyId = UUID.randomUUID().toString()) else d
        val slot = if (primary?.copyId == next.copyId || (primary == null && existing == null)) primaryKey else next.copyId
        prefs.edit().putString(slot, Json.encodeToString(next)).apply()
        next
    }

    fun remove(d: TextDraft) = synchronized(prefs) {
        val primaryKey = key(d.root.id, d.path)
        val slot = if (read(primaryKey) == d) primaryKey else d.copyId
        if (read(slot) == d) prefs.edit().remove(slot).apply()
    }

    private fun read(key: String): TextDraft? = prefs.getString(key, null)?.let { Json.decodeFromString(it) }

    private fun key(root: String, path: String) = hash("${root.length}:$root$path")
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** On an ambiguous response, compare the stored content before retrying or removing the draft. */
internal suspend fun syncTextDraft(api: FilesApi, d: TextDraft, copy: Boolean): TextDoc {
    val path = if (copy) d.copyPath else d.path
    if (copy) {
        try {
            api.putContent(d.root.id, path, "none", d.text.toByteArray())
        } catch (e: io.github.ra5on.titanos.net.ApiException) {
            if (e.status != 409) throw e
        }
    } else {
        val atNas = api.text(d.root.id, path)
        if (atNas.content == d.text) return atNas
        api.saveText(d.root.id, path, d.text, d.version)
    }
    val verified = api.text(d.root.id, path)
    if (verified.content != d.text) throw java.io.IOException("Stored text differs")
    return verified
}
