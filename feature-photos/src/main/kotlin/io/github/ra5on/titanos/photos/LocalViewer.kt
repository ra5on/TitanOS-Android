package io.github.ra5on.titanos.photos

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ra5on.titanos.files.AnimatedImage
import io.github.ra5on.titanos.files.Decoded
import io.github.ra5on.titanos.files.DismissBox
import io.github.ra5on.titanos.files.ThumbStrip
import io.github.ra5on.titanos.files.VideoPlayer
import io.github.ra5on.titanos.files.VideoProblem
import io.github.ra5on.titanos.files.ZoomBox
import io.github.ra5on.titanos.files.ZoomImage
import io.github.ra5on.titanos.files.decodeFull
import io.github.ra5on.titanos.files.localSource
import io.github.ra5on.titanos.files.mayBeAnimated
import io.github.ra5on.titanos.files.needsFullDecode
import io.github.ra5on.titanos.ui.Format
import io.github.ra5on.titanos.ui.R as UiR
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.TopBar
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Fotoansicht der Seite „Fotos“ (Sicherung): dieselbe Ansicht wie in der Foto-App, ohne Favoriten. */
@Composable
fun LocalPhotoViewer(model: PhotosModel, tiles: List<Tile>, start: Int, onClose: () -> Unit, thumb: @Composable (Tile, Modifier) -> Unit) =
    MediaViewer(model::item, tiles, start, onClose, thumb, library = null)

/**
 * Fotoansicht der Aufnahmen am Handy (Entwurf 13, 1.08 erweitert): wischen
 * für das nächste bzw. vorige Foto, zwei Finger oder doppelt tippen zoomen,
 * nach unten ziehen schließt, unten die Leiste der Nachbarbilder. Oben Zeit,
 * Name, Größe und ob es schon auf dem NAS liegt; Teilen, Favorit, Infos,
 * „Ohne Ort teilen“, Diashow, Papierkorb. Videos spielt der eigene Player,
 * Bewegtbilder spielen mit „Live“, GIF/WebP/AVIF bewegen sich.
 */
