package com.example.template.core.network.auth

import com.example.template.core.network.storage.AuthSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Which sessions count as "the same one". A new login is a new session even for the same person
 * (new `sid`); a rotation is not (same `sid`); a session saved before the app stored a `sid` has none, and
 * the first rotation gives it one.
 */
class SessionBindingTest {

    @Test
    fun `the same user and the same sid is the same session`() {
        assertTrue(SessionBinding("u1", "s1").isSameSessionAs(SessionBinding("u1", "s1")))
    }

    @Test
    fun `the same user with another sid is another session`() {
        assertFalse(SessionBinding("u1", "s1").isSameSessionAs(SessionBinding("u1", "s2")))
    }

    @Test
    fun `another user is another session even if the sid were the same`() {
        assertFalse(SessionBinding("u1", "s1").isSameSessionAs(SessionBinding("u2", "s1")))
        assertFalse(SessionBinding("u1", null).isSameSessionAs(SessionBinding("u2", null)))
    }

    @Test
    fun `a missing sid on either side falls back to the user id`() {
        assertTrue(SessionBinding("u1", null).isSameSessionAs(SessionBinding("u1", "s1")))
        assertTrue(SessionBinding("u1", "s1").isSameSessionAs(SessionBinding("u1", null)))
        assertTrue(SessionBinding("u1", null).isSameSessionAs(SessionBinding("u1", null)))
    }

    @Test
    fun `the binding of a stored session is its user id and its sid`() {
        val stored = AuthSession(
            userId = "u1",
            accessToken = "a",
            refreshToken = "r",
            sessionId = "s1",
        )

        assertEquals(SessionBinding("u1", "s1"), SessionBinding.of(stored))
        assertEquals(SessionBinding("u1", null), SessionBinding.of(stored.copy(sessionId = null)))
    }
}
