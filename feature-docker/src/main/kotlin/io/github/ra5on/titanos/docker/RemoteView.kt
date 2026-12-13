package io.github.ra5on.titanos.docker

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.compute.ComputeAccess.Companion.seg
import io.github.ra5on.titanos.compute.Field
import io.github.ra5on.titanos.compute.LocalComputeUi
import io.github.ra5on.titanos.compute.NasSocket
import io.github.ra5on.titanos.compute.SmallButton
import io.github.ra5on.titanos.compute.SocketEvents
import io.github.ra5on.titanos.compute.StateKind
import io.github.ra5on.titanos.compute.StateMark
import io.github.ra5on.titanos.compute.t
import io.github.ra5on.titanos.ui.components.IconButton
import io.github.ra5on.titanos.ui.components.Problem
import io.github.ra5on.titanos.ui.theme.Titan
import io.github.ra5on.titanos.ui.theme.TitanIcons
import io.github.ra5on.titanos.ui.theme.TitanType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okio.ByteString
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Fernansicht einer Docker-App (docs/FERNANSICHT.md, web/src/lib/desktop/remote*.ts):
 * ein WebSocket zu /viewer/{app}/stream. Kacheln (JPEG/PNG/WebP) werden in
 * ein Bild des Bildschirms gezeichnet, im Videomodus dekodiert MediaCodec
 * H.264 (Annex B) auf eine Fläche, Ton ist Opus (48 kHz, Stereo) über
 * MediaCodec und AudioTrack.
 *
 * Eingabe nach Gerät: Maus (DeX, Tablet mit Maus) wird durchgereicht wie im
 * Web (Bewegen, Tasten, Rad); Finger: Tippen = Klick, Wischen = Rad, langes
 * Tippen = Rechtsklick, langes Tippen und Ziehen = Ziehen mit gedrückter
 * Taste ([TouchGesture]). Handy-Tastatur als Text, Hardware-Tasten als Tasten.
 */
