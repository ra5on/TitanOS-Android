package io.github.ra5on.titanos.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Bilder, die die Kacheln von [TiledSource] nicht lesen (1.08): AVIF, RAW
 * (DNG), animierte GIF/WebP/AVIF. ImageDecoder liest alles, was Android kann;
 * Standbilder höchstens [maxEdge] Pixel an der langen Kante.
 */
sealed class Decoded {
    class Still(val bitmap: Bitmap) : Decoded()
    class Animated(val drawable: AnimatedImageDrawable) : Decoded()
}

/** Endungen, die bewegt sein können; die lesen wir zuerst als Animation. */
private val MAYBE_ANIMATED = setOf("gif", "webp", "avif", "heic", "heif")

/** Endungen ohne Kacheln (BitmapRegionDecoder kann sie nicht). */
private val NOT_TILED = setOf("gif", "avif", "dng", "raw", "arw", "cr2", "cr3", "nef", "orf", "rw2", "raf", "pef", "srw", "bmp", "ico", "wbmp")

fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

fun mayBeAnimated(name: String): Boolean = extensionOf(name) in MAYBE_ANIMATED

fun needsFullDecode(name: String): Boolean = extensionOf(name) in NOT_TILED

/**
 * Liest [uri] mit ImageDecoder. [animated]: eine Animation als Drawable
 * zurückgeben (sonst das erste Bild). Null, wenn Android das Format nicht kann.
 */
fun decodeFull(context: Context, uri: Uri, maxEdge: Int, animated: Boolean): Decoded? = runCatching {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    if (animated) {
        val d = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
            val edge = maxOf(info.size.width, info.size.height)
            if (edge > maxEdge) {
                val f = maxEdge.toFloat() / edge
                decoder.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
            }
        }
        when (d) {
            is AnimatedImageDrawable -> Decoded.Animated(d)
            is BitmapDrawable -> Decoded.Still(d.bitmap)
            else -> null
        }
    } else {
        Decoded.Still(
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val edge = maxOf(info.size.width, info.size.height)
                if (edge > maxEdge) {
                    val f = maxEdge.toFloat() / edge
                    decoder.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            },
        )
    }
}.getOrNull()

/** Eine Animation (GIF, WebP, AVIF) spielt in Schleife, solange sie zu sehen ist. */
@Composable
fun AnimatedImage(drawable: AnimatedImageDrawable, modifier: Modifier = Modifier) {
    DisposableEffect(drawable) {
        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        drawable.start()
        onDispose { drawable.stop() }
    }
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageDrawable(drawable) } },
        update = { if (it.drawable !== drawable) it.setImageDrawable(drawable) },
        modifier = modifier,
    )
}
