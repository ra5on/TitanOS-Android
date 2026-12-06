package io.github.ra5on.titanos.photos

import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Bewegtbilder (Motion Photos, 1.08): Ein JPEG/HEIC trägt am Ende ein kurzes
 * MP4. Wo es beginnt, steht im XMP am Anfang der Datei: alt
 * `GCamera:MicroVideoOffset` (Abstand vom Ende), neu der Container-Eintrag
 * `Item:Semantic="MotionPhoto"` mit `Item:Length`. Zum Abspielen wird das
 * Video in den Cache kopiert.
 */
object MotionPhoto {
    private const val XMP_BYTES = 256 * 1024
    private const val CACHE = "motion"
    private const val KEEP = 12

    /** Abstand des Videos vom Ende der Datei laut XMP, sonst null (ohne Android, für Tests). */
    fun videoLengthFromXmp(xmp: String): Long? {
        Regex("""MicroVideoOffset\s*=\s*"(\d+)"""").find(xmp)?.let { return it.groupValues[1].toLongOrNull()?.takeIf { v -> v > 0 } }
        Regex("""<GCamera:MicroVideoOffset>(\d+)<""").find(xmp)?.let { return it.groupValues[1].toLongOrNull()?.takeIf { v -> v > 0 } }
        // Container: der Eintrag mit Semantic="MotionPhoto" und seine Länge (Reihenfolge der Attribute beliebig).
        for (m in Regex("""<Container:Item\b[^>]*>""").findAll(xmp)) {
            val tag = m.value
            if (!tag.contains("MotionPhoto")) continue
            Regex("""Item:Length\s*=\s*"(\d+)"""").find(tag)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
        }
        return null
    }

    /** Ob [head] (8 Bytes ab dem Videobeginn) ein MP4 ist: Bytes 4–7 „ftyp“. */
    fun looksLikeMp4(head: ByteArray): Boolean =
        head.size >= 8 && head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()

    /** Ob die Aufnahme ein Bewegtbild sein kann (nach Name und Art). */
    fun candidate(name: String): Boolean = name.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".heic") || it.endsWith(".heif") }

    /**
     * Das Video eines Bewegtbilds als Datei im Cache, sonst null. [size]: Größe
     * der Aufnahme in Bytes.
     */
    fun extract(context: Context, uri: Uri, id: Long, size: Long): File? = runCatching {
        if (size <= 0) return null
        val dir = File(context.cacheDir, CACHE).apply { mkdirs() }
        val out = File(dir, "$id-$size.mp4")
        if (out.exists() && out.length() > 0) return out
        val xmp = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(XMP_BYTES)
            var n = 0
            while (n < buf.size) {
                val r = input.read(buf, n, buf.size - n)
                if (r < 0) break
                n += r
            }
            String(buf, 0, n, Charsets.ISO_8859_1)
        } ?: return null
        val length = videoLengthFromXmp(xmp) ?: return null
        if (length >= size) return null
        val start = size - length
        context.contentResolver.openInputStream(uri)?.use { input ->
            var skip = start
            while (skip > 0) {
                val s = input.skip(skip)
                if (s <= 0) return null
                skip -= s
            }
            val head = ByteArray(8)
            if (input.read(head) != 8 || !looksLikeMp4(head)) return null
            val tmp = File(dir, "$id.tmp")
            tmp.outputStream().use { o ->
                o.write(head)
                input.copyTo(o)
            }
            tmp.renameTo(out)
        }
        // Nicht endlos sammeln.
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
        out.takeIf { it.exists() && it.length() > 0 }
    }.getOrNull()
}
