package io.github.ra5on.titanos.pim.sync

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient

/**
 * Kontakte bzw. Kalender des Handys im Test (Robolectric hat keine): je
 * erstem Pfadteil eine SQLite-Tabelle, Spalten entstehen beim ersten
 * Gebrauch. `dirty` und `deleted` sind wie bei Android ab Werk 0. Nur
 * Beispieldaten, nie echte.
 */
class FakeSyncProvider : ContentProvider() {
    private lateinit var db: SQLiteDatabase

    override fun onCreate(): Boolean {
        db = SQLiteDatabase.create(null)
        return true
    }

    private val keywords = setOf("AND", "OR", "NOT", "IN", "IS", "NULL", "LIKE")

    private fun table(uri: Uri) = uri.pathSegments[0].replace('-', '_')

    private fun ensure(table: String, cols: Collection<String>) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `$table` (_id INTEGER PRIMARY KEY AUTOINCREMENT)")
        val have = HashSet<String>()
        db.rawQuery("PRAGMA table_info(`$table`)", null).use { c -> while (c.moveToNext()) have += c.getString(1).lowercase() }
        for (col in cols.toSet()) {
            if (col.lowercase() in have) continue
            val lower = col.lowercase()
            // Kennungen wie bei Android als Zahl (Vergleich mit „?“-Text), Zustände ab Werk 0.
            val def = when {
                lower in setOf("dirty", "deleted") -> " INTEGER DEFAULT 0"
                lower.endsWith("_id") && !lower.endsWith("sync_id") -> " INTEGER"
                else -> ""
            }
            db.execSQL("ALTER TABLE `$table` ADD COLUMN `$col`$def")
            have += col.lowercase()
        }
    }

    private fun columnsIn(selection: String?) =
        Regex("[A-Za-z_][A-Za-z0-9_]*").findAll(selection.orEmpty()).map { it.value }.filter { it.uppercase() !in keywords }.toList()

    private fun where(uri: Uri, selection: String?, args: Array<out String>?): Pair<String?, Array<String>?> {
        val id = uri.pathSegments.getOrNull(1)?.toLongOrNull() ?: return selection to args?.map { it }?.toTypedArray()
        val sel = if (selection.isNullOrBlank()) "_id=?" else "($selection) AND _id=?"
        return sel to ((args?.toList() ?: emptyList()) + id.toString()).toTypedArray()
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val t = table(uri)
        ensure(t, projection.orEmpty().toList() + columnsIn(selection))
        val (sel, args) = where(uri, selection, selectionArgs)
        return db.query(t, projection?.map { it }?.toTypedArray(), sel, args, null, null, sortOrder)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val t = table(uri)
        val v = values ?: ContentValues()
        ensure(t, v.keySet())
        // Wie Android: je Konto ein Stand (SyncStateContract).
        if (t == "syncstate") db.delete(t, "account_name=? AND account_type=?", arrayOf(v.getAsString("account_name"), v.getAsString("account_type")))
        val id = db.insert(t, null, v)
        return ContentUris.withAppendedId(uri.buildUpon().clearQuery().build(), id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val t = table(uri)
        ensure(t, values?.keySet().orEmpty() + columnsIn(selection))
        val (sel, args) = where(uri, selection, selectionArgs)
        return db.update(t, values, sel, args)
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val t = table(uri)
        ensure(t, columnsIn(selection))
        val (sel, args) = where(uri, selection, selectionArgs)
        return db.delete(t, sel, args)
    }

    override fun getType(uri: Uri): String? = null

    /** Alle Zeilen einer Tabelle (für Prüfungen im Test). */
    fun rows(table: String, selection: String? = null, vararg args: String): List<Map<String, String?>> {
        ensure(table, columnsIn(selection))
        return db.query(table, null, selection, args.toList().toTypedArray().takeIf { it.isNotEmpty() }, null, null, "_id").use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).associate { c.getColumnName(it) to if (c.getType(it) == Cursor.FIELD_TYPE_BLOB) "<blob>" else c.getString(it) }) }
        }
    }
}

/**
 * Die Abgleich-Routen des NAS (`/api/v1/app/pim/…`) mit Speicher: Einträge
 * mit ETag, „Nur neu“ (If-None-Match) und „nur diesen Stand“ (If-Match).
 * [loseNextPutAnswer]: der nächste PUT wird gespeichert, die Antwort geht
 * aber verloren (500), wie bei einem Abbruch der Verbindung.
 */
class FakePimNas(private val kind: String, private val collection: String, private val readOnly: Boolean = false) : AutoCloseable {
    val server = MockWebServer()
    val objects = linkedMapOf<String, Pair<String, String>>() // Name → (ETag, Daten)
    var loseNextPutAnswer = false
    val puts = mutableListOf<String>()
    private var gen = 0

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = synchronized(this@FakePimNas) { answer(request) }
        }
        server.start()
    }

    val connection: NasConnection get() = NasConnection(listOf(Endpoint(server.url("/"), OkHttpClient())), null)

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun answer(r: RecordedRequest): MockResponse {
        val base = "/api/v1/app/pim/$kind"
        val path = r.url.encodedPath
        return when {
            r.method == "GET" && path == base -> json(200, """{"collections":[{"id":"$collection","name":"Test","readOnly":$readOnly}]}""")
            r.method == "GET" && path == "$base/$collection/changes" -> {
                val list = objects.entries.joinToString(",") { (n, v) -> """{"name":"$n","etag":"${v.first}"}""" }
                json(200, """{"token":"t$gen","truncated":false,"changes":[$list]}""")
            }
            r.method == "POST" && path == "$base/$collection/objects" -> {
                val names = Json.parseToJsonElement(r.body!!.utf8()).jsonObject["names"]!!.jsonArray.map { it.jsonPrimitive.content }
                val found = names.mapNotNull { n -> objects[n]?.let { (e, d) -> """{"name":"$n","etag":"$e","data":${kotlinx.serialization.json.JsonPrimitive(d)}}""" } }
                json(200, """{"objects":[${found.joinToString(",")}],"missing":[]}""")
            }
            r.method == "PUT" && path.startsWith("$base/$collection/objects/") -> {
                val name = path.substringAfterLast('/')
                puts += name
                val have = objects[name]
                if (r.headers["If-None-Match"] == "*" && have != null) return json(412, """{"error":{"code":"pim_conflict","message":"x"}}""")
                val match = r.headers["If-Match"]?.trim('"')
                if (match != null && have?.first != match) return json(412, """{"error":{"code":"pim_conflict","message":"x"}}""")
                gen++
                objects[name] = "e$gen" to r.body!!.utf8()
                if (loseNextPutAnswer) {
                    loseNextPutAnswer = false
                    return json(500, """{"error":{"code":"internal","message":"lost"}}""")
                }
                json(if (have == null) 201 else 200, """{"etag":"e$gen","created":${have == null}}""")
            }
            r.method == "DELETE" -> {
                objects.remove(path.substringAfterLast('/'))
                json(200, "{}")
            }
            else -> json(404, """{"error":{"code":"not_found","message":"no"}}""")
        }
    }

    override fun close() = server.close()
}

