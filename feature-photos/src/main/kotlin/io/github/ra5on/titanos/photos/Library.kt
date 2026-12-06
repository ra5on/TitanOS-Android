package io.github.ra5on.titanos.photos

import android.app.Application
import android.content.ContentUris
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Eine Aufnahme der Foto-App (1.08) mit dem, was die Bibliothek zeigt. */
data class LibItem(
    val item: MediaItem,
    val favorite: Boolean = false,
    val mime: String = "",
    val width: Int = 0,
    val height: Int = 0,
    /** Im Papierkorb: bis wann Android sie behält. */
    val expires: Instant? = null,
) {
    val id: Long get() = item.id
    val media: Media get() = item.media
}

/** Ein Album am Handy (ein Ordner mit Aufnahmen). */
data class Album(val path: String, val name: String, val count: Int, val cover: Long)

/** Welche Liste die Foto-App zeigt. */
sealed class Shelf {
    data object All : Shelf()
    data object Favorites : Shelf()
    data object Videos : Shelf()
    data object Trash : Shelf()
    data class Folder(val path: String, val name: String) : Shelf()

    /** Als Text, damit es eine Drehung des Bildschirms übersteht. */
    fun key(): String = when (this) {
        All -> "all"
        Favorites -> "fav"
        Videos -> "videos"
        Trash -> "trash"
        is Folder -> "folder:$path\u0000$name"
    }

    companion object {
        fun of(key: String): Shelf = when {
            key == "fav" -> Favorites
            key == "videos" -> Videos
            key == "trash" -> Trash
            key.startsWith("folder:") -> key.removePrefix("folder:").split('\u0000').let { parts -> Folder(parts[0], parts.getOrElse(1) { parts[0] }) }
            else -> All
        }
    }
}

// ---- Regeln ohne Android (Unit-Tests) ----

/** Die Aufnahmen eines Regals, das Neueste zuerst. */
fun shelfItems(all: List<LibItem>, trash: List<LibItem>, shelf: Shelf): List<LibItem> = when (shelf) {
    Shelf.All -> all
    Shelf.Favorites -> all.filter { it.favorite }
    Shelf.Videos -> all.filter { it.media.kind == Kind.Video }
    Shelf.Trash -> trash
    is Shelf.Folder -> all.filter { it.media.folder == shelf.path }
}.sortedByDescending { it.media.taken }

/** Alben am Handy: die Kamera zuerst, dann nach Anzahl. */
fun albumsOf(all: List<LibItem>): List<Album> =
    all.groupBy { it.media.folder }.map { (path, list) ->
        val newest = list.maxBy { it.media.taken }
        Album(path, list.first().item.bucket.ifEmpty { path.trim('/').substringAfterLast('/').ifEmpty { path } }, list.size, newest.id)
    }.sortedWith(compareByDescending<Album> { defaultFolder(it.path) }.thenByDescending { it.count })

/** „Heute vor … Jahren“: Aufnahmen vom selben Tag in früheren Jahren, nach Jahren gruppiert (neueste zuerst). */
fun memories(all: List<LibItem>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Int, List<LibItem>>> =
    all.mapNotNull { i ->
        val d = i.media.taken.atZone(zone).toLocalDate()
        if (d.year < today.year && d.monthValue == today.monthValue && d.dayOfMonth == today.dayOfMonth) (today.year - d.year) to i else null
    }.groupBy({ it.first }, { it.second }).toSortedMap().map { (years, list) -> years to list.sortedByDescending { it.media.taken } }

/**
 * Suche in der Bibliothek: Teile des Namens, des Albums, des Jahres oder
 * Monats („2024“, „März“, „märz 2023“). Alle Wörter müssen passen.
 */
fun searchLibrary(all: List<LibItem>, query: String, monthNames: List<String>, zone: ZoneId = ZoneId.systemDefault()): List<LibItem> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return all
    return all.filter { i ->
        val d = i.media.taken.atZone(zone).toLocalDate()
        val hay = listOf(i.media.name, i.item.bucket, i.media.folder, d.year.toString(), monthNames.getOrElse(d.monthValue - 1) { "" }, d.toString())
            .joinToString(" ").lowercase()
        words.all { it in hay }
    }
}

/** Neue Spaltenzahl nach einem Zoom mit zwei Fingern (größer: weniger Spalten). */
fun columnsAfterZoom(columns: Int, zoom: Float, min: Int = 2, max: Int = 7): Int = when {
    zoom > 1.25f -> (columns - 1).coerceAtLeast(min)
    zoom < 0.8f -> (columns + 1).coerceAtMost(max)
    else -> columns
}

/** Bereich zwischen zwei Stellen einer Liste, egal in welcher Richtung gezogen. */
fun rangeIds(ids: List<Long>, from: Int, to: Int): Set<Long> {
    if (ids.isEmpty()) return emptySet()
    val a = from.coerceIn(0, ids.lastIndex)
    val b = to.coerceIn(0, ids.lastIndex)
    return ids.subList(minOf(a, b), maxOf(a, b) + 1).toSet()
}

/**
 * Alle Aufnahmen am Handy für die Foto-App (1.08): Bibliothek, Favoriten,
 * Papierkorb, Alben, „Heute vor … Jahren“ und welche schon auf dem NAS sind.
 * Ändert sich der MediaStore, liest sie neu (gebündelt).
 */
