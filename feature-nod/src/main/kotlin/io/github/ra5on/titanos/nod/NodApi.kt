package io.github.ra5on.titanos.nod

import io.github.ra5on.titanos.compute.ComputeAccess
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

internal class NodApi(private val nas: ComputeAccess) {
    suspend fun mine(): NodStatus? = nas.get<NodMine>("/nod/mine").nod

    suspend fun open(nod: NodStatus): HttpUrl {
        val origin = requireNotNull(nod.origin())
        val response = nas.request("POST", "/apps/${nod.app}/window", ComputeAccess.EMPTY, NodWindow.serializer())
        return requireNotNull(response?.entry(origin))
    }
}
