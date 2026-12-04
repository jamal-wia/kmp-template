package com.example.template.core.outbox

import com.example.template.core.coroutines.ApplicationScope
import com.example.template.core.platform.ConnectivityObserver
import io.github.jamal_wia.kmptoolkit.uploader.spi.ConstraintProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Work gated on [KEY] runs only while the device is online, and the queue drains again the moment the
 * connection returns. Starts optimistic (`true`): a wrong `true` costs one failed attempt, a wrong
 * `false` would stall the queue.
 */
class NetworkConstraintProvider(
    connectivityObserver: ConnectivityObserver,
    scope: ApplicationScope,
) : ConstraintProvider {

    override val key: String = KEY

    override val satisfied: StateFlow<Boolean> = connectivityObserver.isOnline
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = true)

    companion object {
        const val KEY: String = "network"
    }
}
