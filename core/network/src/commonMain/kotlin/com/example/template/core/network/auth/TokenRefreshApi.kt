package com.example.template.core.network.auth

import com.example.template.core.network.storage.AuthSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** The backend's refresh round-trip — the one part of token refresh that depends on the backend's API. */
interface TokenRefreshApi {
    suspend fun refresh(session: AuthSession): RefreshResult
}

/** What a refresh attempt says about the session it was made for. */
sealed interface RefreshResult {
    /** New tokens for the same session. */
    data class Refreshed(val session: AuthSession) : RefreshResult

    /** The backend refused the refresh token (revoked, expired): the session is over. */
    data object Rejected : RefreshResult

    /** No verdict — no network, a 5xx, a 429. The session is kept and the next request tries again. */
    data object Failed : RefreshResult
}

/**
 * The default [TokenRefreshApi]: `POST {baseUrl}/auth/refresh` with `{"refreshToken": "..."}`, answered
 * with `{"accessToken": "...", "refreshToken": "..."}`. Adapt the path and the two DTOs to the backend;
 * the decision rules stay.
 *
 * [client] must be a client WITHOUT the `Auth` plugin, or a refresh would recurse into itself.
 *
 * Only 401 and 403 are a rejection. Anything else — a 5xx, a 429, a proxy error — is transient:
 * signing the user out on a backend blip would end a valid session.
 */
class HttpTokenRefreshApi(
    private val client: HttpClient,
    private val baseUrl: String,
) : TokenRefreshApi {

    override suspend fun refresh(session: AuthSession): RefreshResult = try {
        val response: HttpResponse = client.post("$baseUrl/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(refreshToken = session.refreshToken))
        }
        when {
            response.status.isSuccess() -> {
                val body: RefreshResponse = response.body()
                RefreshResult.Refreshed(
                    session.copy(accessToken = body.accessToken, refreshToken = body.refreshToken),
                )
            }

            response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden ->
                RefreshResult.Rejected

            else -> RefreshResult.Failed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        RefreshResult.Failed
    }
}

@Serializable
internal data class RefreshRequest(val refreshToken: String)

@Serializable
internal data class RefreshResponse(val accessToken: String, val refreshToken: String)
