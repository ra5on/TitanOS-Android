package io.github.ra5on.titanos.compute

import io.github.ra5on.titanos.net.AddressKind
import io.github.ra5on.titanos.net.Endpoint
import io.github.ra5on.titanos.net.NasConnection
import io.github.ra5on.titanos.net.Pairing
import io.github.ra5on.titanos.net.SessionInterceptor
import io.github.ra5on.titanos.net.SessionManager
import io.github.ra5on.titanos.net.TitanJson
import io.github.ra5on.titanos.net.VpnRoute
import io.github.ra5on.titanos.net.throwIfError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Verbindung des Bereichs Rechnen (Docker, VMs, LXC, NVR, Terminal) zum
 * gekoppelten NAS: dieselbe Kopplung und Sitzung wie der Rest der App
 * (Cookie, nie ein API-Token), das Heimnetz zuerst. REST geht über
 * [NasConnection]; WebSockets (Konsolen, VM-Bildschirm, NVR-Live, PTZ)
 * gehen über dieselben Adressen mit demselben Sitzungs-Interceptor und
 * ohne `Origin` – genau wie das Web, nur dass das NAS hier keine fremde
 * Seite prüfen muss (websocket.Accept lässt eine Anfrage ohne Origin zu).
 */
class ComputeAccess(
    endpoints: List<Endpoint>,
    sessions: SessionManager?,
    val cacheKey: String = java.util.UUID.randomUUID().toString(),
    /** Darf eine Antwort im Heimnetz dem VPN als „zu Hause“ gelten? Nur beim NAS des VPN ([VpnRoute.owns]). */
    reportsHome: () -> Boolean = { true },
) {
    val connection = NasConnection(endpoints, sessions, cacheKey, reportsHome)

    private data class SocketEndpoint(val kind: AddressKind, val base: HttpUrl, val client: OkHttpClient)

    private val sockets: List<SocketEndpoint> =
        endpoints.sortedBy { if (it.kind == AddressKind.LAN) 0 else 1 }.map { e ->
            val base = e.client.newBuilder()
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(25, TimeUnit.SECONDS)
            if (sessions != null) base.addInterceptor(SessionInterceptor(sessions, e.client, e.base))
            SocketEndpoint(e.kind, e.base, base.build())
        }

    /** Basisadresse, an der zuletzt ein Socket aufging; für Bilder und Medien egal. */
    @Volatile
    private var preferred = 0

    fun url(base: HttpUrl, path: String): HttpUrl {
        val p = if (path.startsWith("/")) path else "/$path"
        val q = p.indexOf('?')
        val b = base.newBuilder().encodedPath("/api/v1" + (if (q >= 0) p.substring(0, q) else p))
        if (q >= 0) b.encodedQuery(p.substring(q + 1))
        return b.build()
    }

    fun execute(build: (HttpUrl) -> Request): Response = connection.execute(build)

    suspend fun <T> request(method: String, path: String, body: RequestBody?, out: KSerializer<T>?): T? = withContext(Dispatchers.IO) {
        connection.execute { base -> Request.Builder().url(url(base, path)).method(method, body).build() }.use { r ->
            r.throwIfError()
            val text = r.body.string()
            if (out == null || text.isBlank()) null else ComputeJson.decodeFromString(out, text)
        }
    }

    suspend inline fun <reified T> get(path: String): T = request("GET", path, null, serializer<T>()) as T

    suspend inline fun <reified B> send(method: String, path: String, body: B) {
        request<Unit>(method, path, json(body), null)
    }

    suspend inline fun <reified B, reified T> call(method: String, path: String, body: B): T =
        request(method, path, json(body), serializer<T>()) as T

    suspend fun post(path: String) {
        request<Unit>("POST", path, EMPTY, null)
    }

    suspend fun delete(path: String) {
        request<Unit>("DELETE", path, null, null)
    }

    /** Antwort als JSON-Baum, für Felder, die von Fall zu Fall anders aussehen. */
    suspend fun tree(method: String, path: String, body: JsonElement? = null): JsonElement? =
        request(method, path, body?.let { json(it) } ?: if (method == "GET" || method == "DELETE") null else EMPTY, JsonElement.serializer())

    /** Lädt Bytes (Bilder, Protokolle). */
    suspend fun bytes(path: String): ByteArray = withContext(Dispatchers.IO) {
        connection.execute { base -> Request.Builder().url(url(base, path)).build() }.use { r ->
            r.throwIfError()
            r.body.bytes()
        }
    }

    /** Lädt Text (Protokolle, XML). */
    suspend fun text(path: String): String = withContext(Dispatchers.IO) {
        connection.execute { base -> Request.Builder().url(url(base, path)).build() }.use { r ->
            r.throwIfError()
            r.body.string()
        }
    }

    /**
     * Erzeugt einen WebSocket ohne ihn schon zu öffnen; der Aufrufer kann die
     * Referenz speichern, bevor [NasSocket.start] Ereignisse auslöst.
     */
    fun createSocket(path: String, events: SocketEvents): NasSocket = NasSocket(this, path, events)

    /**
     * Öffnet einen WebSocket wie das Web (`apiSocket(path)`). Scheitert der
     * Aufbau an einer Adresse, bevor er offen war, kommt die nächste dran.
     * Eine einmal offene Verbindung wird nie von selbst neu aufgebaut: das
     * NAS beendet Konsolen nach der Leerlaufzeit oder mit der Anmeldung.
     */
    fun socket(path: String, events: SocketEvents): NasSocket = createSocket(path, events).also { it.start() }

    /**
     * Reihenfolge der Adressen wie [NasConnection.candidates]: mit laufendem
     * Tunnel zuerst das NAS darin, ohne Tunnel ohne VPN-Adressen.
     */
    internal fun socketOrder(): List<Int> {
        val up = VpnRoute.isUp()
        val vpn = sockets.indices.filter { sockets[it].kind == AddressKind.VPN }
        val base = if (vpn.isEmpty()) {
            sockets.indices.toList()
        } else {
            val rest = sockets.indices.filter { sockets[it].kind != AddressKind.VPN }
            if (up) vpn + rest else rest
        }
        if (base.isEmpty()) return emptyList()
        val tunnelFirst = sockets[base[0]].kind == AddressKind.VPN
        val start = if (tunnelFirst) 0 else base.indexOf(preferred).coerceAtLeast(0)
        return List(base.size) { i -> base[(start + i) % base.size] }
    }

    internal fun socketClient(endpointIndex: Int): Pair<HttpUrl, OkHttpClient>? =
        sockets.getOrNull(endpointIndex)?.let { it.base to it.client }

    internal fun socketOpened(endpointIndex: Int) {
        if (endpointIndex in sockets.indices) preferred = endpointIndex
    }

    companion object {
        val EMPTY: RequestBody = ByteArray(0).toRequestBody(null)
        private val JSON = "application/json".toMediaType()

        inline fun <reified B> json(body: B): RequestBody = jsonOf(TitanJson.encodeToString(serializer<B>(), body))

        fun jsonOf(text: String): RequestBody = text.toRequestBody(JSON)

        fun forPairing(shared: OkHttpClient, pairing: Pairing, sessions: SessionManager): ComputeAccess =
            ComputeAccess(
                Endpoint.forPairing(shared, pairing),
                sessions,
                cacheKey = pairing.mediaScope(sessions.profileId),
                reportsHome = { VpnRoute.owns(pairing) },
            )

        /** Ein Pfadabschnitt wie encodeURIComponent im Web. */
        fun seg(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        /** Ein Wert in der Abfrage. */
        fun q(value: String): String = seg(value)
    }
}

/**
 * JSON wie TitanJson, aber `null` für ein Feld mit Standardwert ergibt den
 * Standardwert: Go schickt leere Listen oft als `null` (nil-Slices).
 */
val ComputeJson: kotlinx.serialization.json.Json = kotlinx.serialization.json.Json(TitanJson) { coerceInputValues = true }

/** Was ein [NasSocket] meldet; alles auf einem Hintergrund-Thread von OkHttp. */
interface SocketEvents {
    fun onOpen() {}
    fun onText(text: String) {}
    fun onBinary(bytes: ByteString) {}

    /**
     * Ende der Verbindung. [opened]: sie war offen (sonst wurde sie abgelehnt).
     * [code]/[reason] aus dem Schließen-Rahmen, 1006 ohne Rahmen (etwa nach der Leerlaufzeit).
     */
    fun onClosed(opened: Boolean, code: Int, reason: String) {}
}

/** Ein WebSocket zum NAS mit Rückfall auf die nächste Adresse beim Aufbau. */
class NasSocket internal constructor(
    private val access: ComputeAccess,
    private val path: String,
    private val events: SocketEvents,
) {
    private val lock = Any()
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    private var attempt = 0

    @Volatile
    private var socket: WebSocket? = null

    @Volatile
    private var opened = false

    @Volatile
    var refusedStatus: Int = 0
        private set

    val isOpen: Boolean get() = opened && !closed.get()

    /** Startet den Verbindungsaufbau genau einmal. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        if (closed.get()) return
        val order = access.socketOrder()
        if (order.isEmpty()) {
            finish(1006, "no address")
            return
        }
        connect(order, 0)
    }

    private fun connect(order: List<Int>, step: Int) {
        if (closed.get()) return
        val endpointIndex = order.getOrNull(step) ?: run {
            finish(1006, "no address")
            return
        }
        val (base, client) = access.socketClient(endpointIndex) ?: run {
            finish(1006, "no address")
            return
        }
        val myAttempt = synchronized(lock) {
            if (closed.get()) return
            ++attempt
        }
        val request = Request.Builder().url(access.url(base, path)).build()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(lock) {
                    if (closed.get() || attempt != myAttempt) {
                        webSocket.cancel()
                        return
                    }
                    socket = webSocket
                }
                opened = true
                access.socketOpened(endpointIndex)
                events.onOpen()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!closed.get()) events.onText(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (!closed.get()) events.onBinary(bytes)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                finish(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                finish(code, reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!opened && !closed.get() && response == null && t is IOException) {
                    // Adresse nicht erreichbar: die nächste versuchen.
                    if (step + 1 < order.size) {
                        connect(order, step + 1)
                        return
                    }
                }
                if (response != null) refusedStatus = response.code
                response?.close()
                finish(1006, t.message.orEmpty())
            }
        })
        var cancelNow = false
        synchronized(lock) {
            if (closed.get()) {
                cancelNow = true
            } else if (attempt == myAttempt) {
                socket = ws
            }
        }
        if (cancelNow) ws.cancel()
    }

    private fun finish(code: Int, reason: String) {
        if (!closed.compareAndSet(false, true)) return
        synchronized(lock) { socket = null }
        events.onClosed(opened, code, reason)
    }

    fun send(bytes: ByteArray): Boolean = !closed.get() && socket?.send(bytes.toByteString()) == true

    fun send(bytes: ByteString): Boolean = !closed.get() && socket?.send(bytes) == true

    fun sendText(text: String): Boolean = !closed.get() && socket?.send(text) == true

    /** Beendet die Verbindung von hier aus; danach kommt kein Ereignis mehr. */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        val ws = synchronized(lock) { socket.also { socket = null } }
        if (opened) ws?.close(1000, null) else ws?.cancel()
    }
}