class RemoteSession(private val access: ComputeAccess, val app: String) : SocketEvents {
    /** connecting, starting, live, image (Viewer-Programm lädt), ended. */
    var phase by mutableStateOf("connecting")
    var mode by mutableStateOf("tiles")
    var width by mutableIntStateOf(0)
    var height by mutableIntStateOf(0)
    var frame by mutableIntStateOf(0)
    var bye by mutableStateOf("")
    var failure by mutableStateOf("")
        private set
    var stats by mutableStateOf("")
    var clipboard by mutableStateOf("")
    var muted by mutableStateOf(false)
    var audio by mutableStateOf(false)
    var cursor by mutableStateOf("default")
        private set
    /** Fortschritt des Viewer-Programms (0–1, -1 unbekannt) und sein Fehler. */
    var imageProgress by mutableStateOf(-1.0)
        private set
    var imageError by mutableStateOf("")
        private set
    private var socket: NasSocket? = null
    private val codecLock = Any()
    private var codec: MediaCodec? = null
    private var waitKey = true
    private var lastKeyAsk = 0L
    @Volatile
    var surface: Surface? = null
    private var opus: MediaCodec? = null
    private var track: AudioTrack? = null
    private var lastSize: Triple<Int, Int, Float>? = null
    private var lastMouse = Triple(-1, -1, -1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var imageWatch: Job? = null
    private var liveSince = 0L
    private var retried = false
    @Volatile
    private var disposed = false

    // Kacheln: der Empfang zeichnet in [back], die Anzeige liest abwechselnd
    // eine von zwei Kopien, damit nie ein halb gezeichnetes Bild zu sehen ist
    // und nicht bei jedem Bild ein neues Bitmap entsteht.
    private val tileLock = Any()
    private var back: Bitmap? = null
    private val fronts = arrayOfNulls<Bitmap>(2)
    private var flip = 0

    fun open() {
        close()
        synchronized(tileLock) { back = null }
        clipboard = ""
        audio = false
        stats = ""
        frame = 0
        phase = "connecting"
        bye = ""
        failure = ""
        width = 0
        height = 0
        mode = "tiles"
        lastMouse = Triple(-1, -1, -1)
        socket = access.socket("/viewer/${seg(app)}/stream", this)
    }

    fun close() {
        imageWatch?.cancel()
        imageWatch = null
        val s = socket
        socket = null
        s?.close()
        releaseVideo()
        runCatching { opus?.stop(); opus?.release() }
        opus = null
        runCatching { track?.stop(); track?.release() }
        track = null
    }

    /** Endgültig: die Seite ist zu. */
    fun dispose() {
        disposed = true
        close()
        scope.cancel()
    }

    private fun send(o: JsonObject) = socket?.sendText(o.toString())

    fun size(w: Int, h: Int, scale: Float) {
        val s = Triple(w, h, scale)
        if (s == lastSize) return
        lastSize = s
        send(buildJsonObject { put("t", "size"); put("width", w.coerceAtLeast(1)); put("height", h.coerceAtLeast(1)); put("scale", Math.round(scale.coerceIn(1f, 4f) * 100) / 100.0); put("webp", true) })
    }

    /** Maus wie im Web: gleiche Lage und Tasten werden nicht doppelt geschickt. */
    fun mouse(x: Int, y: Int, buttons: Int, force: Boolean = false) {
        val cx = if (width > 0) x.coerceIn(0, width - 1) else x
        val cy = if (height > 0) y.coerceIn(0, height - 1) else y
        val m = Triple(cx, cy, buttons)
        if (!force && m == lastMouse) return
        lastMouse = m
        send(buildJsonObject { put("t", "mouse"); put("x", cx); put("y", cy); put("buttons", buttons) })
    }

    fun wheel(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        send(buildJsonObject { put("t", "wheel"); put("dx", dx); put("dy", dy) })
    }

    fun text(text: String) = send(buildJsonObject { put("t", "text"); put("text", text.take(1 shl 19)) })
    fun sendClipboard(text: String) = send(buildJsonObject { put("t", "clipboard"); put("text", text.take(1 shl 19)) })

    fun key(code: String, key: String, down: Boolean, shift: Boolean, ctrl: Boolean, alt: Boolean, meta: Boolean) = send(buildJsonObject {
        put("t", "key"); put("code", code); put("key", key); put("down", down)
        putJsonObject("mods") { put("shift", shift); put("ctrl", ctrl); put("alt", alt); put("meta", meta) }
    })

    /** Eine Taste einmal drücken und loslassen (Rücktaste, Eingabe der Handy-Tastatur). */
    fun press(code: String, key: String) {
        key(code, key, true, false, false, false, false)
        key(code, key, false, false, false, false, false)
    }

    /** Ein [TouchGesture]-Ergebnis an den NAS. */
    fun apply(out: List<TouchOut>) {
        for (o in out) when (o) {
            is TouchOut.Mouse -> mouse(o.x, o.y, o.buttons, o.force)
            is TouchOut.Wheel -> wheel(o.dx, o.dy)
            TouchOut.Hold -> {}
        }
    }

    override fun onOpen() {
        if (phase == "connecting") phase = "starting"
        lastSize?.let { lastSize = null; size(it.first, it.second, it.third) }
    }

    override fun onText(text: String) {
        val o = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        fun i(k: String) = o[k]?.jsonPrimitive?.intOrNull ?: 0
        when (s("t")) {
            "starting" -> if (phase != "live") phase = "starting"
            "hello" -> {
                width = i("width")
                height = i("height")
                audio = o["audio"]?.jsonPrimitive?.booleanOrNull == true
                mode = if (s("codec") == "tiles") "tiles" else "video"
                synchronized(tileLock) {
                    val b = back
                    if (b == null || b.width != width || b.height != height) back = if (width > 0 && height > 0) Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) else null
                }
                releaseVideo()
                if (mode == "video") startVideo()
                if (phase != "live") liveSince = System.currentTimeMillis()
                phase = "live"
                lastMouse = Triple(-1, -1, -1)
            }
            "mode" -> mode = s("mode").ifEmpty { mode }
            "stats" -> stats = "${i("fps")} fps · ${i("kbps")} kbit/s · ${i("latencyMs")} ms"
            "clipboard" -> clipboard = s("text")
            "cursor" -> cursor = s("shape").ifEmpty { "default" }
            "error" -> {
                val code = s("code")
                if (code == "viewer_image") {
                    val img = o["image"] as? JsonObject
                    imageProgress = img?.get("progress")?.jsonPrimitive?.doubleOrNull ?: -1.0
                    imageError = if (img?.get("state")?.jsonPrimitive?.contentOrNull == "error") img["error"]?.jsonPrimitive?.contentOrNull.orEmpty().ifEmpty { "?" } else ""
                    phase = "image"
                    watchImage()
                } else {
                    failure = code.ifEmpty { "viewer_error" }
                    phase = "ended"
                }
            }
            "bye" -> { bye = s("reason").ifEmpty { "error" }; phase = "ended" }
        }
    }

    /** Wie watchImage im Web: alle 2 s nachsehen, dann neu verbinden. */
    private fun watchImage() {
        if (imageWatch?.isActive == true || imageError.isNotEmpty()) return
        imageWatch = scope.launch {
            while (!disposed && phase == "image") {
                delay(2000)
                val image = runCatching { access.tree("GET", "/viewer/status")?.jsonObject?.get("image")?.jsonObject }.getOrNull() ?: continue
                imageProgress = image["progress"]?.jsonPrimitive?.doubleOrNull ?: -1.0
                if (image["usable"]?.jsonPrimitive?.booleanOrNull == true) {
                    if (!disposed && phase == "image") {
                        imageWatch = null
                        open()
                    }
                    return@launch
                }
                if (image["state"]?.jsonPrimitive?.contentOrNull == "error") {
                    imageError = image["error"]?.jsonPrimitive?.contentOrNull.orEmpty().ifEmpty { "?" }
                    return@launch
                }
            }
        }
    }

    override fun onBinary(bytes: ByteString) {
        val b = bytes.toByteArray()
        if (b.isEmpty()) return
        when (b[0].toInt()) {
            0x04 -> tile(b)
            0x01 -> video(b)
            0x02 -> audioPacket(b)
        }
    }

