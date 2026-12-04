package com.example.template.core.network

import com.example.template.core.logger.TagLogger
import com.example.template.core.network.auth.BackendHost
import com.example.template.core.network.auth.RequestSessionGuard
import com.example.template.core.network.auth.SessionBinding
import com.example.template.core.network.auth.TokenRefreshCoordinator
import com.example.template.core.network.mock.FeatureMockResponder // feature:mock-backend:line
import com.example.template.core.network.mock.buildMockEngine // feature:mock-backend:line
import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.TokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpRequestRetryConfig // feature:request-retry:line
import io.ktor.client.plugins.HttpRequestRetry // feature:request-retry:line
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.header
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.io.IOException // feature:request-retry:line

private val httpLog: TagLogger = TagLogger("Http")

// feature:request-retry:begin
/** Retries after a transport failure; a request is attempted up to `NETWORK_MAX_RETRIES + 1` times. */
internal const val NETWORK_MAX_RETRIES: Int = 3

// feature:request-retry:end
private const val REQUEST_TIMEOUT_MS: Long = 15_000
private const val CONNECT_TIMEOUT_MS: Long = 5_000

/** The platform engine: OkHttp on Android, Darwin (NSURLSession) on iOS. */
expect fun httpClientEngine(block: HttpClientConfig<*>.() -> Unit): HttpClient

/**
 * The app's REST client.
 *
 * - JSON through [AppJson]; `expectSuccess = false`, so [wrap] classifies every answer.
 * - Transport failures are retried with back-off ([retryTransportFailures]). // feature:request-retry:line
 * - The bearer token goes to the backend's own origin only ([BackendHost]), read from [tokenStorage]
 *   per request. A 401 from the backend refreshes once through [tokenRefreshCoordinator] and retries.
 * - Every request is pinned to the session it was sent under ([RequestSessionGuard]): a request of a
 *   user who signed out meanwhile is never re-sent under whoever is signed in now.
 * - [deviceHeaders] go to the backend's own origin only. // feature:device-headers:line
 * - With [AppConfig.isMockEnabled] the client talks to [mockResponders] in process. // feature:mock-backend:line
 */
fun buildHttpClient(
    config: AppConfig,
    tokenStorage: TokenStorage,
    tokenRefreshCoordinator: TokenRefreshCoordinator,
    deviceHeaders: DeviceHeadersProvider, // feature:device-headers:line
    mockResponders: List<FeatureMockResponder>, // feature:mock-backend:line
): HttpClient {
    val configure: HttpClientConfig<*>.() -> Unit = {
        // feature:device-headers:begin
        configureAppClient(config, tokenStorage, tokenRefreshCoordinator, deviceHeaders)
        // feature:device-headers:else
        // configureAppClient(config, tokenStorage, tokenRefreshCoordinator)
        // feature:device-headers:end
    }
    // feature:mock-backend:begin
    return if (config.isMockEnabled) {
        HttpClient(buildMockEngine(mockResponders), configure)
    } else {
        httpClientEngine(configure)
    }
    // feature:mock-backend:else
    // return httpClientEngine(configure)
    // feature:mock-backend:end
}

/**
 * The client [com.example.template.core.network.auth.HttpTokenRefreshApi] refreshes through: JSON,
 * the device headers, // feature:device-headers:line
 * and deliberately no `Auth` plugin, so a refresh can never recurse into itself.
 */
@Suppress("UnusedParameter") // `config` serves the optional device headers and mock backend only
fun buildRefreshHttpClient(
    config: AppConfig,
    deviceHeaders: DeviceHeadersProvider, // feature:device-headers:line
    mockResponders: List<FeatureMockResponder>, // feature:mock-backend:line
): HttpClient {
    val configure: HttpClientConfig<*>.() -> Unit = {
        installDeviceHeaders(deviceHeaders, config.baseUrl) // feature:device-headers:line
        install(ContentNegotiation) { json(AppJson) }
        expectSuccess = false
    }
    // feature:mock-backend:begin
    return if (config.isMockEnabled) {
        HttpClient(buildMockEngine(mockResponders), configure)
    } else {
        httpClientEngine(configure)
    }
    // feature:mock-backend:else
    // return httpClientEngine(configure)
    // feature:mock-backend:end
}

