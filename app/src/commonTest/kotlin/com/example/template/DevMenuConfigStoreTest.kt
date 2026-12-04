package com.example.template

import com.example.template.devmenu.DevMenuConfigStore
import com.example.template.network.BackendEnvironment
import io.github.jamal_wia.kmptoolkit.storage.testing.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DevMenuConfigStoreTest {

    @Test
    fun `a debug build starts on the default backend`() {
        val store = DevMenuConfigStore(InMemoryKeyValueStorage())

        assertEquals(BackendEnvironment.defaultFor(isDebugBuild = true).url, store.effectiveBaseUrl(isDebugBuild = true))
        assertTrue(store.effectiveMockEnabled(isDebugBuild = true)) // feature:mock-backend:line
    }

    @Test
    fun `a saved choice wins on the next start`() {
        val storage = InMemoryKeyValueStorage()
        DevMenuConfigStore(storage).save(
            baseUrl = "http://192.168.0.10:8080/",
            mockEnabled = false, // feature:mock-backend:line
        )

        val restarted = DevMenuConfigStore(storage)

        assertEquals("http://192.168.0.10:8080", restarted.effectiveBaseUrl(isDebugBuild = true))
        assertFalse(restarted.effectiveMockEnabled(isDebugBuild = true)) // feature:mock-backend:line
    }

    @Test
    fun `an unusable stored address falls back instead of crashing every launch`() {
        val storage = InMemoryKeyValueStorage()
        DevMenuConfigStore(storage).save(
            baseUrl = "not a url",
            mockEnabled = false, // feature:mock-backend:line
        )

        assertEquals(
            BackendEnvironment.defaultFor(isDebugBuild = true).url,
            DevMenuConfigStore(storage).effectiveBaseUrl(isDebugBuild = true),
        )
    }

    @Test
    fun `a release build ignores every override`() {
        val storage = InMemoryKeyValueStorage()
        DevMenuConfigStore(storage).save(
            baseUrl = "http://10.0.2.2:8080",
            mockEnabled = true, // feature:mock-backend:line
        )

        val store = DevMenuConfigStore(storage)

        assertEquals(BackendEnvironment.PRODUCTION.url, store.effectiveBaseUrl(isDebugBuild = false))
        assertFalse(store.effectiveMockEnabled(isDebugBuild = false)) // feature:mock-backend:line
    }

    @Test
    fun `reset returns to the defaults`() {
        val storage = InMemoryKeyValueStorage()
        val store = DevMenuConfigStore(storage)
        store.save(
            baseUrl = "http://10.0.2.2:8080",
            mockEnabled = false, // feature:mock-backend:line
        )

        store.reset()

        assertEquals(BackendEnvironment.defaultFor(isDebugBuild = true).url, store.effectiveBaseUrl(isDebugBuild = true))
        assertTrue(store.effectiveMockEnabled(isDebugBuild = true)) // feature:mock-backend:line
    }
}