    override fun onClosed(opened: Boolean, code: Int, reason: String) {
        if (disposed) return
        val wasLive = phase == "live"
        if (phase != "ended" && phase != "image") {
            // Ein Netzwerkabbruch mitten in der Sitzung: einmal still neu verbinden (wie im Web).
            if (wasLive && opened && code == 1006 && (!retried || System.currentTimeMillis() - liveSince > 30_000)) {
                retried = true
                close()
                phase = "connecting"
                scope.launch { delay(1000); if (!disposed && phase == "connecting") open() }
                return
            }
            bye = when {
                !opened && socket?.refusedStatus == 403 -> "forbidden"
                !opened && socket?.refusedStatus == 401 -> "logout"
                !opened -> "refused"
                code == 1006 -> "lost"
                reason.startsWith("viewer_") || reason == "app_forbidden" -> { failure = reason; "error" }
                else -> reason.ifEmpty { "lost" }
            }
            phase = "ended"
        }
        if (phase == "image") {
            releaseVideo()
            return
        }
        close()
        synchronized(tileLock) { back = null }
        clipboard = ""
        audio = false
        frame++
    }

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    /** 0x04 | Art | x, y, Breite, Höhe (je uint16) | Bild. */
    private fun tile(b: ByteArray) {
        if (b.size < 11) return
        val x = u16(b, 2)
        val y = u16(b, 4)
        val img = BitmapFactory.decodeByteArray(b, 10, b.size - 10) ?: return
        synchronized(tileLock) {
            val target = back
            if (target != null) Canvas(target).drawBitmap(img, x.toFloat(), y.toFloat(), null)
        }
        img.recycle()
        frame++
    }

    /** Das aktuelle Bild der Kacheln für die Anzeige (Hauptthread). */
    fun present(): Bitmap? = synchronized(tileLock) {
        val b = back ?: return null
        flip = 1 - flip
        var f = fronts[flip]
        if (f == null || f.width != b.width || f.height != b.height) {
            f = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
            fronts[flip] = f
        }
        Canvas(f).drawBitmap(b, 0f, 0f, null)
        f
    }

    private fun startVideo() = synchronized(codecLock) {
        if (codec != null) return@synchronized
        val s = surface ?: return@synchronized
        runCatching {
            val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            c.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width.coerceAtLeast(16), height.coerceAtLeast(16)), s, null, 0)
            c.start()
            codec = c
            waitKey = true
        }
        askKeyframe(true)
    }

    private fun askKeyframe(now: Boolean) {
        val t = System.currentTimeMillis()
        if (!now && t - lastKeyAsk < 1000) return
        lastKeyAsk = t
        send(buildJsonObject { put("t", "keyframe") })
    }

    fun surfaceReady(s: Surface?) {
        surface = s
        if (s != null && mode == "video") startVideo()
        if (s == null) releaseVideo()
    }

    private fun releaseVideo() = synchronized(codecLock) {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
    }

    /** 0x01 | Flags (Bit 0 = Schlüsselbild) | µs (uint64) | Zugriffseinheit Annex B. */
    private fun video(b: ByteArray) {
        if (b.size < 10) return
        val key = (b[1].toInt() and 1) == 1
        val ts = ByteBuffer.wrap(b, 2, 8).order(ByteOrder.BIG_ENDIAN).long
        var broken = false
        synchronized(codecLock) {
            val c = codec ?: return
            // Ein frischer Decoder braucht zuerst ein Schlüsselbild (mit SPS/PPS);
            // alles davor brächte viele Decoder (auch Samsung) zum Abbruch.
            if (waitKey && !key) {
                askKeyframe(false)
                return
            }
            waitKey = false
            try {
                val i = c.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val buf = c.getInputBuffer(i) ?: return
                    buf.clear()
                    buf.put(b, 10, b.size - 10)
                    c.queueInputBuffer(i, 0, b.size - 10, ts, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                } else {
                    // Der Decoder hängt hinterher: neu ansetzen beim nächsten Schlüsselbild.
                    waitKey = true
                    askKeyframe(true)
                }
                val info = MediaCodec.BufferInfo()
                while (true) {
                    val o = c.dequeueOutputBuffer(info, 0)
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (o >= 0) c.releaseOutputBuffer(o, true)
                }
            } catch (_: Exception) {
                broken = true
            }
        }
        if (broken) {
            releaseVideo()
            startVideo()
        }
    }

    /** 0x02 | µs (uint64) | Opus-Paket (48 kHz, Stereo, 20 ms). */
    private fun audioPacket(b: ByteArray) {
        if (muted || b.size < 10) return
        val c = opus ?: startAudio() ?: return
        try {
            val i = c.dequeueInputBuffer(5_000)
            if (i >= 0) {
                val buf = c.getInputBuffer(i) ?: return
                buf.clear()
                buf.put(b, 9, b.size - 9)
                c.queueInputBuffer(i, 0, b.size - 9, ByteBuffer.wrap(b, 1, 8).order(ByteOrder.BIG_ENDIAN).long, 0)
            }
            val info = MediaCodec.BufferInfo()
            while (true) {
                val o = c.dequeueOutputBuffer(info, 0)
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) break
                if (o < 0) continue
                val out = c.getOutputBuffer(o)
                if (out != null && info.size > 0) {
                    val pcm = ByteArray(info.size)
                    out.position(info.offset)
                    out.get(pcm)
                    track?.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
                }
                c.releaseOutputBuffer(o, false)
            }
        } catch (_: Exception) {
            runCatching { opus?.release() }
            opus = null
        }
    }

    private fun startAudio(): MediaCodec? = runCatching {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, 2)
        // OpusHead (RFC 7845) und Vorlauf/Nachlauf in Nanosekunden, wie Android sie verlangt.
        val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("OpusHead".toByteArray()); put(1); put(2); putShort(312); putInt(48000); putShort(0); put(0)
        }.array()
        format.setByteBuffer("csd-0", ByteBuffer.wrap(head))
        format.setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(6_500_000L).apply { flip() })
        format.setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(80_000_000L).apply { flip() })
        val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        c.configure(format, null, null, 0)
        c.start()
        val min = AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, 48000 * 4 / 4))
            .build().also { it.play() }
        opus = c
        c
    }.getOrNull()
}

