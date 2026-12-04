package io.github.ra5on.titanos.nod

import io.github.ra5on.titanos.compute.ComputeAccess
import io.github.ra5on.titanos.net.*
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant

@Serializable
internal data class NodMine(val nod: NodStatus? = null)

@Serializable
internal data class NodStatus(val state: String = "", val app: String = "", val url: String = "") {
    fun origin(): HttpUrl? = url.toHttpUrlOrNull()?.takeIf {
        state == "running" && app.matches(NodAppName) && it.isHttps &&
            it.host.startsWith("$app.") && it.host.length > app.length + 1 &&
            it.username.isEmpty() && it.password.isEmpty() &&
            it.encodedPath == "/" && it.query == null && it.fragment == null
    }
}

private val NodAppName = Regex("nod-[0-9a-f]{10}")

@Serializable
internal data class NodWindow(val url: String, val expires: String) {
    // Don't hand the pass to a different origin, malformed link, or restored/expired page.
    fun entry(origin: HttpUrl, now: Instant = Instant.now()): HttpUrl? {
        val until = runCatching { Instant.parse(expires) }.getOrNull() ?: return null
        if (!until.isAfter(now)) return null
        return url.toHttpUrlOrNull()?.takeIf {
            it.isHttps && it.host == origin.host && it.port == origin.port &&
                it.username.isEmpty() && it.password.isEmpty() &&
                it.encodedPath == "/.titanos/enter" && it.fragment == null &&
                it.querySize == 1 && !it.queryParameter("t").isNullOrBlank()
        }
    }

    override fun toString(): String = "NodWindow(expires=$expires)"
}

internal class NodApi(private val nas: ComputeAccess, private val pins: List<PinnedAddress> = emptyList()) {
    // The pass belongs to the exact subdomain reported by the authenticated NAS.
    // Never give this separate origin the NAS session interceptor.
    suspend fun verify(base: HttpUrl): PinnedOrigin = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val address = ServerAddress(base.host, base.port)
        if (pins.isEmpty()) {
            // Without a pairing use only system trust. Never accept an SSL error.
            return@withContext PinnedOrigin(base, okhttp3.OkHttpClient.Builder().followRedirects(false).build(), "", true)
        }
        val seen = CertificateProbe.probe(address)
        if (!seen.publiclyValid && pins.none { !it.publicCert && seen.hash.contentEquals(Spki.decode(it.spki)) }) {
            // The app proxy can use its NAS CA instead of the NAS leaf key.
            val bytes = nas.bytes("/certs/ca.crt")
            val cert = java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream())
            val store = java.security.KeyStore.getInstance(java.security.KeyStore.getDefaultType())
            store.load(null, null)
            store.setCertificateEntry("nas", cert)
            val tm = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
            tm.init(store)
            val check = CertificateProbe.probe(address, system = tm.trustManagers.filterIsInstance<javax.net.ssl.X509TrustManager>().first())
            if (!check.publiclyValid || seen.spki != check.spki) throw javax.net.ssl.SSLPeerUnverifiedException("Nod")
        }
        val pa = PinnedAddress(address.server, seen.spki, seen.publiclyValid)
        val client = okhttp3.OkHttpClient.Builder().followRedirects(false).build()
        PinnedOrigin.of(requireNotNull(Endpoint.pinned(client, pa)), pa)
    }

    suspend fun mine(): NodStatus? = nas.get<NodMine>("/nod/mine").nod

    suspend fun open(nod: NodStatus): HttpUrl {
        val origin = requireNotNull(nod.origin())
        val response = nas.request("POST", "/apps/${nod.app}/window", ComputeAccess.EMPTY, NodWindow.serializer())
        return requireNotNull(response?.entry(origin))
    }
}