@Composable
fun MediaViewer(
    itemOf: (Long) -> MediaItem?,
    tiles: List<Tile>,
    start: Int,
    onClose: () -> Unit,
    thumb: @Composable (Tile, Modifier) -> Unit,
    library: PhotoLibrary? = null,
    /** Im Papierkorb: statt Favorit/Löschen „Wiederherstellen“. */
    inTrash: Boolean = false,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = start.coerceIn(0, (tiles.size - 1).coerceAtLeast(0))) { tiles.size }
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(false) }
    LaunchedEffect(pager.currentPage) { zoomed = false }
    val current = tiles.getOrNull(pager.currentPage)
    val item = current?.let { itemOf(it.id) }
    val lib = current?.let { library?.lib(it.id) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) library?.refresh()
    }
    fun launch(sender: android.content.IntentSender?) {
        sender?.let { ask.launch(IntentSenderRequest.Builder(it).build()) }
    }
    // Ist die offene Aufnahme weg (gelöscht, in den Papierkorb), schließt die Ansicht ohne Bild.
    LaunchedEffect(tiles.isEmpty()) { if (tiles.isEmpty()) onClose() }
    // Diashow: alle 4 Sekunden weich weiter, ohne Bedienung; Tippen hält an.
    LaunchedEffect(slideshow) {
        if (!slideshow) return@LaunchedEffect
        chrome = false
        while (isActive && slideshow) {
            delay(4_000)
            val next = (pager.currentPage + 1) % tiles.size.coerceAtLeast(1)
            pager.animateScrollToPage(next, animationSpec = androidx.compose.animation.core.tween(700))
        }
    }
    // Während Diashow und Video bleibt der Bildschirm an.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(slideshow) {
        view.keepScreenOn = slideshow
        onDispose { view.keepScreenOn = false }
    }
    // Auf Schwarz helle Symbole in der Statusleiste (wie die Fotoansicht der Dateien).
    androidx.compose.runtime.DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)
            ?: (view.context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity
        val ctl = window?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val before = ctl?.isAppearanceLightStatusBars
        ctl?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) ctl.isAppearanceLightStatusBars = before }
    }
    val noLocation = stringResource(R.string.lib_share_failed)
    // Auf Schwarz immer die dunkle Darstellung (helle Schrift), wie die Fotoansicht der Dateien.
    io.github.ra5on.titanos.ui.theme.TitanTheme(dark = true) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        DismissBox(enabled = !zoomed && current?.kind != Kind.Video, onClose = onClose, modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, beyondViewportPageCount = 1, key = { tiles[it].id },
                // Weiches Einrasten mit etwas Schwung (1.08).
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                    pager, snapAnimationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 380f),
                ),
            ) { page ->
                val t = tiles[page]
                LocalPage(
                    itemOf, t, active = page == pager.currentPage,
                    onZoom = { if (page == pager.currentPage) zoomed = it },
                    onTap = { if (slideshow) slideshow = false else chrome = !chrome },
                    onVideoChrome = { if (page == pager.currentPage) chrome = it },
                    bottomSpace = if (tiles.size > 1) 76.dp else 0.dp,
                )
            }
        }
        AnimatedVisibility(chrome && current != null, enter = fadeIn(), exit = fadeOut()) {
            if (current == null) return@AnimatedVisibility
            Column(Modifier.background(Color.Black.copy(alpha = .45f)).statusBarsPadding()) {
                val zone = ZoneId.systemDefault()
                val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(current.taken.atZone(zone))
                val title = Format.shortDate(current.taken, stringResource(R.string.photos_today), stringResource(R.string.photos_yesterday)) + ", " + time
                val sub = listOfNotNull(
                    item?.media?.name,
                    item?.media?.size?.takeIf { it > 0 }?.let { Format.bytes(it) },
                    if (inTrash) null else stringResource(if (current.saved) R.string.photos_view_saved else R.string.photos_view_waiting),
                ).joinToString(" · ")
                TopBar(
                    title,
                    onBack = onClose,
                    backLabel = stringResource(UiR.string.ui_back),
                    flat = true,
                    actions = {
                        if (item != null) {
                            if (library != null && !inTrash) {
                                val fav = lib?.favorite == true
                                IconButton(
                                    if (fav) TitanIcons.heartFill else TitanIcons.heart,
                                    stringResource(if (fav) R.string.lib_unfavorite else R.string.lib_favorite),
                                    { launch(library.favoriteRequest(listOf(item.id), !fav)) },
                                    tint = if (fav) Color(0xFFFF6B81) else Color.White,
                                )
                            }
                            IconButton(TitanIcons.share, stringResource(R.string.photos_view_share), { shareItems(context, listOf(item)) }, tint = Color.White)
                            Box {
                                IconButton(TitanIcons.more, stringResource(R.string.lib_more), { menu = true }, tint = Color.White)
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.lib_info)) }, onClick = { menu = false; info = true })
                                    if (item.media.kind == Kind.Photo) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.lib_share_no_location)) }, onClick = {
                                            menu = false
                                            scope.launch {
                                                val uri = withContext(Dispatchers.IO) { withoutLocation(context, item) }
                                                if (uri == null) Toast.makeText(context, noLocation, Toast.LENGTH_SHORT).show() else shareUris(context, listOf(uri), "image/*")
                                            }
                                        })
                                    }
                                    if (tiles.size > 1) DropdownMenuItem(text = { Text(stringResource(R.string.lib_slideshow)) }, onClick = { menu = false; slideshow = true })
                                    if (library != null) {
                                        if (inTrash) {
                                            DropdownMenuItem(text = { Text(stringResource(R.string.lib_restore)) }, onClick = { menu = false; launch(library.trashRequest(listOf(item.id), false)) })
                                            DropdownMenuItem(text = { Text(stringResource(R.string.lib_delete_forever)) }, onClick = { menu = false; launch(library.deleteRequest(listOf(item.id))) })
                                        } else {
                                            DropdownMenuItem(text = { Text(stringResource(R.string.lib_trash)) }, onClick = { menu = false; launch(library.trashRequest(listOf(item.id), true)) })
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
                Text(sub, style = TitanType.small, color = Color.White.copy(alpha = .8f), modifier = Modifier.padding(start = 60.dp, end = 16.dp, bottom = 8.dp))
            }
        }
        if (tiles.size > 1) {
            AnimatedVisibility(chrome, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                ThumbStrip(
                    count = tiles.size,
                    current = pager.currentPage,
                    onPick = { i -> scope.launch { pager.animateScrollToPage(i) } },
                    label = { i -> Format.longDate(tiles[i].taken) },
                    modifier = Modifier.navigationBarsPadding(),
                ) { i, m -> thumb(tiles[i], m) }
            }
        }
        if (info && item != null) {
            InfoSheet(item, lib, onDismiss = { info = false })
        }
    }
    }
}

/**
 * Eine Aufnahme am Handy: sofort das Vorschaubild von Android in
 * Bildschirmgröße, dann das Original in voller Auflösung mit Kacheln beim
 * Zoomen (1.02, Inhaber: „ein geöffnetes Bild immer in Originalgröße“).
 * Formate ohne Kacheln (AVIF, RAW) liest ImageDecoder in doppelter
 * Bildschirmgröße, bewegte (GIF, WebP, AVIF) laufen als Animation. Videos
 * spielt der eigene Player (1.08). Bewegtbilder zeigen „Live“.
 */
