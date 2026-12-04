package com.example.template.core.network.auth

import io.ktor.http.DEFAULT_PORT
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.isSecure

// Scheme AND a non-empty authority. "https://" alone passes a scheme-only check, and Ktor then
// back-fills the host from its localhost origin — see the require() in BackendHost.
private val SCHEME_AND_AUTHORITY: Regex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://[^/?#]+")

/**
 * The one origin this app's REST client is allowed to hand the user's bearer token — and the device
 * headers — to: the host and port of `AppConfig.baseUrl`.
 *
 * Anything the server (or a redirect) points the client at — a presigned storage link, a document URL
 * on a CDN — must not receive the access token, and that host's own 401 must not drive the
 * refresh-and-retry chain. Scoping by origin, never by path, closes both.
 *
 * - **The port is compared.** A dev backend at `10.0.2.2:8080` and its object store at `10.0.2.2:9000`
 *   share a host, and the store must not get the token. The port is the effective one (`https` = 443
 *   even when not written out), so `wss`/`ws` map like `https`/`http`.
 * - **The scheme's security level is compared** (`http`/`ws` versus `https`/`wss`), so the token is never
 *   offered in clear text to an origin configured as TLS-only. The same origin over `ws`/`wss` stays ours.
 *
 * The base URL is fixed for the process, so this is built once, next to the client.
 * The DEV menu's override only takes effect on the next launch. // feature:dev-menu:line
 */
class BackendHost(baseUrl: String) {

    private val host: String
    private val port: Int
    private val isSecure: Boolean

    init {
        // Ktor's parser needs an absolute URL; handed "backend.example.com" or "" it silently yields
        // "localhost" (URLBuilder.build() back-fills host and protocol from "http://localhost" whenever
        // the parsed host is empty), which would match nothing and quietly strip the token from every
        // request in the app — a total outage with no exception and no log. Checked on the RAW string,
        // before parsing, because the parsed value cannot tell a real localhost from the back-fill.
        // Fail at construction.
        require(isAbsoluteBackendUrl(baseUrl)) {
            "baseUrl must be an absolute URL with a scheme and host (got: '$baseUrl')"
        }
        val parsed: Url = Url(baseUrl.trim())
        host = parsed.host
        port = parsed.port
        isSecure = parsed.protocol.isSecure()
    }

    /** True when [url] points at this app's own backend. */
    fun matches(url: Url): Boolean = matches(url.host, url.port, url.protocol.isSecure())

    /** True when [url] — a request still being built — points at this app's own backend. */
    fun matches(url: URLBuilder): Boolean {
        // Unlike Url.port, URLBuilder.port is what was written (DEFAULT_PORT = 0 when nothing was), so an
        // absolute "https://host/x" would otherwise never equal the effective 443 of the base URL.
        val effectivePort: Int = url.port.takeUnless { it == DEFAULT_PORT } ?: url.protocol.defaultPort
        return matches(url.host, effectivePort, url.protocol.isSecure())
    }

    private fun matches(requestHost: String, requestPort: Int, requestIsSecure: Boolean): Boolean =
        requestHost.equals(host, ignoreCase = true) && requestPort == port && requestIsSecure == isSecure

    companion object {
        /**
         * Whether [baseUrl] is something [BackendHost] accepts — for callers that must not hand it a value
         * that would throw. A free-text override would otherwise crash every start. // feature:dev-menu:line
         * Like Ktor's own parser, ignores surrounding blanks.
         */
        fun isAbsoluteBackendUrl(baseUrl: String): Boolean {
            val trimmed: String = baseUrl.trim()
            return SCHEME_AND_AUTHORITY.containsMatchIn(trimmed) &&
                runCatching { Url(trimmed).host.isNotBlank() }.getOrDefault(false)
        }
    }
}
