package io.github.ra5on.titanos.files

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.util.Rational
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.delay

/** Geschwindigkeiten des Players (1.08). */
val VIDEO_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** „1:05“ bzw. „1:02:05“. */
fun videoTime(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/**
 * Wo ein Video zuletzt stand (1.08): weiter an derselben Stelle, wenn man es
 * wieder öffnet. Nicht gemerkt werden die ersten und letzten 5 Sekunden.
 */
object VideoPositions {
    private const val PREFS = "video-positions"
    private const val MAX = 200

    fun get(context: Context, key: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(key, 0L)

    fun put(context: Context, key: String, position: Long, duration: Long) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val keep = position > 5_000 && (duration <= 0 || position < duration - 5_000)
        val e = p.edit()
        if (keep) e.putLong(key, position) else e.remove(key)
        // Nicht endlos wachsen: bei zu vielen Einträgen alles vergessen.
        if (p.all.size > MAX) e.clear().apply { if (keep) putLong(key, position) }
        e.apply()
    }

    /** Ob die Stelle weiter gilt (Start/Ende ausgenommen). */
    fun resumable(position: Long, duration: Long): Boolean = position > 5_000 && (duration <= 0 || position < duration - 5_000)
}

/** Woran ein Video scheiterte: Format oder Codec kann das Handy nicht, sonst Netz/Datei. */
fun unsupported(code: Int): Boolean = code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
    code == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
    code == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
    code == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
    code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED

private fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Videoplayer der App (1.08): eigene Bedienung im Stil der App statt der
 * fremden Video-App. Tippen zeigt/verbirgt die Bedienung, doppelt tippen
 * links/rechts springt 10 Sekunden, senkrecht wischen links ändert die
 * Helligkeit, rechts die Lautstärke. Geschwindigkeit, Tonspur, Untertitel,
 * Bild-im-Bild; weiter an der letzten Stelle. Scheitert der Hardware-Decoder,
 * noch einmal mit Software-Decodern; kann das Handy das Format gar nicht,
 * meldet [onError] das mit `unsupported = true`.
 *
 * [source] baut die Quelle (Datei am Handy oder am NAS), [key] merkt die Stelle.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    key: String,
    source: (Context) -> MediaSource,
    active: Boolean,
    onError: (code: String, unsupported: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    autoplay: Boolean = true,
    /** Ob die Bedienung zu sehen ist (die Seite blendet ihre eigene Leiste mit ein/aus). */
    onChrome: (Boolean) -> Unit = {},
    loop: Boolean = false,
    muted: Boolean = false,
    /** Platz unter der Bedienung (z. B. für die Leiste der Nachbarbilder). */
    bottomSpace: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    var software by remember(key) { mutableStateOf(false) }
    val player = remember(key, software) {
        val renderers = androidx.media3.exoplayer.DefaultRenderersFactory(context).setEnableDecoderFallback(true)
            .apply {
                if (software) {
                    setMediaCodecSelector { mime, secure, tunneling ->
                        androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(mime, secure, tunneling).sortedBy { if (it.softwareOnly) 0 else 1 }
                    }
                }
            }
        ExoPlayer.Builder(context, renderers)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                setMediaSource(source(context))
                repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = if (muted) 0f else 1f
                val from = VideoPositions.get(context, key)
                if (from > 0 && !loop) seekTo(from)
                prepare()
            }
    }
    var playing by remember(player) { mutableStateOf(false) }
    var buffering by remember(player) { mutableStateOf(true) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var speed by remember(player) { mutableFloatStateOf(1f) }
    var chrome by remember { mutableStateOf(true) }
    var interaction by remember { mutableLongStateOf(0L) }
    var hint by remember { mutableStateOf<String?>(null) }
    var tracks by remember(player) { mutableStateOf(androidx.media3.common.Tracks.EMPTY) }
    val errorCb by rememberUpdatedState(onError)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0)
                if (state == Player.STATE_ENDED) { VideoPositions.put(context, key, 0, duration); chrome = true }
            }
            override fun onTracksChanged(t: androidx.media3.common.Tracks) { tracks = t }
            override fun onPlayerError(error: PlaybackException) {
                if (!software && (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)) {
                    software = true
                } else {
                    errorCb(error.errorCodeName, unsupported(error.errorCode))
                }
            }
        }
        player.addListener(listener)
        onDispose {
            VideoPositions.put(context, key, player.currentPosition, player.duration)
            player.removeListener(listener)
            player.release()
        }
    }
    // Nur die sichtbare Seite spielt; beim Wegwischen hält sie an und merkt die Stelle.
    LaunchedEffect(active, player) {
        if (!active) {
            player.pause()
            VideoPositions.put(context, key, player.currentPosition, player.duration)
        } else if (autoplay) {
            player.play()
        }
    }
    // Stand der Zeit, solange die Seite sichtbar ist.
    LaunchedEffect(player, active) {
        while (active) {
            position = player.currentPosition
            if (player.duration > 0) duration = player.duration
            delay(250)
        }
    }
    // Die Bedienung verschwindet nach 3 Sekunden Wiedergabe ohne Berührung.
    LaunchedEffect(chrome, playing, interaction) {
        if (chrome && playing) {
            delay(3_000)
            chrome = false
        }
    }
    LaunchedEffect(chrome) { onChrome(chrome) }
    LaunchedEffect(hint) { if (hint != null) { delay(700); hint = null } }
    val activity = remember(context) { context.activity() }
    // Home oder Bildschirm aus: anhalten und Stelle merken. Nicht bei ON_PAUSE, sonst stünde Bild im Bild still.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        player.pause()
        VideoPositions.put(context, key, player.currentPosition, player.duration)
    }
    // Die Helligkeit aus dem Wischen gilt nur im Player; danach wieder die des Systems.
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        }
    }
    // Während der Wiedergabe bleibt der Bildschirm an.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val brightnessLabel = stringResource(R.string.video_brightness)
    val volumeLabel = stringResource(R.string.video_volume)
    val back10 = stringResource(R.string.video_back10)
    val fwd10 = stringResource(R.string.video_fwd10)

    Box(modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            update = { if (it.player !== player) it.player = player },
            modifier = Modifier.fillMaxSize(),
        )
        // Gesten: tippen, doppelt tippen links/rechts, senkrecht wischen.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = { chrome = !chrome; interaction++ },
                        onDoubleTap = { o ->
                            if (o.x < size.width / 2f) { player.seekBack(); hint = back10 } else { player.seekForward(); hint = fwd10 }
                            interaction++
                        },
                    )
                }
                .pointerInput(player) {
                    var left = false
                    var start = 0f
                    detectVerticalDragGestures(
                        onDragStart = { o ->
                            left = o.x < size.width / 2f
                            start = if (left) {
                                activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f
                            } else {
                                audio?.let { it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(AudioManager.STREAM_MUSIC) } ?: 0.5f
                            }
                        },
                    ) { change, dy ->
                        change.consume()
                        start = (start - dy / (size.height * 0.8f)).coerceIn(0f, 1f)
                        if (left) {
                            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = start.coerceAtLeast(0.01f) } }
                            hint = "$brightnessLabel ${(start * 100).toInt()} %"
                        } else if (audio != null) {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (start * max).toInt(), 0)
                            hint = "$volumeLabel ${(start * 100).toInt()} %"
                        }
                    }
                },
        )
        hint?.let {
            Text(
                it, style = TitanType.body, color = Color.White,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = .6f)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (buffering && hint == null) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center).size(42.dp), color = Color.White, strokeWidth = 3.dp)
        }
        AnimatedVisibility(chrome, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundButton(TitanIcons.back10, back10, 48.dp) { player.seekBack(); interaction++ }
                RoundButton(
                    if (playing) TitanIcons.pause else TitanIcons.play,
                    stringResource(if (playing) R.string.video_pause else R.string.video_play), 64.dp,
                ) {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    if (playing) player.pause() else player.play()
                    interaction++
                }
                RoundButton(TitanIcons.fwd10, fwd10, 48.dp) { player.seekForward(); interaction++ }
            }
        }
        AnimatedVisibility(chrome, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier.fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .7f))))
                    .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 8.dp + bottomSpace),
            ) {
                var dragging by remember { mutableStateOf<Float?>(null) }
                val total = duration.coerceAtLeast(1L)
                val shown = dragging ?: (position.toFloat() / total).coerceIn(0f, 1f)
                val timeText = "${videoTime(dragging?.let { (it * total).toLong() } ?: position)} / ${videoTime(duration)}"
                Slider(
                    shown,
                    onValueChange = { dragging = it; interaction++ },
                    onValueChangeFinished = { dragging?.let { player.seekTo((it * total).toLong()) }; dragging = null },
                    modifier = Modifier.fillMaxWidth().semantics { stateDescription = timeText },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = .3f)),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeText, style = TitanType.small, color = Color.White, modifier = Modifier.weight(1f))
                    // Geschwindigkeit: jedes Tippen die nächste Stufe.
                    val speedLabel = stringResource(R.string.video_speed)
                    Text(
                        (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')) + "×",
                        style = TitanType.body, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable {
                            speed = VIDEO_SPEEDS[(VIDEO_SPEEDS.indexOf(speed) + 1) % VIDEO_SPEEDS.size]
                            player.setPlaybackSpeed(speed)
                            interaction++
                        }.semantics { contentDescription = speedLabel }.heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 11.dp),
                    )
                    TrackMenu(player, tracks, C.TRACK_TYPE_AUDIO, TitanIcons.speaker, stringResource(R.string.video_audio), null) { interaction++ }
                    TrackMenu(player, tracks, C.TRACK_TYPE_TEXT, TitanIcons.captions, stringResource(R.string.video_subtitles), stringResource(R.string.video_subtitles_off)) { interaction++ }
                    if (activity != null && context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                        RoundButton(TitanIcons.pip, stringResource(R.string.video_pip), 40.dp, plain = true) {
                            val size = player.videoSize
                            val ratio = if (size.width > 0 && size.height > 0) Rational(size.width, size.height) else Rational(16, 9)
                            val clamped = when {
                                ratio.toFloat() > 2.39f -> Rational(239, 100)
                                ratio.toFloat() < 1 / 2.39f -> Rational(100, 239)
                                else -> ratio
                            }
                            runCatching { activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(clamped).build()) }
                            chrome = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: androidx.compose.ui.unit.Dp, plain: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (plain) Color.Transparent else Color.Black.copy(alpha = .45f))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.48f))
    }
}

