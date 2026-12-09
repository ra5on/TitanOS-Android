package io.github.ra5on.titanos.notes

import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.decode
import io.github.ra5on.titanos.net.jsonBody
import io.github.ra5on.titanos.net.throwIfError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.OutputStream

@Serializable
internal data class Folder(val id: String, val name: String, val parent: String = "", val readOnly: Boolean = false)

@Serializable
internal data class Note(
    val id: String,
    val title: String = "",
    val folder: String = "",
    val excerpt: String = "",
    val sharedBy: String = "",
    val readOnly: Boolean = false,
    val pinned: Boolean = false,
    val locked: Boolean = false,
    val rev: Long = 0,
    val text: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

@Serializable
internal data class Attachment(val id: String, val name: String, val encrypted: Boolean = false)

@Serializable
internal data class SearchHit(val note: Note, val line: String = "")

@Serializable
internal data class Library(val folders: List<Folder> = emptyList(), val notes: List<Note> = emptyList())

@Serializable
private data class Create(val folder: String, val text: String)

@Serializable
private data class Edit(val text: String, val rev: Long)

internal class NotesApi(private val nas: NasConnection) {
    private fun url(base: HttpUrl, id: String? = null) = base.newBuilder()
        .encodedPath("/api/v1/notes").apply { if (id != null) addPathSegment("notes").addPathSegment(id) }.build()

    suspend fun list(): Library = withContext(Dispatchers.IO) {
        nas.execute { Request.Builder().url(url(it)).build() }.decode<Library>()
    }

    suspend fun search(term: String): List<SearchHit> = withContext(Dispatchers.IO) {
        nas.execute { base ->
            Request.Builder().url(url(base).newBuilder().addPathSegment("search").addQueryParameter("q", term).build()).build()
        }.decode<List<SearchHit>>()
    }

    suspend fun download(note: Note, attachment: Attachment, open: () -> OutputStream) = withContext(Dispatchers.IO) {
        require(!note.locked && !attachment.encrypted && attachment in note.attachments)
        nas.execute { base ->
            val route = url(base, note.id).newBuilder().addPathSegment("attachments").addPathSegment(attachment.id).build()
            Request.Builder().url(route).build()
        }.use { response ->
            response.throwIfError()
            open().use { out -> response.body.byteStream().copyTo(out) }
        }
    }

    suspend fun note(id: String): Note = withContext(Dispatchers.IO) {
        nas.execute { Request.Builder().url(url(it, id)).build() }.decode<Note>()
    }

    suspend fun create(folder: String, text: String): Note = withContext(Dispatchers.IO) {
        nas.execute { Request.Builder().url(url(it).newBuilder().addPathSegment("notes").build()).post(jsonBody(Create(folder, text))).build() }.decode<Note>()
    }

    suspend fun save(note: Note, text: String): Note = withContext(Dispatchers.IO) {
        require(!note.locked && !note.readOnly && note.text != null && note.rev > 0)
        nas.execute { Request.Builder().url(url(it, note.id)).put(jsonBody(Edit(text, note.rev))).build() }.decode<Note>()
    }
    /** After a lost response the same revision may already contain the draft. */
    suspend fun sync(note: Note, text: String): Note {
        try {
            save(note, text)
        } catch (e: io.github.ra5on.titanos.net.ApiException) {
            if (e.code != "notes_conflict") throw e
            return this.note(note.id).takeIf { !it.locked && it.text == text } ?: throw e
        }
        return verify(note.id, text)
    }

    suspend fun verify(id: String, text: String): Note =
        note(id).takeIf { !it.locked && it.text == text } ?: throw java.io.IOException("Stored note differs")

}

private val task = Regex("""^(\s*[-+*]\s+\[)([ xX])(]\s+)(.*)$""")
private val fence = Regex("""^\s*(`{3,}|~{3,})(.*)$""")
private val rich = Regex("""(?m)^\s*`{3,}titanos-note\s*$""")

internal fun hasRichBlocks(source: String) = rich.containsMatchIn(source)

internal fun withoutRichBlocks(source: String): String = source.replace(
    Regex("""(?ms)^ *```titanos-note[^\n]*\n.*?^( *```[ \t\r]*$|\z)"""), "",
)

internal data class CheckLine(val index: Int, val label: String, val checked: Boolean)

internal fun checklist(source: String): List<CheckLine> = buildList {
    var open: String? = null
    source.lineSequence().forEachIndexed { index, line ->
        val marker = fence.matchEntire(line)
        if (marker != null) {
            val marks = marker.groupValues[1]
            val active = open
            if (active == null) open = marks
            else if (active.first() == marks.first() && marks.length >= active.length && marker.groupValues[2].isBlank()) open = null
        } else if (open == null) {
            val m = task.matchEntire(line) ?: return@forEachIndexed
            add(CheckLine(index, m.groupValues[4], m.groupValues[2] != " "))
        }
    }
}

/** Change only the selected check mark, preserving the original Markdown bytes everywhere else. */
internal fun checkText(source: String, index: Int, checked: Boolean): String {
    if (checklist(source).none { it.index == index }) return source
    return source.splitToSequence('\n').mapIndexed { i, line ->
        if (i != index) line else task.find(line.trimEnd('\r'))?.let {
            line.replaceRange(it.groups[2]!!.range, if (checked) "x" else " ")
        } ?: line
    }.joinToString("\n")
}
