package com.example.template.core.testutils.network

import io.ktor.client.request.HttpRequestData

/**
 * Everything an engine was asked for, in order.
 *
 * Kept separate from the engine so the two compose: a test that needs a bespoke handler — one that
 * answers differently after the third call, or that holds a request open on a latch — still gets the
 * recording by passing a log to [fakeEngine], instead of giving up the recording or reimplementing it.
 */
class RequestLog {

    private val recorded: MutableList<HttpRequestData> = mutableListOf()

    /** Every request so far, oldest first. A snapshot. */
    val requests: List<HttpRequestData> get() = recorded.toList()

    /** How many requests were made. */
    val size: Int get() = recorded.size

    /** The most recent request, or `null` if there was none. */
    val last: HttpRequestData? get() = recorded.lastOrNull()

    /** The one request that was made. Fails loudly if there were none or more than one. */
    fun single(): HttpRequestData = recorded.single()

    /** Forgets everything recorded so far, so an assertion can talk about "since this point". */
    fun clear() {
        recorded.clear()
    }

    internal fun record(request: HttpRequestData) {
        recorded += request
    }
}
