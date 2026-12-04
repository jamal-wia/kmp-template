package com.example.template.core.designsystem.component.message

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.template.core.util.UiText
import com.example.template.core.util.resolveString
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * One-off messages a component wants shown — "Saved", "Could not delete". A component owns one bus and
 * [post]s to it; its screen renders them with [ObserveTransientMessages]. Not state: a message shown
 * once is gone, and a rotation does not show it again.
 */
class TransientMessageBus {
    private val messages: MutableSharedFlow<UiText> =
        MutableSharedFlow(extraBufferCapacity = BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val flow: Flow<UiText> = messages.asSharedFlow()

    fun post(message: UiText) {
        messages.tryEmit(message)
    }

    private companion object {
        const val BUFFER: Int = 8
    }
}

/** Shows every message of [bus] in [snackbarHostState], one after another. */
@Composable
fun ObserveTransientMessages(bus: TransientMessageBus, snackbarHostState: SnackbarHostState) {
    LaunchedEffect(bus, snackbarHostState) {
        bus.flow.collect { message: UiText ->
            snackbarHostState.showSnackbar(message.resolveString())
        }
    }
}