/** Was eine Fingergeste am NAS auslöst. */
sealed interface TouchOut {
    data class Mouse(val x: Int, val y: Int, val buttons: Int, val force: Boolean = false) : TouchOut
    data class Wheel(val dx: Int, val dy: Int) : TouchOut
    /** Langes Tippen erkannt (kurze Vibration). */
    data object Hold : TouchOut
}

/**
 * Fingergesten auf dem Bild, in Bildpunkten des NAS-Bildschirms (wie
 * pointerDown/Move/Up im Web, dazu Ziehen nach langem Tippen):
 * - Tippen = Klick links
 * - Wischen (ein oder mehrere Finger) = Rad, der Inhalt folgt dem Finger
 * - lang halten und loslassen = Rechtsklick
 * - lang halten und ziehen = Ziehen mit gedrückter linker Taste (Markieren, Verschieben)
 */
class TouchGesture(private val slop: Float) {
    enum class State { Idle, Tap, Hold, Pan, Drag }

    var state = State.Idle
        private set
    private var sx = 0f
    private var sy = 0f
    private var lx = 0f
    private var ly = 0f
    private var fingers = 0
    private var restX = 0f
    private var restY = 0f

    fun down(x: Float, y: Float, count: Int): List<TouchOut> {
        if (count <= 1 && state == State.Idle) {
            state = State.Tap
            sx = x; sy = y
        } else if (state == State.Tap || state == State.Hold) {
            // Ein zweiter Finger: Wischen mit zwei Fingern, kein Klick.
            state = State.Pan
        }
        lx = x; ly = y
        fingers = count
        return emptyList()
    }

    fun move(x: Float, y: Float, count: Int): List<TouchOut> {
        if (state == State.Idle) return emptyList()
        if (count != fingers) {
            // Ein Finger mehr oder weniger verschiebt die Mitte: kein Sprung.
            fingers = count
            lx = x; ly = y
            return emptyList()
        }
        val out = mutableListOf<TouchOut>()
        val far = hypot(x - sx, y - sy) > slop
        when (state) {
            State.Tap -> if (far) {
                state = State.Pan
                out += TouchOut.Mouse(sx.roundToInt(), sy.roundToInt(), 0)
                out += wheel(x, y)
            }
            State.Hold -> if (far) {
                state = State.Drag
                out += TouchOut.Mouse(sx.roundToInt(), sy.roundToInt(), 0)
                out += TouchOut.Mouse(sx.roundToInt(), sy.roundToInt(), 1)
                out += TouchOut.Mouse(x.roundToInt(), y.roundToInt(), 1)
            }
            State.Pan -> out += wheel(x, y)
            State.Drag -> out += TouchOut.Mouse(x.roundToInt(), y.roundToInt(), 1)
            State.Idle -> {}
        }
        lx = x; ly = y
        return out.filter { it !is TouchOut.Wheel || it.dx != 0 || it.dy != 0 }
    }

    private fun wheel(x: Float, y: Float): TouchOut.Wheel {
        // Der Inhalt folgt dem Finger: Rad gegen die Bewegung; Reste unter einem Punkt sammeln.
        val fx = -(x - lx) + restX
        val fy = -(y - ly) + restY
        val dx = fx.toInt()
        val dy = fy.toInt()
        restX = fx - dx
        restY = fy - dy
        return TouchOut.Wheel(dx, dy)
    }

    fun holdTimeout(): List<TouchOut> {
        if (state != State.Tap) return emptyList()
        state = State.Hold
        return listOf(TouchOut.Hold)
    }

    /** Alle Finger los. */
    fun up(): List<TouchOut> {
        val x = sx.roundToInt()
        val y = sy.roundToInt()
        val out = when (state) {
            State.Tap -> listOf(TouchOut.Mouse(x, y, 0, true), TouchOut.Mouse(x, y, 1), TouchOut.Mouse(x, y, 0))
            State.Hold -> listOf(TouchOut.Mouse(x, y, 0, true), TouchOut.Mouse(x, y, 2), TouchOut.Mouse(x, y, 0))
            State.Drag -> listOf(TouchOut.Mouse(lx.roundToInt(), ly.roundToInt(), 0))
            State.Pan, State.Idle -> emptyList()
        }
        state = State.Idle
        fingers = 0
        restX = 0f; restY = 0f
        return out
    }
}

/** Tasten der Maus als Bits wie MouseEvent.buttons im Web (links 1, rechts 2, Mitte 4). */
internal fun mouseBits(primary: Boolean, secondary: Boolean, tertiary: Boolean): Int =
    (if (primary) 1 else 0) or (if (secondary) 2 else 0) or (if (tertiary) 4 else 0)

/** Pixel je Raststufe des Mausrads (wie Chrome bei deltaMode 0). */
internal const val WHEEL_STEP = 100

/** Bildschirm des NAS eingepasst in die Fläche: Maßstab und Rand links/oben. */
internal data class Fit(val scale: Float, val ox: Float, val oy: Float) {
    fun toRemote(x: Float, y: Float) = Offset((x - ox) / scale, (y - oy) / scale)
}

