package io.github.ra5on.titanos.net

import io.github.ra5on.titanos.model.ChallengeRequest
import io.github.ra5on.titanos.model.ChallengeResponse
import io.github.ra5on.titanos.model.SessionRequest
import io.github.ra5on.titanos.model.SessionResponse
import io.github.ra5on.titanos.model.SessionUser
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

/** Eine Sitzung des NAS, gesendet als `Cookie: <name>=<token>`. */
data class SessionCookie(val name: String, val token: String) {
    val header: String get() = "$name=$token"

    override fun toString(): String = "SessionCookie(name=$name, token=***)"
}

/**
 * Hält die kurzlebige Sitzung (nur im Speicher) und holt eine neue mit dem
 * Geräteschlüssel: `app/challenge` → unterschreiben → `app/session`.
 * Mehrere gleichzeitige 401 lösen nur eine Erneuerung aus.
 */
class SessionManager(
    private val pairing: () -> Pairing?,
    private val key: DeviceKey,
    val profileId: String = "",
) {
    @Volatile
    private var cookie: SessionCookie? = null

    @Volatile
    var user: SessionUser? = null
        private set

    /** Wird gerufen, wenn das NAS das Gerät nicht mehr kennt (`app_unknown`). */
    @Volatile
    var onDeviceUnknown: (() -> Unit)? = null

    fun current(): SessionCookie? = cookie

    /** Wem die Sitzung gehört (Konto und Gerät der Kopplung), ohne Anfrage; für Zwischenspeicher je Konto. */
    fun owner(): String? = pairing()?.let { "${it.user}\u0000${it.device}" }

    fun forget() {
        cookie = null
        user = null
    }

    /**
     * Holt eine neue Sitzung, außer eine andere Anfrage hat das seit [stale]
     * schon getan; dann gilt deren Sitzung.
     */
    @Synchronized
    fun refresh(stale: SessionCookie?, client: OkHttpClient, base: HttpUrl): SessionCookie {
        val now = cookie
        if (now != null && now != stale) return now
        val p = pairing() ?: throw DeviceUnknownException("not paired")
        try {
            val nonce = client.run(
                Request.Builder().url(base.resolve("/api/v1/app/challenge")!!)
                    .post(jsonBody(ChallengeRequest(p.user, p.device))).build(),
            ).decode<ChallengeResponse>().nonce
            val signature = try {
                key.signBase64(SignatureTexts.session(p.user, p.device, nonce))
            } catch (e: GeneralSecurityException) {
                throw IOException("device key unavailable", e)
            } catch (e: ProviderException) {
                throw IOException("device key unavailable", e)
            }
            val s = client.run(
                Request.Builder().url(base.resolve("/api/v1/app/session")!!)
                    .post(jsonBody(SessionRequest(p.user, p.device, nonce, signature))).build(),
            ).decode<SessionResponse>()
            val fresh = SessionCookie(s.cookie, s.token)
            cookie = fresh
            user = s.user
            return fresh
        } catch (e: DeviceUnknownException) {
            forget()
            onDeviceUnknown?.invoke()
            throw e
        }
    }
}

/**
 * Setzt den Cookie an jede Anfrage und erneuert die Sitzung einmal bei 401.
 * Kopplung und Anmeldung der App (`/api/v1/app/pair/…`, `challenge`,
 * `session`) laufen ohne Sitzung; andere App-Routen wie die Foto-Sicherung
 * (`/api/v1/app/photos/…`) brauchen sie.
 * Nie `Authorization` (dann hielte das NAS es für einen API-Token) und nie `Origin`.
 */
class SessionInterceptor(
    private val sessions: SessionManager,
    private val raw: OkHttpClient,
    private val base: HttpUrl,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder().removeHeader("Authorization").removeHeader("Origin").build()
        if (request.url.encodedPath.isAppLogin()) return chain.proceed(request)
        val first = sessions.current() ?: sessions.refresh(null, raw, base)
        val response = chain.proceed(request.withCookie(first))
        if (response.code != 401 || request.body?.isOneShot() == true || request.body?.isDuplex() == true) return response
        response.close()
        val fresh = sessions.refresh(first, raw, base)
        return chain.proceed(request.withCookie(fresh))
    }

    private fun Request.withCookie(c: SessionCookie): Request = newBuilder().header("Cookie", c.header).build()
}

/**
 * Die Routen, mit denen die App sich koppelt und eine Sitzung holt; sie gehen ohne Cookie.
 * `pair/sibling` (Code für die andere App) und `pair/watch/confirm` (die Uhr
 * bestätigen) brauchen die Sitzung der gekoppelten App.
 */
internal fun String.isAppLogin(): Boolean =
    (startsWith("/api/v1/app/pair/") && this != "/api/v1/app/pair/sibling" && this != "/api/v1/app/pair/watch/confirm") ||
        this == "/api/v1/app/challenge" || this == "/api/v1/app/session"
