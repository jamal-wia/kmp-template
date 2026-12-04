package com.example.template.core.network.auth

import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.TokenStorage
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpHeaders
import io.ktor.util.AttributeKey
import io.ktor.util.Attributes
import kotlinx.io.IOException

/**
 * Whose session something belongs to: the user and, when the backend reports one, the session id
 * (`sid` — the row a sign-in creates; a refresh rotates the tokens in place and keeps it).
 *
 * A **new** sign-in is a new session even for the same person, so `userId` alone would let a request of
 * the old session be answered by the new one. `sid` is compared whenever both sides have it; without
 * one, `userId` is all that can be compared.
 */
data class SessionBinding(val userId: String, val sid: String?) {

    fun isSameSessionAs(other: SessionBinding): Boolean =
        userId == other.userId && (sid == null || other.sid == null || sid == other.sid)

    companion object {
        fun of(session: AuthSession): SessionBinding = SessionBinding(userId = session.userId, sid = session.sessionId)
    }
}

/**
 * A request was about to go on the wire under a session other than the one it was sent under (the user signed
 * out, or another session started), so it was not sent. An [IOException] so that the retry plugin and
 * `ApiResult` treat it as the failure of a request, not as a bug.
 */
class SessionChangedException : IOException("The session this request was sent under has ended")

/** What a request was sent under; [binding] is `null` when no session was stored at that moment. */
private class RequestSession(val binding: SessionBinding?)

private val RequestSessionKey: AttributeKey<RequestSession> = AttributeKey("AppRequestSession")

/**
 * Pins every request to the session that was current when it was sent, and answers — from the request
 * alone — whether that session is still the current one.
 *
 * Ktor's `Auth` plugin re-sends a request that was answered 401 with whichever token the store holds by
 * then.
 * `HttpRequestRetry` re-sends a failed one as it was. // feature:request-retry:line
 * The plugins do not know that the person who made the request may be gone.
 * The client is a DI singleton whose callers (an uploader, a socket loop) do not live
 * and die with a screen, so cancelling a sign-out's screens does not stop them: the request has to carry
 * its own session and refuse to be re-sent under another.
 *
 * The pin is an attribute of the request builder, which Ktor copies into every re-send of it (a retry,
 * an `Auth` re-send, a redirect hop), so it stays the ORIGINAL session for the whole life of the call.
 */
internal class RequestSessionGuard(private val tokenStorage: TokenStorage) {

    /**
     * Installs the stamp on [config]. Must be installed BEFORE the `Auth` plugin: both stamp in `onRequest`,
     * in installation order, and the pin has to be taken before the token is attached, never after (a
     * pin taken after would name a session whose token the request does not carry).
     */
    fun installStamp(config: HttpClientConfig<*>) {
        val storage: TokenStorage = tokenStorage
        config.install(
            createClientPlugin("AppSessionBinding") {
                onRequest { request, _ ->
                    // A call is stamped once; re-sends copy the stamp, they do not take a new one.
                    if (!request.attributes.contains(RequestSessionKey)) {
                        val binding: SessionBinding? = storage.session.value?.let(SessionBinding::of)
                        request.attributes.put(RequestSessionKey, RequestSession(binding))
                    }
                }
            },
        )
    }

    /**
     * The session a 401 on the request with these [attributes] may be answered under by refreshing and
     * re-sending it — or `null` if it may not: the request was sent with no session (nothing to refresh),
     * or the session it was sent under is no longer the current one and must not be re-sent under
     * whoever is signed in now.
     */
    fun sessionToReauthorize(attributes: Attributes): SessionBinding? {
        val bound: SessionBinding? = attributes.getOrNull(RequestSessionKey)?.binding
        val current: SessionBinding? = tokenStorage.session.value?.let(SessionBinding::of)
        return if (bound != null && current != null && bound.isSameSessionAs(current)) bound else null
    }

    /**
     * May [request] go on the wire — again, if it is a re-send — under the session it was sent under? Only while
     * that session is still the current one.
     *
     * A request sent with no session carries no identity, and repeating it as it was keeps it anonymous: that
     * stays allowed (a request fired before the stored session was restored, or before sign-in, is not to fail
     * because the session appeared during its retry pause). What it must never do is pick an identity up, which
     * is exactly what `Auth`'s re-send does — it attaches the token of whoever is signed in now — so an
     * anonymous request that has grown an `Authorization` header is refused. A request that carries no pin at
     * all — not sent through this client's pipeline — never goes.
     */
    fun mayGoOnWire(request: HttpRequestBuilder): Boolean {
        val stamped: RequestSession = request.attributes.getOrNull(RequestSessionKey) ?: return false
        val current: SessionBinding? = tokenStorage.session.value?.let(SessionBinding::of)
        val bound: SessionBinding? = stamped.binding
        return when {
            bound == null -> current == null || !request.headers.contains(HttpHeaders.Authorization)
            current == null -> false
            else -> bound.isSameSessionAs(current)
        }
    }

    /**
     * The last line: refuses, with [SessionChangedException], to put a request on the wire once the session it was
     * sent under is gone. Must be installed AFTER `Auth` so that it is the innermost hop:
     * it sees every send the plugins outside it make. Likewise after `HttpRequestRetry`. // feature:request-retry:line
     *
     * The checks above decide on a response; this one decides on the request, at the moment it leaves, and covers
     * what they cannot:
     * - `HttpRequestRetry` checks before its back-off pause, // feature:request-retry:line
     *   and sends after it (a pause of several seconds, in // feature:request-retry:line
     *   which the user can sign out and someone else sign in); // feature:request-retry:line
     * - `Auth` skips its refresh step for a request another 401 has just refreshed for and goes straight to
     *   re-sending it, re-reading the token store on the way, where nothing tells it whose request this is.
     */
    fun installWireGuard(config: HttpClientConfig<*>) {
        val guard: RequestSessionGuard = this
        config.install(
            createClientPlugin("AppSessionWireGuard") {
                on(Send) { request ->
                    if (!guard.mayGoOnWire(request)) throw SessionChangedException()
                    proceed(request)
                }
            },
        )
    }
}