internal fun fit(boxW: Int, boxH: Int, w: Int, h: Int): Fit? {
    if (w <= 0 || h <= 0 || boxW <= 0 || boxH <= 0) return null
    val scale = minOf(boxW.toFloat() / w, boxH.toFloat() / h)
    return Fit(scale, (boxW - w * scale) / 2, (boxH - h * scale) / 2)
}

/** Mauszeiger des NAS als Android-Zeiger (DeX, Maus am Tablet). */
internal fun pointerIconFor(shape: String): PointerIcon = when (shape) {
    "text", "vertical-text" -> PointerIcon.Text
    "pointer", "grab", "grabbing", "alias", "copy" -> PointerIcon.Hand
    "crosshair", "cell" -> PointerIcon.Crosshair
    else -> PointerIcon.Default
}

/** DOM-Code einer Android-Taste für {"t":"key"} (US-Belegung wie der Viewer). */
internal fun domCode(keyCode: Int): String? = when (keyCode) {
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> "Key" + ('A' + (keyCode - KeyEvent.KEYCODE_A))
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "Digit" + (keyCode - KeyEvent.KEYCODE_0)
    in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F" + (keyCode - KeyEvent.KEYCODE_F1 + 1)
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "Enter"
    KeyEvent.KEYCODE_DEL -> "Backspace"
    KeyEvent.KEYCODE_FORWARD_DEL -> "Delete"
    KeyEvent.KEYCODE_TAB -> "Tab"
    KeyEvent.KEYCODE_ESCAPE -> "Escape"
    KeyEvent.KEYCODE_SPACE -> "Space"
    KeyEvent.KEYCODE_DPAD_LEFT -> "ArrowLeft"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "ArrowRight"
    KeyEvent.KEYCODE_DPAD_UP -> "ArrowUp"
    KeyEvent.KEYCODE_DPAD_DOWN -> "ArrowDown"
    KeyEvent.KEYCODE_MOVE_HOME -> "Home"
    KeyEvent.KEYCODE_MOVE_END -> "End"
    KeyEvent.KEYCODE_PAGE_UP -> "PageUp"
    KeyEvent.KEYCODE_PAGE_DOWN -> "PageDown"
    KeyEvent.KEYCODE_INSERT -> "Insert"
    KeyEvent.KEYCODE_SHIFT_LEFT -> "ShiftLeft"
    KeyEvent.KEYCODE_SHIFT_RIGHT -> "ShiftRight"
    KeyEvent.KEYCODE_CTRL_LEFT -> "ControlLeft"
    KeyEvent.KEYCODE_CTRL_RIGHT -> "ControlRight"
    KeyEvent.KEYCODE_ALT_LEFT -> "AltLeft"
    KeyEvent.KEYCODE_ALT_RIGHT -> "AltRight"
    KeyEvent.KEYCODE_META_LEFT -> "MetaLeft"
    KeyEvent.KEYCODE_META_RIGHT -> "MetaRight"
    KeyEvent.KEYCODE_MINUS -> "Minus"
    KeyEvent.KEYCODE_EQUALS -> "Equal"
    KeyEvent.KEYCODE_LEFT_BRACKET -> "BracketLeft"
    KeyEvent.KEYCODE_RIGHT_BRACKET -> "BracketRight"
    KeyEvent.KEYCODE_BACKSLASH -> "Backslash"
    KeyEvent.KEYCODE_SEMICOLON -> "Semicolon"
    KeyEvent.KEYCODE_APOSTROPHE -> "Quote"
    KeyEvent.KEYCODE_GRAVE -> "Backquote"
    KeyEvent.KEYCODE_COMMA -> "Comma"
    KeyEvent.KEYCODE_PERIOD -> "Period"
    KeyEvent.KEYCODE_SLASH -> "Slash"
    KeyEvent.KEYCODE_CAPS_LOCK -> "CapsLock"
    KeyEvent.KEYCODE_NUM_LOCK -> "NumLock"
    KeyEvent.KEYCODE_SCROLL_LOCK -> "ScrollLock"
    KeyEvent.KEYCODE_SYSRQ -> "PrintScreen"
    KeyEvent.KEYCODE_BREAK -> "Pause"
    KeyEvent.KEYCODE_MENU -> "ContextMenu"
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> "Numpad" + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
    KeyEvent.KEYCODE_NUMPAD_DIVIDE -> "NumpadDivide"
    KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> "NumpadMultiply"
    KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> "NumpadSubtract"
    KeyEvent.KEYCODE_NUMPAD_ADD -> "NumpadAdd"
    KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_NUMPAD_COMMA -> "NumpadDecimal"
    KeyEvent.KEYCODE_NUMPAD_EQUALS -> "NumpadEqual"
    else -> null
}

/**
 * Wie eine Taste der externen Tastatur (DeX, Bluetooth, USB) zum NAS geht.
 * Der Agent erkennt AltGr nur wie unter Windows (Strg+Alt); Android meldet
 * AltGr als rechte Alt-Taste. Zeichen mit AltGr (@, €, {, } auf deutscher
 * Tastatur) gehen deshalb als Text, sonst würde @ zu Alt+Q.
 */
internal sealed interface HardKey {
    data class Key(val code: String, val key: String) : HardKey
    data class Text(val text: String) : HardKey
    data object Swallow : HardKey
    data object Pass : HardKey
}