class PhotoLibrary(private val app: Application, private val nas: String, private val scope: CoroutineScope) {
    var items by mutableStateOf<List<LibItem>>(emptyList())
        private set
    var trash by mutableStateOf<List<LibItem>>(emptyList())
        private set
    var saved by mutableStateOf<Set<Long>>(emptySet())
        private set
    var loading by mutableStateOf(true)
        private set

    /** Schnelles Nachschlagen je Kennung (Seiten der Ansicht, Leiste der Nachbarbilder). */
    private var byId: Map<Long, LibItem> = emptyMap()

    private val prefs = app.getSharedPreferences("photos-app", android.content.Context.MODE_PRIVATE)

    /** Spalten im Raster (2–7), mit zwei Fingern geändert. */
    var columns by mutableStateOf(prefs.getInt("columns", 4).coerceIn(2, 7))
        private set

    fun changeColumns(n: Int) {
        columns = n.coerceIn(2, 7)
        prefs.edit().putInt("columns", columns).apply()
    }

    private var observer: ContentObserver? = null
    private var pending: Job? = null
    private var users = 0

    fun start() {
        users++
        if (users > 1) return
        refresh()
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                // Viele Änderungen kurz hintereinander (Kamera, Löschen) nur einmal lesen.
                pending?.cancel()
                pending = scope.launch {
                    delay(500)
                    refresh()
                }
            }
        }
        observer = o
        app.contentResolver.registerContentObserver(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, o)
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        observer?.let { app.contentResolver.unregisterContentObserver(it) }
        observer = null
    }

    fun refresh() {
        scope.launch {
            if (MediaAccess.access(app) == Access.None) {
                items = emptyList()
                trash = emptyList()
                byId = emptyMap()
                loading = false
                return@launch
            }
            val (all, bin) = withContext(Dispatchers.IO) {
                runCatching { scan(trashed = false) }.getOrDefault(emptyList()) to runCatching { scan(trashed = true) }.getOrDefault(emptyList())
            }
            val s = SettingsStore(app, nas).load()
            val marks = BackupStore.get(app, nas).snapshot().marks()
            byId = (bin + all).associateBy { it.id }
            items = all
            trash = bin
            saved = all.filter { isSaved(it.media, marks[it.id], s.targetOf(it.media.kind)) }.mapTo(HashSet()) { it.id }
            loading = false
        }
    }

    fun item(id: Long): MediaItem? = byId[id]?.item

    fun lib(id: Long): LibItem? = byId[id]

    private fun uris(ids: Collection<Long>): List<Uri> = ids.mapNotNull { item(it)?.uri }

    /** Android fragt selbst; danach liest die Bibliothek neu (ContentObserver). */
    fun favoriteRequest(ids: Collection<Long>, on: Boolean): IntentSender? =
        uris(ids).takeIf { it.isNotEmpty() }?.let { MediaStore.createFavoriteRequest(app.contentResolver, it, on).intentSender }

    /** In den Papierkorb des Handys (Android behält sie 30 Tage) bzw. zurück. */
    fun trashRequest(ids: Collection<Long>, toTrash: Boolean): IntentSender? =
        uris(ids).takeIf { it.isNotEmpty() }?.let { MediaStore.createTrashRequest(app.contentResolver, it, toTrash).intentSender }

    /** Endgültig löschen (nur aus dem Papierkorb angeboten). */
    fun deleteRequest(ids: Collection<Long>): IntentSender? =
        uris(ids).takeIf { it.isNotEmpty() }?.let { MediaStore.createDeleteRequest(app.contentResolver, it).intentSender }

    private fun scan(trashed: Boolean): List<LibItem> {
        val out = ArrayList<LibItem>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.MediaColumns.IS_FAVORITE,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DATE_EXPIRES,
        )
        val args = Bundle().apply {
            putString(
                android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE},${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})",
            )
            putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        app.contentResolver.query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), projection, args, null)?.use { c ->
            while (c.moveToNext()) {
                val kind = if (c.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) Kind.Video else Kind.Photo
                val taken = if (!c.isNull(6) && c.getLong(6) > 0) Instant.ofEpochMilli(c.getLong(6)) else Instant.ofEpochSecond(c.getLong(7))
                val name = c.getString(2) ?: continue
                val bucket = c.getString(4).orEmpty()
                val item = MediaItem(
                    Media(c.getLong(0), kind, name, c.getString(3).orEmpty(), c.getLong(5), taken, c.getLong(8), bucket),
                    volume = c.getString(9) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY,
                    bucket = bucket,
                )
                out += LibItem(
                    item,
                    favorite = c.getInt(10) == 1,
                    mime = c.getString(11).orEmpty(),
                    width = c.getInt(12),
                    height = c.getInt(13),
                    expires = if (trashed && !c.isNull(14)) Instant.ofEpochSecond(c.getLong(14)) else null,
                )
            }
        }
        return out
    }

    companion object {
        /** Eine Aufnahme als Adresse, auch ohne geladene Bibliothek. */
        fun uriOf(kind: Kind, volume: String, id: Long): Uri = ContentUris.withAppendedId(
            if (kind == Kind.Video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume), id,
        )
    }
}