@Composable
private fun LocalPage(
    itemOf: (Long) -> MediaItem?,
    t: Tile,
    active: Boolean,
    onZoom: (Boolean) -> Unit,
    onTap: () -> Unit,
    onVideoChrome: (Boolean) -> Unit,
    bottomSpace: androidx.compose.ui.unit.Dp,
) {
    val context = LocalContext.current
    val item = itemOf(t.id)
    // Nur die sichtbare Seite hat einen Player (je Player ein Decoder; zu viele scheitern am Gerät).
    if (t.kind == Kind.Video && item != null && !active) {
        val thumbBitmap by produceState<Bitmap?>(null, t.id) {
            value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.loadThumbnail(item.uri, Size(1080, 1080), null) }.getOrNull() }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            thumbBitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            Icon(TitanIcons.play, null, tint = Color.White, modifier = Modifier.size(56.dp))
        }
        return
    }
    if (t.kind == Kind.Video && item != null) {
        var problem by remember(t.id) { mutableStateOf<String?>(null) }
        val unsupportedText = stringResource(io.github.ra5on.titanos.files.R.string.video_unsupported)
        val failedText = io.github.ra5on.titanos.files.R.string.video_failed
        val res = context.resources
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (problem == null) {
                VideoPlayer(
                    key = "local:${item.id}:${item.media.size}",
                    source = localSource(item.uri),
                    active = active,
                    onError = { code, unsupported -> problem = if (unsupported) unsupportedText else res.getString(failedText, code) },
                    modifier = Modifier.fillMaxSize(),
                    onChrome = onVideoChrome,
                    bottomSpace = bottomSpace,
                )
            } else {
                VideoProblem(problem!!)
            }
        }
        return
    }
    var failed by remember(t.id) { mutableStateOf(false) }
    val conf = androidx.compose.ui.platform.LocalConfiguration.current
    val screen = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(conf.screenWidthDp, conf.screenHeightDp).dp.roundToPx() }.coerceIn(720, 2560)
    val bitmap by produceState<Bitmap?>(null, t.id, active) {
        if (value == null && (active || !failed)) {
            value = withContext(Dispatchers.IO) {
                runCatching { item?.let { context.contentResolver.loadThumbnail(it.uri, Size(screen, screen), null) } }.getOrNull()
            }
        }
    }
    val name = item?.media?.name.orEmpty()
    // Bewegte Bilder und Formate ohne Kacheln: ImageDecoder (nur die sichtbare Seite).
    val checkDecoded = mayBeAnimated(name) || needsFullDecode(name)
    var decodeDone by remember(t.id) { mutableStateOf(!checkDecoded) }
    val decoded by produceState<Decoded?>(null, t.id, active) {
        if (value == null && active && item != null && checkDecoded) {
            value = withContext(Dispatchers.IO) { decodeFull(context, item.uri, screen * 2, animated = mayBeAnimated(name)) }
                ?.takeIf { it is Decoded.Animated || needsFullDecode(name) }
            decodeDone = true
        }
    }
    // Das Original erst für die sichtbare Seite; Formate ohne Kacheln bleiben beim Vorschaubild oder [decoded].
    val tiled by produceState<io.github.ra5on.titanos.files.TiledSource?>(null, t.id, active, decodeDone, decoded) {
        if (value == null && active && !needsFullDecode(name) && decodeDone && decoded !is Decoded.Animated) {
            // Ohne Abbruch öffnen und, falls die Seite inzwischen weg ist, gleich wieder schließen (Datei und Decoder).
            val opened = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { item?.let { io.github.ra5on.titanos.files.TiledSource.open(context, it.uri) } }
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                opened?.close()
                return@produceState
            }
            value = opened
            if (value == null && bitmap == null) failed = true
        }
    }
    androidx.compose.runtime.DisposableEffect(tiled) { onDispose { tiled?.close() } }
    // Bewegtbild: das kurze Video, falls die Aufnahme eines hat (nur die sichtbare Seite).
    val motion by produceState<java.io.File?>(null, t.id, active) {
        if (value == null && active && item != null && MotionPhoto.candidate(name)) {
            value = withContext(Dispatchers.IO) { MotionPhoto.extract(context, item.uri, item.id, item.media.size) }
        }
    }
    var playing by remember(t.id) { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) playing = false }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val b = bitmap
        val source = tiled
        val d = decoded
        when {
            d is Decoded.Animated -> ZoomBox(onZoom, onTap, Modifier.fillMaxSize()) { AnimatedImage(d.drawable, Modifier.matchParentSize()) }
            source != null -> io.github.ra5on.titanos.files.TiledImage(source, b, onZoom, onTap, Modifier.fillMaxSize())
            d is Decoded.Still -> ZoomImage(d.bitmap.asImageBitmap(), null, onZoom, onTap, Modifier.fillMaxSize())
            b != null -> ZoomImage(b.asImageBitmap(), null, onZoom, onTap, Modifier.fillMaxSize())
            failed -> Column(Modifier.padding(24.dp)) { Text(stringResource(R.string.photos_view_failed), style = TitanType.body, color = Color.White) }
            else -> Text(stringResource(UiR.string.ui_loading), style = TitanType.body, color = Color.White)
        }
        val m = motion
        if (m != null && playing) {
            // Das Bewegtbild läuft einmal über dem Foto, ohne Ton; Tippen beendet es.
            VideoPlayer(
                key = "motion:${t.id}", source = localSource(android.net.Uri.fromFile(m)), active = true,
                onError = { _, _ -> playing = false }, modifier = Modifier.fillMaxSize().clickable { playing = false },
                loop = false, muted = true,
            )
            LaunchedEffect(m) { delay(MOTION_MAX_MS); playing = false }
        }
        if (m != null) {
            val live = stringResource(R.string.lib_live)
            Row(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 112.dp, end = 14.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = .55f))
                    .clickable { playing = !playing }.semantics { contentDescription = live }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(TitanIcons.live, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("LIVE", style = TitanType.small, color = Color.White)
            }
        }
    }
}