internal fun hardKey(code: String?, char: String?, down: Boolean, altGr: Boolean, ctrl: Boolean, meta: Boolean): HardKey {
    val printable = char != null && char.isNotBlank() && char.none { it.isISOControl() }
    if (printable && altGr && !ctrl && !meta) return if (down) HardKey.Text(char!!) else HardKey.Swallow
    if (code == null) {
        // Zeichen ohne US-Taste (manche Sondertasten): als Text.
        if (!printable) return HardKey.Pass
        return if (down && !ctrl && !meta) HardKey.Text(char!!) else HardKey.Swallow
    }
    return HardKey.Key(code, char?.takeIf { printable } ?: code)
}

/**
 * Was die Handy-Tastatur in das Eingabefeld getippt hat, als Eingaben für den
 * NAS. Das Feld hält immer ein unsichtbares Zeichen ([IME_GUARD]), damit auch
 * die Rücktaste bei „leerem“ Feld ankommt.
 */
internal sealed interface ImeOut {
    data class Text(val text: String) : ImeOut
    data object Backspace : ImeOut
    data object Enter : ImeOut
}

internal const val IME_GUARD = "​"

internal fun imeInput(value: String): List<ImeOut> {
    if (value == IME_GUARD) return emptyList()
    if (!value.startsWith(IME_GUARD)) {
        // Das Schutzzeichen wurde gelöscht: Rücktaste, Rest ist neuer Text.
        val rest = value.replace(IME_GUARD, "")
        return listOf(ImeOut.Backspace) + split(rest)
    }
    return split(value.removePrefix(IME_GUARD).replace(IME_GUARD, ""))
}

private fun split(text: String): List<ImeOut> = buildList {
    val parts = text.split('\n')
    parts.forEachIndexed { i, p ->
        if (p.isNotEmpty()) add(ImeOut.Text(p))
        if (i < parts.lastIndex) add(ImeOut.Enter)
    }
}

