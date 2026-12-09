package io.github.ra5on.titanos.notes

import android.content.Context
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class NoteDraft(val folder: String, val original: Note?, val text: String)

internal class NoteDraftStore(context: Context, scope: String) {
    private val prefs = context.getSharedPreferences("note-drafts", Context.MODE_PRIVATE)
    private val key = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).joinToString("") { "%02x".format(it) }

    fun read(): NoteDraft? = prefs.getString(key, null)?.let { Json.decodeFromString(it) }
    fun write(draft: NoteDraft) {
        require(draft.original?.let { !it.locked && !it.readOnly } != false)
        prefs.edit().putString(key, Json.encodeToString(draft)).apply()
    }
    fun clear() = prefs.edit().remove(key).apply()
}
