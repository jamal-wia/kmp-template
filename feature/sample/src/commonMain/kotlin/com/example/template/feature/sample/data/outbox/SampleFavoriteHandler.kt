package com.example.template.feature.sample.data.outbox

import com.example.template.core.network.ApiResult
import com.example.template.core.outbox.NetworkConstraintProvider
import com.example.template.core.outbox.OutboxHandler
import com.example.template.feature.sample.data.remote.SampleApi
import io.github.jamal_wia.kmptoolkit.uploader.AttemptContext
import io.github.jamal_wia.kmptoolkit.uploader.AttemptResult
import io.github.jamal_wia.kmptoolkit.uploader.ExponentialBackoffRetryPolicy
import io.github.jamal_wia.kmptoolkit.uploader.GiveUpPolicy
import io.github.jamal_wia.kmptoolkit.uploader.RetryPolicy
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

/** What a queued favorite change carries. Stored with the outbox's JSON — see `OutboxJson`. */
@Serializable
data class SampleFavoritePayload(val itemId: String, val isFavorite: Boolean)

/**
 * Delivers a favorite change to the backend, from the outbox: survives process death, waits for the
 * network, retries with back-off. One item per id ([orderingKey]), so two quick taps reach the server in
 * order. The template has no sign-in, so the sample waits for the network only.
 * Sign-in work adds `SignedInConstraintProvider.KEY` to [constraintKeys]. // feature:signed-in-constraint:line
 *
 * A 4xx means the server will never accept this change (the item is gone): dropping it is right,
 * retrying would loop forever. A 5xx or no connection retries.
 */
class SampleFavoriteHandler(private val api: SampleApi) : OutboxHandler<SampleFavoritePayload> {

    override val type: String = "sample.favorite"
    override val schemaVersion: Int = 1
    override val payloadSerializer: KSerializer<SampleFavoritePayload> = SampleFavoritePayload.serializer()
    override val retryPolicy: RetryPolicy =
        ExponentialBackoffRetryPolicy(giveUp = GiveUpPolicy.ParkAfterAttempts(MAX_ATTEMPTS))
    override val constraintKeys: Set<String> = setOf(NetworkConstraintProvider.KEY)

    override fun orderingKey(payload: SampleFavoritePayload): String = payload.itemId

    override suspend fun execute(context: AttemptContext, payload: SampleFavoritePayload): AttemptResult =
        when (val result: ApiResult<Unit> = api.setFavorite(payload.itemId, payload.isFavorite)) {
            is ApiResult.Success -> AttemptResult.Success
            is ApiResult.NetworkError -> AttemptResult.Retry(result.cause)
            is ApiResult.Failure ->
                if (result.status.value < HttpStatusCode.InternalServerError.value) {
                    AttemptResult.Drop("rejected with ${result.status.value}")
                } else {
                    AttemptResult.Retry()
                }
        }

    private companion object {
        const val MAX_ATTEMPTS: Int = 10
    }
}