/** Die Fernansicht als Seite: Bild, schmale Leiste, Tastatur, Zwischenablage, Ton, Vollbild. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteViewPage(access: ComputeAccess, app: String, onClose: () -> Unit) {
    val ui = LocalComputeUi.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val session = remember(access, app) { RemoteSession(access, app) }
    DisposableEffect(session) {
        session.open()
        onDispose { session.dispose() }
    }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var showKeys by remember { mutableStateOf(false) }
    var showClip by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    val screenFocus = remember { FocusRequester() }
    val screenLabel = t("viewer.screen")
    FullScreen(full)

    // Größe erst 300 ms nach der letzten Änderung (Tastatur auf/zu, Falten, DeX-Fenster ziehen), wie im Web.
    LaunchedEffect(box, session) {
        if (box.width <= 0 || box.height <= 0) return@LaunchedEffect
        delay(300)
        with(density) { session.size((box.width / this.density).toInt(), (box.height / this.density).toInt(), this.density) }
    }

    val toolbar: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(TitanIcons.back, stringResource(io.github.ra5on.titanos.ui.R.string.ui_back), onClose)
            Text(app, style = TitanType.rowTitle, color = Titan.colors.text, maxLines = 1, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp))
            StateMark(t("viewer.state.${if (session.phase == "live" || session.phase == "ended") session.phase else "connecting"}"), when (session.phase) { "live" -> StateKind.Ok; "ended" -> StateKind.Off; else -> StateKind.Busy })
            Box(Modifier.weight(1f))
            IconButton(TitanIcons.keyboard, t("viewer.keyboard"), { showKeys = !showKeys; showClip = false })
            IconButton(TitanIcons.file, t("viewer.clipboard"), { showClip = !showClip; showKeys = false })
            if (session.audio) IconButton(if (session.muted) TitanIcons.speaker else TitanIcons.bell, t(if (session.muted) "viewer.unmute" else "viewer.mute"), { session.muted = !session.muted })
            IconButton(TitanIcons.grid, stringResource(R.string.viewer_fullscreen), { full = true; showKeys = false; showClip = false })
        }
    }
    val panels: @Composable () -> Unit = {
        if (showKeys) KeyboardPanel(session)
        if (showClip) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                var clip by remember { mutableStateOf("") }
                if (session.clipboard.isNotEmpty()) {
                    Text(t("viewer.clipboardRemote") + ": " + session.clipboard, style = TitanType.small, color = Titan.colors.text, maxLines = 4)
                    SmallButton(t("viewer.copy"), TitanIcons.file, {
                        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText(app, session.clipboard))
                        ui.toast(ui.text("viewer.copied"))
                    })
                }
                Field(t("viewer.clipboardField"), clip, { clip = it })
                SmallButton(t("viewer.clipboardSend"), TitanIcons.upload, { session.sendClipboard(clip); ui.toast(ui.text("viewer.clipboardSent")) }, enabled = clip.isNotEmpty())
            }
        }
        if (session.stats.isNotEmpty() && session.phase == "live") {
            Text(t("viewer.mode.${session.mode}") + " · " + session.stats, style = TitanType.small, color = Titan.colors.muted, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }
    val screen: @Composable () -> Unit = {
        RemoteScreen(session, screenLabel, screenFocus, onBox = { box = it }, onReconnect = { session.open() })
        if (full) {
            // Ein kleiner Knopf führt aus dem Vollbild zurück (die Systemleisten kommen mit Wischen).
            Box(Modifier.fillMaxSize().padding(8.dp)) {
                Box(Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Color.Black.copy(alpha = .45f))) {
                    IconButton(TitanIcons.x, stringResource(R.string.viewer_fullscreen_exit), { full = false }, tint = Color.White)
                }
            }
        }
    }
    LaunchedEffect(session.phase) { if (session.phase == "live") runCatching { screenFocus.requestFocus() } }

    if (full) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { screen() }
        return
    }
    // Faltbares in Tischhaltung: oben das Bild, unten Leiste und Eingabe (core-ui FoldPanes); die Sitzung bleibt.
    io.github.ra5on.titanos.ui.FoldPanes(
        first = { Box(Modifier.fillMaxSize()) { screen() } },
        second = { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { toolbar(); panels() } },
        modifier = Modifier.fillMaxSize().imePadding(),
        book = false,
    ) { a, _ ->
        Column(Modifier.fillMaxSize()) {
            toolbar()
            panels()
            Box(Modifier.weight(1f).fillMaxWidth()) { a() }
        }
    }
}

/** Eingabe über die Handy-Tastatur und Tasten, die dort fehlen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardPanel(session: RemoteSession) {
    val focus = remember { FocusRequester() }
    var value by remember { mutableStateOf(TextFieldValue(IME_GUARD, TextRange(IME_GUARD.length))) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(Titan.colors.surface).padding(10.dp)) {
            if (value.text == IME_GUARD) Text(t("viewer.keyboardField"), style = TitanType.body, color = Titan.colors.muted)
            BasicTextField(
                value = value,
                onValueChange = { v ->
                    for (o in imeInput(v.text)) when (o) {
                        is ImeOut.Text -> session.text(o.text)
                        ImeOut.Backspace -> session.press("Backspace", "Backspace")
                        ImeOut.Enter -> session.press("Enter", "Enter")
                    }
                    value = TextFieldValue(IME_GUARD, TextRange(IME_GUARD.length))
                },
                singleLine = true,
                textStyle = TitanType.body.copy(color = Color.Transparent),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { session.press("Enter", "Enter") }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, code) in listOf("Esc" to "Escape", "Tab" to "Tab", "←" to "ArrowLeft", "↑" to "ArrowUp", "↓" to "ArrowDown", "→" to "ArrowRight", "Entf" to "Delete")) {
                SmallButton(label, null, { session.press(code, code) })
            }
        }
    }
}

/** Das Bild des NAS samt Eingabe; Meldungen beim Starten, Einrichten und Ende darüber. */
@Composable
private fun RemoteScreen(session: RemoteSession, label: String, focus: FocusRequester, onBox: (IntSize) -> Unit, onReconnect: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val slopPx = LocalViewConfiguration.current.touchSlop
    var box by remember { mutableStateOf(IntSize.Zero) }
    var lastSecondary by remember { mutableStateOf(0L) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .onSizeChanged { box = it; onBox(it) }
            .semantics { contentDescription = label; stateDescription = session.phase },
    ) {
        val w = session.width
        val h = session.height
        val f = fit(box.width, box.height, w, h)
        if (session.mode == "video" && f != null) {
            val density = LocalDensity.current
            val vw = with(density) { (w * f.scale).toDp() }
            val vh = with(density) { (h * f.scale).toDp() }
            AndroidView(factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) = session.surfaceReady(Surface(st))
                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}
                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { session.surfaceReady(null); return true }
                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                    }
                }
            }, modifier = Modifier.align(Alignment.Center).size(vw, vh))
        } else {
            ComposeCanvas(Modifier.fillMaxSize()) {
                session.frame.hashCode()
                val bmp = session.present() ?: return@ComposeCanvas
                val fi = fit(size.width.toInt(), size.height.toInt(), bmp.width, bmp.height) ?: return@ComposeCanvas
                drawImage(
                    bmp.asImageBitmap(),
                    dstOffset = androidx.compose.ui.unit.IntOffset(fi.ox.toInt(), fi.oy.toInt()),
                    dstSize = IntSize((bmp.width * fi.scale).toInt(), (bmp.height * fi.scale).toInt()),
                )
            }
        }
        Box(
            Modifier.fillMaxSize()
                .pointerHoverIcon(pointerIconFor(session.cursor))
                .pointerInput(session, w, h, box) {
                    val fitNow = fit(box.width, box.height, w, h) ?: return@pointerInput
                    val gesture = TouchGesture(slopPx / fitNow.scale)
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val first = ev.changes.firstOrNull() ?: continue
                            if (first.type == PointerType.Mouse) {
                                // Maus (DeX, Tablet): wie im Web durchreichen.
                                val p = fitNow.toRemote(first.position.x, first.position.y)
                                if (ev.type == PointerEventType.Scroll) {
                                    val d = first.scrollDelta
                                    session.mouse(p.x.roundToInt(), p.y.roundToInt(), mouseBits(ev.buttons.isPrimaryPressed, ev.buttons.isSecondaryPressed, ev.buttons.isTertiaryPressed))
                                    session.wheel((d.x * WHEEL_STEP).roundToInt(), (d.y * WHEEL_STEP).roundToInt())
                                } else if (ev.type != PointerEventType.Exit) {
                                    if (ev.type == PointerEventType.Press) {
                                        runCatching { focus.requestFocus() }
                                        if (ev.buttons.isSecondaryPressed) lastSecondary = System.currentTimeMillis()
                                    }
                                    session.mouse(p.x.roundToInt(), p.y.roundToInt(), mouseBits(ev.buttons.isPrimaryPressed, ev.buttons.isSecondaryPressed, ev.buttons.isTertiaryPressed))
                                }
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            // Finger und Stift.
                            val pressed = ev.changes.filter { it.pressed }
                            if (ev.type == PointerEventType.Press && pressed.isNotEmpty()) {
                                val c = centroid(pressed.map { it.position })
                                val p = fitNow.toRemote(c.x, c.y)
                                val wasIdle = gesture.state == TouchGesture.State.Idle
                                session.apply(gesture.down(p.x, p.y, pressed.size))
                                ev.changes.forEach { it.consume() }
                                if (wasIdle) {
                                    runCatching { focus.requestFocus() }
                                    // Bis zum langen Tippen warten; jede Bewegung oder das Loslassen beendet das Warten.
                                    var held = true
                                    val done = withTimeoutOrNull(550) {
                                        while (true) {
                                            val e = awaitPointerEvent()
                                            val down = e.changes.filter { it.pressed }
                                            e.changes.forEach { it.consume() }
                                            if (down.isEmpty()) {
                                                session.apply(gesture.up())
                                                held = false
                                                return@withTimeoutOrNull true
                                            }
                                            val m = centroid(down.map { it.position })
                                            val q = fitNow.toRemote(m.x, m.y)
                                            if (e.type == PointerEventType.Press) session.apply(gesture.down(q.x, q.y, down.size))
                                            else session.apply(gesture.move(q.x, q.y, down.size))
                                            if (gesture.state != TouchGesture.State.Tap) {
                                                held = false
                                                return@withTimeoutOrNull false
                                            }
                                        }
                                        @Suppress("UNREACHABLE_CODE") false
                                    }
                                    if (done == null && held) {
                                        if (gesture.holdTimeout().isNotEmpty()) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                }
                                continue
                            }
                            if (gesture.state == TouchGesture.State.Idle) continue
                            if (pressed.isEmpty()) {
                                session.apply(gesture.up())
                            } else {
                                val c = centroid(pressed.map { it.position })
                                val p = fitNow.toRemote(c.x, c.y)
                                session.apply(gesture.move(p.x, p.y, pressed.size))
                            }
                            ev.changes.forEach { it.consume() }
                        }
                    }
                }
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { e ->
                    val n = e.nativeKeyEvent
                    // Rechtsklick der Maus kommt bei manchen Geräten zusätzlich als „Zurück“: nicht schließen.
                    if (n.keyCode == KeyEvent.KEYCODE_BACK && System.currentTimeMillis() - lastSecondary < 500) return@onPreviewKeyEvent true
                    if (session.phase != "live") return@onPreviewKeyEvent false
                    val down = e.type == KeyEventType.KeyDown
                    if (!down && e.type != KeyEventType.KeyUp) return@onPreviewKeyEvent false
                    val ch = n.getUnicodeChar(n.metaState).takeIf { it > 0 }?.let { String(Character.toChars(it)) }
                    val altGr = (n.metaState and KeyEvent.META_ALT_RIGHT_ON) != 0
                    when (val k = hardKey(domCode(n.keyCode), ch, down, altGr, n.isCtrlPressed, n.isMetaPressed)) {
                        HardKey.Pass -> return@onPreviewKeyEvent false
                        HardKey.Swallow -> {}
                        is HardKey.Text -> session.text(k.text)
                        // Mit AltGr kein Alt mitschicken (die rechte Alt-Taste selbst geht als AltRight durch).
                        is HardKey.Key -> session.key(k.code, k.key, down, n.isShiftPressed, n.isCtrlPressed, n.isAltPressed && !(altGr && k.code != "AltRight"), n.isMetaPressed)
                    }
                    true
                },
        )
        ScreenMessage(session, onReconnect)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ScreenMessage(session: RemoteSession, onReconnect: () -> Unit) {
    val text: String
    var action = false
    when (session.phase) {
        "connecting", "starting" -> text = t("viewer.starting")
        "image" -> {
            text = buildString {
                append(t("viewer.image.title")).append("\n\n").append(t("viewer.image.text"))
                if (session.imageError.isNotEmpty()) append("\n\n").append(t("viewer.image.failed", "error" to session.imageError))
                else if (session.imageProgress in 0.0..1.0) append("\n\n").append("${(session.imageProgress * 100).roundToInt()} %")
            }
            action = session.imageError.isNotEmpty()
        }
        "ended" -> {
            val reason = if (session.failure.isEmpty()) "viewer.bye.${session.bye}" else "viewer.err.${session.failure}"
            text = t(reason).takeUnless { it == reason } ?: t("viewer.bye.error")
            action = true
        }
        else -> return
    }
    Column(
        Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 480.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (session.phase == "ended") Problem(text) else Text(text, style = TitanType.body, color = Color.White)
        if (action) SmallButton(t("viewer.reconnect"), TitanIcons.restart, onReconnect, primary = true)
    }
}

private fun centroid(points: List<Offset>): Offset {
    if (points.isEmpty()) return Offset.Zero
    var x = 0f
    var y = 0f
    for (p in points) { x += p.x; y += p.y }
    return Offset(x / points.size, y / points.size)
}

/** Blendet Status- und Navigationsleiste aus, solange [on] gilt (wie der Bildbetrachter). */
@Composable
private fun FullScreen(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        val window = view.context.findActivity()?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        if (on) {
            ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctl?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { ctl?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
