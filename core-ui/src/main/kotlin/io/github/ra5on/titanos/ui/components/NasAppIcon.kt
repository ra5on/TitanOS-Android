package io.github.ra5on.titanos.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.caverock.androidsvg.SVG
import io.github.ra5on.titanos.ui.theme.Titan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val EDGE = 160
private data class IconCacheKey(val scope: Any, val path: String, val dark: Boolean)
private val icons = LruCache<IconCacheKey, ImageBitmap>(64)

/** Kein Netz und kein XML aus dem WebView ausführen: SVGs werden in ein kleines Bitmap gezeichnet. */
@Composable
fun NasAppIcon(
    path: String,
    sourceKey: Any,
    fetch: suspend (String) -> ByteArray?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    if (path.isBlank()) {
        fallback()
        return
    }
    val dark = Titan.colors.dark
    key(sourceKey, path, dark) {
        val cacheKey = IconCacheKey(sourceKey, path, dark)
        val image by produceState<ImageBitmap?>(icons.get(cacheKey)) {
            if (value == null) {
                try {
                    val bytes = fetch(path)
                    val bitmap = bytes?.let { withContext(Dispatchers.Default) { rasterIcon(it, dark)?.asImageBitmap() } }
                    if (bitmap != null) {
                        icons.put(cacheKey, bitmap)
                        value = bitmap
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Ein fehlerhaftes Bild ersetzt die Kachel nicht.
                }
            }
        }
        val bitmap = image
        if (bitmap == null) fallback()
        else Image(bitmap, contentDescription = null, modifier = modifier.clip(RoundedCornerShape(percent = 23)), contentScale = ContentScale.Fit)
    }
}

private val SVG_PREFIX = Regex("""(?is)^\s*(?:<\?xml[^>]*>\s*|<!--.*?-->\s*)*<svg(?:\s|>)""")
private val SVG_UNSUPPORTED = Regex("""(?is)<\s*(?:!doctype\b|!entity\b|(?:[\w.-]+:)?(?:script|image|use|foreignobject)\b)""")

internal fun rasterIcon(source: ByteArray, dark: Boolean = true): Bitmap? {
    if (source.isEmpty() || source.size > 512 * 1024) return null
    val bytes = embeddedPng(source) ?: source
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            if (maxOf(bounds.outWidth, bounds.outHeight) > 8192) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > EDGE * 2) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val scale = EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)
            val sized = if (scale >= 1f) bitmap
            else Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1), true).also { if (it !== bitmap) bitmap.recycle() }
            if (dark) onPlateIfDark(sized) else onPlateIfLight(sized)
        } else {
            val text = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            if (!SVG_PREFIX.containsMatchIn(text) || SVG_UNSUPPORTED.containsMatchIn(text) ||
                text.count { it == '<' } > 1500) return null
            val svg = SVG.getFromString(text)
            // Ohne viewBox zeichnet AndroidSVG in Originalgröße oben links (z. B. Ollama: winzig in der Ecke).
            if (svg.documentViewBox == null) {
                val w = svg.documentWidth
                val h = svg.documentHeight
                if (w > 0f && h > 0f) svg.setDocumentViewBox(0f, 0f, w, h)
            }
            // Feste width/height würden sonst die Zeichenfläche auf ihre Pixel begrenzen.
            if (svg.documentViewBox != null) {
                svg.setDocumentWidth("100%")
                svg.setDocumentHeight("100%")
            }
            val bitmap = Bitmap.createBitmap(EDGE, EDGE, Bitmap.Config.ARGB_8888)
            svg.renderToCanvas(Canvas(bitmap), RectF(0f, 0f, EDGE.toFloat(), EDGE.toFloat()))
            if (dark) onPlateIfDark(bitmap) else onPlateIfLight(bitmap)
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Schwarze Symbole auf durchsichtigem Grund (Ollama, GitHub …) verschwinden im
 * dunklen Startbildschirm. Sie bekommen eine helle, abgerundete Fläche wie die
 * eigenen Kacheln; farbige oder flächige Symbole bleiben, wie sie sind.
 */
internal fun onPlateIfDark(src: Bitmap): Bitmap = onPlate(src, darkPlate = false)

/** Helle weiße Symbole auf durchsichtigem Grund bekommen im hellen Modus eine dunkle Fläche. */
internal fun onPlateIfLight(src: Bitmap): Bitmap = onPlate(src, darkPlate = true)

private fun onPlate(src: Bitmap, darkPlate: Boolean): Bitmap {
    val w = src.width
    val h = src.height
    val px = IntArray(w * h)
    src.getPixels(px, 0, w, 0, 0, w, h)
    var clear = 0
    var solid = 0
    var light = 0.0
    for (c in px) {
        val a = c ushr 24
        if (a < 32) { clear++; continue }
        if (a < 128) continue
        solid++
        light += (0.2126 * ((c shr 16) and 255) + 0.7152 * ((c shr 8) and 255) + 0.0722 * (c and 255)) / 255.0
    }
    if (solid == 0 || clear < px.size / 4) return src
    val avg = light / solid
    if (!darkPlate && avg > 0.28) return src
    if (darkPlate && avg < 0.84) return src
    val edge = maxOf(w, h, EDGE)
    val out = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val (top, bottom) = if (darkPlate) 0xFF2B3542.toInt() to 0xFF1A222C.toInt() else 0xFFF1F3F6.toInt() to 0xFFD5DAE1.toInt()
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.LinearGradient(0f, 0f, 0f, edge.toFloat(), top, bottom, android.graphics.Shader.TileMode.CLAMP)
    }
    val r = edge * 0.22f
    canvas.drawRoundRect(RectF(0f, 0f, edge.toFloat(), edge.toFloat()), r, r, paint)
    val inner = edge * 0.64f
    val s = inner / maxOf(w, h)
    val dw = w * s
    val dh = h * s
    canvas.drawBitmap(src, null, RectF((edge - dw) / 2, (edge - dh) / 2, (edge + dw) / 2, (edge + dh) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    if (src !== out) src.recycle()
    return out
}

/** PNG-compressed favicon.ico entries are common in installed web apps. */
private fun embeddedPng(raw: ByteArray): ByteArray? {
    if (raw.size < 22 || raw[0] != 0.toByte() || raw[1] != 0.toByte() ||
        raw[2] != 1.toByte() || raw[3] != 0.toByte()) return null
    fun u(i: Int) = raw[i].toInt() and 255
    fun le(i: Int): Long = (0..3).sumOf { j -> u(i + j).toLong() shl (8 * j) }
    val count = u(4) + (u(5) shl 8)
    if (count !in 1..64 || 6 + 16 * count > raw.size) return null
    var best = 0
    var from = 0
    var until = 0
    for (i in 0 until count) {
        val at = 6 + 16 * i
        val length = le(at + 8)
        val offset = le(at + 12)
        val end = offset + length
        if (length < 8 || offset < 6 + 16 * count || end > raw.size) continue
        val start = offset.toInt()
        if (u(start) != 0x89 || raw[start + 1] != 'P'.code.toByte() ||
            raw[start + 2] != 'N'.code.toByte() || raw[start + 3] != 'G'.code.toByte()) continue
        val width = u(at).let { if (it == 0) 256 else it }
        if (width > best) {
            best = width
            from = start
            until = end.toInt()
        }
    }
    return if (best == 0) null else raw.copyOfRange(from, until)
}
