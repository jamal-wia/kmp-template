package com.example.template.core.coroutines

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/**
 * The dispatchers business code runs on, injected rather than referenced as `Dispatchers.IO` /
 * `Dispatchers.Default` (detekt's `InjectDispatcher` reports the direct use), so a test substitutes
 * `TestAppDispatchers` from `:core:test-utils` instead of exercising real threads.
 */
interface AppDispatchers {
    val io: CoroutineDispatcher
    val main: CoroutineDispatcher
    val default: CoroutineDispatcher
}

class DefaultAppDispatchers : AppDispatchers {
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val main: CoroutineDispatcher = Dispatchers.Main
    override val default: CoroutineDispatcher = Dispatchers.Default
}
