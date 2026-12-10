package io.github.ra5on.titanos.files

import android.content.Context
import androidx.core.content.edit
import java.security.MessageDigest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The old unscoped history has no reliable NAS or account identity. */
internal object Recents {
    @Serializable
    data class Item(val root: String, val path: String, val size: Long, val modified: String)

    fun prefs(context: Context, scope: String) = context.getSharedPreferences(
        "file-history-" + MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).joinToString("") { "%02x".format(it) },
        Context.MODE_PRIVATE,
    )

    fun list(context: Context, scope: String): List<Item> {
        val raw = prefs(context, scope).getString("items", null) ?: return emptyList()
        return try {
            Json.decodeFromString<List<Item>>(raw)
        } catch (_: SerializationException) {
            emptyList()
        }
    }

    @Synchronized
    fun add(context: Context, scope: String, root: String, path: String, size: Long = 0, modified: String = "") {
        if (scope.isEmpty() || root.isEmpty() || path.isEmpty()) return
        val next = (listOf(Item(root, path, size, modified)) + list(context, scope).filterNot { it.root == root && it.path == path }).take(50)
        prefs(context, scope).edit { putString("items", Json.encodeToString(next)) }
    }
}

internal fun FilesModel.rememberDocument(location: Location, entry: io.github.ra5on.titanos.model.FileEntry) {
    val scope = resumeAccess?.api?.mediaScope ?: return
    if (!entry.dir) Recents.add(appContext, scope, location.root.id, location.full(entry.name), entry.size, entry.modified)
}
