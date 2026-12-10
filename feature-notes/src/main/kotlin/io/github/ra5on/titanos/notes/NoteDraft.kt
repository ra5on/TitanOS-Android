package io.github.ra5on.titanos.notes

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.ra5on.titanos.net.NasConnection
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class NoteDraft(val folder: String, val original: Note?, val text: String)

internal class NoteDraftStore(context: Context, scope: String) {
    private val prefs = context.getSharedPreferences("note-drafts", Context.MODE_PRIVATE)
    private val key = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).joinToString("") { "%02x".format(it) }

    fun exists(): Boolean = prefs.contains(key)

    fun observe(listener: (Boolean) -> Unit): () -> Unit {
        val change = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed == key) listener(exists())
        }
        prefs.registerOnSharedPreferenceChangeListener(change)
        listener(exists())
        return { prefs.unregisterOnSharedPreferenceChangeListener(change) }
    }

    fun read(): NoteDraft? = prefs.getString(key, null)?.let { Json.decodeFromString(it) }
    fun write(draft: NoteDraft) {
        require(draft.original?.let { !it.locked && !it.readOnly } != false)
        prefs.edit().putString(key, Json.encodeToString(draft)).apply()
    }
    fun clear() = prefs.edit().remove(key).apply()
}

/** The launcher only shows the presence of a private draft. Opening checks the current note or folder. */
object ResumeNote {
    @Composable
    fun exists(context: Context, scope: String): Boolean {
        val store = remember(context, scope) { NoteDraftStore(context.applicationContext, scope) }
        var present by remember(store) { mutableStateOf(store.exists()) }
        DisposableEffect(store) {
            val stop = store.observe { present = it }
            onDispose(stop)
        }
        return present
    }

    suspend fun available(context: Context, connection: NasConnection): Boolean {
        val draft = NoteDraftStore(context, connection.mediaScope).read() ?: return false
        val api = NotesApi(connection)
        val note = draft.original
        return try {
            if (note != null) api.note(note.id).let { !it.locked && !it.readOnly }
            else api.list().let { library -> draft.folder.isEmpty() || library.folders.any { it.id == draft.folder && !it.readOnly } }
        } catch (e: java.io.IOException) {
            if (e is java.net.ConnectException || e is java.net.UnknownHostException ||
                e is java.net.NoRouteToHostException || e is java.net.SocketTimeoutException) true else throw e
        }
    }
}
