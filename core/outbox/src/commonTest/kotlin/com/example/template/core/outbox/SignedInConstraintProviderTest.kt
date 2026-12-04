package com.example.template.core.outbox

import com.example.template.core.coroutines.ApplicationScope
import com.example.template.core.network.storage.AuthSession
import com.example.template.core.network.storage.KeyValueTokenStorage
import com.example.template.core.network.storage.TokenStorage
import com.example.template.core.testutils.TestAppDispatchers
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignedInConstraintProviderTest {

    @Test
    fun `the constraint follows the stored session`() = runTest {
        val storage: TokenStorage = KeyValueTokenStorage(InMemoryKeyValueStorage())
        val scope = ApplicationScope(TestAppDispatchers(testScheduler))
        val provider = SignedInConstraintProvider(storage, scope)

        assertFalse(provider.satisfied.value)
        storage.save(AuthSession(userId = "u1", accessToken = "a", refreshToken = "r"))
        assertTrue(provider.satisfied.value)
        storage.clear()
        assertFalse(provider.satisfied.value)

        scope.cancel()
    }
}