/**
 * Tonspuren bzw. Untertitel wählen (nur, wenn es mehr als eine Spur bzw.
 * überhaupt Untertitel gibt). [off]: Eintrag zum Ausschalten (Untertitel).
 */
@OptIn(UnstableApi::class)
@Composable
private fun TrackMenu(player: ExoPlayer, tracks: androidx.media3.common.Tracks, type: Int, icon: ImageVector, label: String, off: String?, onUse: () -> Unit) {
    val groups = tracks.groups.filter { it.type == type && it.isSupported }
    if (groups.isEmpty() || (off == null && groups.sumOf { it.length } < 2)) return
    var open by remember { mutableStateOf(false) }
    Box {
        RoundButton(icon, label, 40.dp, plain = true) { open = true; onUse() }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            if (off != null) {
                val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(type)
                DropdownMenuItem(
                    text = { Text((if (disabled) "✓ " else "") + off) },
                    onClick = {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, true).build()
                        open = false
                    },
                )
            }
            for (g in groups) {
                for (i in 0 until g.length) {
                    val f = g.getTrackFormat(i)
                    val name = listOfNotNull(f.label, f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.takeIf { d -> d.isNotBlank() } })
                        .distinct().joinToString(" · ").ifEmpty { "${label} ${i + 1}" }
                    DropdownMenuItem(
                        text = { Text((if (g.isTrackSelected(i)) "✓ " else "") + name) },
                        onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setTrackTypeDisabled(type, false)
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                                .build()
                            open = false
                        },
                    )
                }
            }
        }
    }
}

/** Quelle für eine Datei am Handy (content://, file://). */
@OptIn(UnstableApi::class)
fun localSource(uri: Uri): (Context) -> MediaSource = { ctx ->
    androidx.media3.exoplayer.source.DefaultMediaSourceFactory(ctx).createMediaSource(MediaItem.fromUri(uri))
}

/** Quelle für eine Datei am NAS (Stücke mit Range über die Verbindung der App). */
@OptIn(UnstableApi::class)
fun nasSource(api: FilesApi, root: String, path: String): (Context) -> MediaSource = { _ ->
    androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(androidx.media3.datasource.DataSource.Factory { NasDataSource(api, root, path) })
        .createMediaSource(MediaItem.fromUri(NasMedia.uri(root, path)))
}

/** Kleine Leiste „Kann dieses Handy nicht abspielen“ mit dem Grund. */
@Composable
fun VideoProblem(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = TitanType.body, color = Color.White,
        modifier = modifier.width(320.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = .7f)).padding(16.dp),
    )
}