/** Ein Bewegtbild ist höchstens so lang; danach zeigt die Seite wieder das Foto. */
private const val MOTION_MAX_MS = 6_000L

/** Aufnahmen über das Teilen-Menü von Android. */
fun shareItems(context: android.content.Context, items: List<MediaItem>) {
    if (items.isEmpty()) return
    val type = when {
        items.all { it.media.kind == Kind.Photo } -> "image/*"
        items.all { it.media.kind == Kind.Video } -> "video/*"
        else -> "*/*"
    }
    shareUris(context, items.map { it.uri }, type)
}

fun shareUris(context: android.content.Context, uris: List<android.net.Uri>, type: String) {
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Eine Kopie ohne Ortsangaben zum Teilen (1.08): JPEG, PNG und WebP behalten
 * Bild und übrige Angaben, nur die GPS-Felder fallen weg; andere Formate
 * (HEIC, AVIF) werden als JPEG neu geschrieben. Liegt im Cache unter
 * `shared/` (FileProvider der Dateien), null bei einem Fehler.
 */
fun withoutLocation(context: android.content.Context, item: MediaItem): android.net.Uri? = runCatching {
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val ext = item.media.name.substringAfterLast('.', "").lowercase()
    val keep = ext in setOf("jpg", "jpeg", "png", "webp")
    val base = item.media.name.substringBeforeLast('.')
    val out = java.io.File(dir, if (keep) item.media.name else "$base.jpg")
    if (keep) {
        context.contentResolver.openInputStream(item.uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
        val exif = android.media.ExifInterface(out)
        for (tag in GPS_TAGS) exif.setAttribute(tag, null)
        exif.saveAttributes()
    } else {
        val bmp = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, item.uri)) { d, _, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bmp.recycle()
    }
    androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", out)
}.getOrNull()

private val GPS_TAGS = listOf(
    android.media.ExifInterface.TAG_GPS_LATITUDE, android.media.ExifInterface.TAG_GPS_LATITUDE_REF,
    android.media.ExifInterface.TAG_GPS_LONGITUDE, android.media.ExifInterface.TAG_GPS_LONGITUDE_REF,
    android.media.ExifInterface.TAG_GPS_ALTITUDE, android.media.ExifInterface.TAG_GPS_ALTITUDE_REF,
    android.media.ExifInterface.TAG_GPS_TIMESTAMP, android.media.ExifInterface.TAG_GPS_DATESTAMP,
    android.media.ExifInterface.TAG_GPS_PROCESSING_METHOD, android.media.ExifInterface.TAG_GPS_AREA_INFORMATION,
    android.media.ExifInterface.TAG_GPS_SPEED, android.media.ExifInterface.TAG_GPS_SPEED_REF,
    android.media.ExifInterface.TAG_GPS_IMG_DIRECTION, android.media.ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
    android.media.ExifInterface.TAG_GPS_DEST_LATITUDE, android.media.ExifInterface.TAG_GPS_DEST_LONGITUDE,
)