/** Pulled out of [buildHttpClient] so a test applies the same configuration to a `MockEngine` client. */
internal fun HttpClientConfig<*>.configureAppClient(
    config: AppConfig,
    tokenStorage: TokenStorage,
    tokenRefreshCoordinator: TokenRefreshCoordinator,
    deviceHeaders: DeviceHeadersProvider, // feature:device-headers:line
) {
    installDeviceHeaders(deviceHeaders, config.baseUrl) // feature:device-headers:line
    // Which session each request was sent under. The retry and Auth below consult it, and its stamp
    // must be taken before Auth attaches the token.
    val sessions = RequestSessionGuard(tokenStorage)
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        requestTimeoutMillis = REQUEST_TIMEOUT_MS
        connectTimeoutMillis = CONNECT_TIMEOUT_MS
        socketTimeoutMillis = REQUEST_TIMEOUT_MS
    }
    // feature:request-retry:begin
    install(HttpRequestRetry) {
        retryTransportFailures(sessions)
    }
    // feature:request-retry:end
    install(Logging) {
        // Request lines and statuses in debug builds; nothing in release. Bodies are never logged:
        // sign-in and refresh responses carry tokens, and a multipart upload would be buffered whole.
        level = if (config.isDebugBuild) LogLevel.INFO else LogLevel.NONE
        logger = object : Logger {
            override fun log(message: String) {
                httpLog.d { message }
            }
        }
        sanitizeHeader { header -> header == HttpHeaders.Authorization }
    }
    // Built here, at client construction: the base URL is fixed for the process, and an unusable one
    // fails loudly right here instead of silently stripping the token from every request.
    val backendHost = BackendHost(config.baseUrl)
    sessions.installStamp(this)
    install(Auth) {
        // With a single provider Ktor answers ANY 401 by loading the token and re-sending. A foreign
        // host's 401 is not ours to answer, and neither is one of a session that has ended since.
        reAuthorizeOnResponse { response ->
            response.status == HttpStatusCode.Unauthorized &&
                backendHost.matches(response.request.url) &&
                sessions.sessionToReauthorize(response.request.attributes) != null
        }
        bearer {
            // Proactive: the token goes with every request to the backend's own origin.
            sendWithoutRequest { request -> backendHost.matches(request.url) }
            // TokenStorage owns the session. Ktor's default cache would keep the first token for the
            // client's whole life — the next user's first requests would carry the previous user's token.
            cacheTokens = false
            loadTokens {
                tokenStorage.session.value?.let { session: AuthSession ->
                    BearerTokens(session.accessToken, session.refreshToken)
                }
            }
            refreshTokens {
                val requestSession: SessionBinding = sessions.sessionToReauthorize(response.request.attributes)
                    ?: return@refreshTokens null
                // The token THIS request was rejected with, read off the request itself, so a parallel
                // rotation is reused instead of spending the refresh token twice.
                val staleAccessToken: String? =
                    response.request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
                val refreshed: AuthSession? =
                    tokenRefreshCoordinator.refresh(staleAccessToken, expected = requestSession)
                refreshed?.let { session: AuthSession -> BearerTokens(session.accessToken, session.refreshToken) }
            }
        }
    }
    // Innermost: the last check before a request goes on the wire.
    sessions.installWireGuard(this)
    defaultRequest {
        url(config.baseUrl)
        header(HttpHeaders.Accept, ContentType.Application.Json.toString())
    }
    expectSuccess = false
}
// feature:request-retry:begin

/**
 * Retries **transport** failures only — the request never reached the server or no answer came back.
 * They surface as [IOException] on both platforms. HTTP error statuses are not thrown
 * (`expectSuccess = false`), and cancellation is not an IOException.
 *
 * NOTE: Ktor's retry config starts with a response rule that also retries 5xx answers, and only the
 * exception rule is replaced here, so a 5xx is retried too, with the same budget.
 *
 * With [sessions], a request is repeated only while the session it was sent under is still current.
 */
internal fun HttpRequestRetryConfig.retryTransportFailures(sessions: RequestSessionGuard? = null) {
    maxRetries = NETWORK_MAX_RETRIES
    retryOnExceptionIf { request, cause ->
        cause is IOException && (sessions == null || sessions.mayGoOnWire(request))
    }
    exponentialDelay()
}
// feature:request-retry:end
