package io.github.ra5on.titanos.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

private const val ICON_BYTES = 512 * 1024L
private val IMAGE_TYPES = setOf("png", "jpeg", "webp", "gif", "bmp", "svg+xml", "avif", "x-icon", "vnd.microsoft.icon")

/** Keinen NAS-Cookie oder Auth-Interceptor mit einem Katalogbild ins Internet senden. */
private val publicIcons by lazy {
    OkHttpClient.Builder()
        .cookieJar(okhttp3.CookieJar.NO_COOKIES)
        .followRedirects(false)
        .followSslRedirects(false)
        .dns { host ->
            val addrs = Dns.SYSTEM.lookup(host)
            if (addrs.isEmpty() || addrs.any { !publicIconAddress(it) }) throw UnknownHostException(host)
            addrs
        }
        .callTimeout(5, TimeUnit.SECONDS)
        .build()
}

/** Lokale / Geräteadressen ablehnen, auch wenn ein öffentlicher Name darauf auflöst. */
internal fun publicIconAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return false
    val b = address.address.map { it.toInt() and 255 }
    return when (b.size) {
        4 -> b[0] in 1..223 &&
            !(b[0] == 100 && b[1] in 64..127) &&
            !(b[0] == 198 && b[1] in 18..19) &&
            !(b[0] == 192 && b[1] == 0) &&
            !(b[0] == 192 && b[1] == 88 && b[2] == 99)
        // Globale IPv6-Unicast-Adressen, nicht ULA, lokale/Darstellung von IPv4 o. ä.
        16 -> (b[0] and 0xe0) == 0x20 && !(b[0] == 0x20 && b[1] == 0x02)
        else -> false
    }
}

/** Erlaubte Asset-Pfade: nie ein API-Aufruf oder ein Protokollwechsel aus einem Icon-Eintrag. */
internal fun nasIconPath(raw: String): String? {
    if (!raw.startsWith("/") || raw.startsWith("//") || '\\' in raw) return null
    val base = "https://nas.invalid/".toHttpUrlOrNull()!!
    val url = base.resolve(raw) ?: return null
    if (url.host != base.host || !iconTree(url)) return null
    return url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
}

private fun iconTree(url: HttpUrl): Boolean =
    url.fragment == null && (url.encodedPath.startsWith("/icons/") || url.encodedPath.startsWith("/webapps/"))

private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

/** Kleine Bilder für eigene Programme: gepinnter NAS-Client oder öffentlicher HTTPS-Client ohne Anmeldedaten. */
suspend fun NasConnection.appIconBytes(path: String): ByteArray? = withContext(Dispatchers.IO) {
    if (path.isBlank() || path.length > 2048) return@withContext null
    try {
        val relative = nasIconPath(path)
        if (relative != null) {
            val trusted = endpoints.map { it.base }
            execute { base ->
                val resolved = base.resolve(relative)
                require(resolved != null && sameOrigin(base, resolved))
                Request.Builder().url(resolved).build()
            }.use { r ->
                if (trusted.none { sameOrigin(r.request.url, it) }) null else r.iconPayload()
            }
        } else {
            val url = path.toHttpUrlOrNull()?.takeIf {
                it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null &&
                    !it.host.endsWith(".local") && !it.host.endsWith(".internal")
            } ?: return@withContext null
            // OkHttp doesn't invoke DNS for IP literals on every code path; reject literals here.
            if (':' in url.host || url.host.all { it.isDigit() || it == '.' } ||
                endpoints.any { it.base.host == url.host }) return@withContext null
            publicIcons.newCall(Request.Builder().url(url).build()).execute().use { it.iconPayload() }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private fun Response.iconPayload(): ByteArray? {
    if (!isSuccessful || body.contentLength() > ICON_BYTES) return null
    val media = body.contentType() ?: return null
    if (media.type != "image" || media.subtype !in IMAGE_TYPES) return null
    val src = body.source()
    val buffer = Buffer()
    while (buffer.size <= ICON_BYTES) {
        val count = src.read(buffer, minOf(8192L, ICON_BYTES + 1 - buffer.size))
        if (count < 0) return buffer.readByteArray()
    }
    return null
}
