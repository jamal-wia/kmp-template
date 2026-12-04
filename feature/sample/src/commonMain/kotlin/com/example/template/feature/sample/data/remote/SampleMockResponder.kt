package com.example.template.feature.sample.data.remote

import com.example.template.core.network.mock.FeatureMockResponder
import com.example.template.core.network.mock.respondEmpty
import com.example.template.core.network.mock.respondJson
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod

/**
 * The sample feature's slice of the mock backend: a fixed list, and a favorite endpoint that accepts
 * anything. Lets the app run end to end with no server — turn the mock on in the dev menu.
 */
internal class SampleMockResponder : FeatureMockResponder {

    override fun matches(request: HttpRequestData): Boolean =
        request.url.encodedPath.startsWith(SampleApi.ITEMS_PATH)

    override suspend fun MockRequestHandleScope.respond(request: HttpRequestData): HttpResponseData =
        if (request.method == HttpMethod.Get) respondJson(items) else respondEmpty()

    private val items: List<SampleItemDto> = (1..ITEM_COUNT).map { index: Int ->
        SampleItemDto(
            id = "item-$index",
            title = "Item $index",
            description = "A sample item served by the mock backend. Replace the sample feature with your own.",
        )
    }

    private companion object {
        const val ITEM_COUNT: Int = 20
    }
}
