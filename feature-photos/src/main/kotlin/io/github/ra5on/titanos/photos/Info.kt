package io.github.ra5on.titanos.photos

import android.content.Intent
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.components.Sheet
import io.github.ra5on.titanos.ui.components.TitanButton
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Was die Infos einer Aufnahme zeigen (aus MediaStore und EXIF). */
data class PhotoFacts(
    val width: Int = 0,
    val height: Int = 0,
    val camera: String? = null,
    val lens: String? = null,
    val aperture: String? = null,
    val exposure: String? = null,
    val iso: String? = null,
    val focal: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
)

/** „1/120 s“ bzw. „2 s“ aus der Belichtungszeit in Sekunden. */
fun exposureText(seconds: Double?): String? = when {
    seconds == null || seconds <= 0 -> null
    seconds >= 1 -> "%.0f s".format(seconds)
    else -> "1/%d s".format(Math.round(1 / seconds))
}

/** Megapixel mit einer Stelle, z. B. „12,2 MP“ (je Sprache). */
fun megapixels(width: Int, height: Int): String? =
    if (width <= 0 || height <= 0) null else "%.1f MP".format(width * height / 1_000_000.0)

private fun readFacts(context: android.content.Context, item: MediaItem, lib: LibItem?): PhotoFacts {
    val base = PhotoFacts(lib?.width ?: 0, lib?.height ?: 0)
    if (item.media.kind != Kind.Photo) return base
    return runCatching {
        MediaScanner(context).open(item).use { input ->
            val e = ExifInterface(input)
            val camera = listOfNotNull(e.getAttribute(ExifInterface.TAG_MAKE)?.trim(), e.getAttribute(ExifInterface.TAG_MODEL)?.trim())
                .filter { it.isNotEmpty() }.distinct()
                .let { parts -> if (parts.size == 2 && parts[1].startsWith(parts[0], ignoreCase = true)) listOf(parts[1]) else parts }
                .joinToString(" ").ifEmpty { null }
            val latLon = FloatArray(2)
            val hasLoc = e.getLatLong(latLon)
            base.copy(
                width = base.width.takeIf { it > 0 } ?: e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0),
                height = base.height.takeIf { it > 0 } ?: e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0),
                camera = camera,
                lens = e.getAttribute("LensModel")?.trim()?.ifEmpty { null },
                aperture = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0 }?.let { "f/%.1f".format(it) },
                exposure = exposureText(e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)),
                iso = @Suppress("DEPRECATION") e.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0).takeIf { it > 0 }?.let { "ISO $it" },
                focal = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "%.0f mm".format(it) },
                lat = if (hasLoc) latLon[0].toDouble() else null,
                lon = if (hasLoc) latLon[1].toDouble() else null,
            )
        }
    }.getOrDefault(base)
}

/**
 * Infos einer Aufnahme (1.08): Datum, Name, Ordner, Größe, Auflösung,
 * Kamera und Belichtung; der Ort als Koordinaten. Eine Karte zeigt die App
 * nicht (sie spricht nur mit dem NAS); „In Karten öffnen“ gibt ihn an die
 * Karten-App des Handys, nur auf Tippen.
 */
@Composable
fun BoxScope.InfoSheet(item: MediaItem, lib: LibItem?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val c = Titan.colors
    val facts by produceState(PhotoFacts(lib?.width ?: 0, lib?.height ?: 0), item.id) {
        value = withContext(Dispatchers.IO) { readFacts(context, item, lib) }
    }
    Sheet(onDismiss = onDismiss) {
        Text(stringResource(R.string.lib_info), style = TitanType.title, color = c.text, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
        val zone = ZoneId.systemDefault()
        val m = item.media
        @Composable
        fun line(label: Int, value: String?) {
            if (value.isNullOrBlank()) return
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
                Text(stringResource(label), style = TitanType.small, color = c.muted)
                Text(value, style = TitanType.body, color = c.text)
            }
        }
        line(R.string.lib_info_date, DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.SHORT).format(m.taken.atZone(zone)))
        line(R.string.lib_info_name, m.name)
        line(R.string.lib_info_folder, m.folder.trimEnd('/').ifEmpty { null })
        line(
            R.string.lib_info_size,
            listOfNotNull(
                m.size.takeIf { it > 0 }?.let { Format.bytes(it) },
                if (facts.width > 0 && facts.height > 0) "${facts.width} × ${facts.height}" else null,
                megapixels(facts.width, facts.height).takeIf { m.kind == Kind.Photo },
            ).joinToString(" · "),
        )
        line(R.string.lib_info_camera, listOfNotNull(facts.camera, facts.lens).joinToString(" · ").ifEmpty { null })
        line(R.string.lib_info_exposure, listOfNotNull(facts.aperture, facts.exposure, facts.iso, facts.focal).joinToString(" · ").ifEmpty { null })
        val lat = facts.lat
        val lon = facts.lon
        if (lat != null && lon != null) {
            line(R.string.lib_info_place, "%.5f, %.5f".format(java.util.Locale.ROOT, lat, lon))
            TitanButton(
                stringResource(R.string.lib_info_map),
                {
                    val geo = Uri.parse("geo:%.6f,%.6f?q=%.6f,%.6f".format(java.util.Locale.ROOT, lat, lon, lat, lon))
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = TitanIcons.globe,
            )
        } else if (m.kind == Kind.Photo && !MediaAccess.location(context)) {
            Text(stringResource(R.string.lib_info_no_location_access), style = TitanType.small, color = c.muted, modifier = Modifier.padding(4.dp))
        }
    }
}
