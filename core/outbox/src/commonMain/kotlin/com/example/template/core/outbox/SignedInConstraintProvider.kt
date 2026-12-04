package com.example.template.core.outbox

import com.example.template.core.coroutines.ApplicationScope
import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.TokenStorage
import io.github.jamal_wia.kmptoolkit.uploader.spi.ConstraintProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * "A user is signed in" as an outbox constraint — how the uploader library stays free of any session
 * concept. Work gated on [KEY] runs only with a session, and the queue drains again the moment one
 * starts (the flag's `false → true`).
 */
class SignedInConstraintProvider(
    tokenStorage: TokenStorage,
    scope: ApplicationScope,
) : ConstraintProvider {

    override val key: String = KEY

    override val satisfied: StateFlow<Boolean> = tokenStorage.session
        .map { session: AuthSession? -> session != null }
        .stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = tokenStorage.session.value != null)

    companion object {
        const val KEY: String = "signed_in"
    }
}
