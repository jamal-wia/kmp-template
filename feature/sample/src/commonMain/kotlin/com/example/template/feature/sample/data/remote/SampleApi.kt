package com.example.template.feature.sample.data.remote

import com.example.template.core.network.ApiResult
import com.example.template.core.network.wrap
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

/**
 * The sample feature's endpoints. Every call goes through [wrap], so it returns an [ApiResult] and
 * never throws (except cancellation). Paths are relative: the client's base URL is the backend.
 */
class SampleApi(private val client: HttpClient) {

    suspend fun getItems(): ApiResult<List<SampleItemDto>> = wrap { client.get(ITEMS_PATH) }

    suspend fun setFavorite(id: String, isFavorite: Boolean): ApiResult<Unit> = wrap {
        client.put("$ITEMS_PATH/$id/favorite") {
            contentType(ContentType.Application.Json)
            setBody(FavoriteRequest(isFavorite = isFavorite))
        }
    }

    companion object {
        const val ITEMS_PATH: String = "/samples"
    }
}
