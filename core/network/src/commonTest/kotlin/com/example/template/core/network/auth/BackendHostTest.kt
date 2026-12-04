package com.example.template.core.network.auth

import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendHostTest {

    private fun BackendHost.matchesUrl(url: String): Boolean = matches(Url(url))

    private fun BackendHost.matchesBuilder(url: String): Boolean = matches(URLBuilder(url))

    @Test
    fun `the origin of the base url matches with or without a path`() {
        val host = BackendHost("https://api.test/some/prefix")

        assertTrue(host.matchesUrl("https://api.test"))
        assertTrue(host.matchesUrl("https://api.test/api/v1/me?x=1"))
        assertTrue(host.matchesBuilder("https://api.test/api/v1/me"))
    }

    @Test
    fun `the host is compared without regard to letter case`() {
        assertTrue(BackendHost("HTTPS://API.TEST").matchesUrl("https://api.test/x"))
        assertTrue(BackendHost("https://api.test").matchesBuilder("https://Api.Test/x"))
    }

    @Test
    fun `an unwritten port is the scheme default and equals the same port written out`() {
        val host = BackendHost("https://api.test")

        assertTrue(host.matchesUrl("https://api.test:443/x"))
        assertTrue(host.matchesBuilder("https://api.test:443/x"))
        assertTrue(BackendHost("https://api.test:443").matchesBuilder("https://api.test/x"))
        assertTrue(BackendHost("http://api.test").matchesBuilder("http://api.test:80/x"))
    }

    @Test
    fun `another port of the same host does not match`() {
        val host = BackendHost("http://10.0.2.2:8080")

        assertTrue(host.matchesUrl("http://10.0.2.2:8080/x"))
        assertFalse(host.matchesUrl("http://10.0.2.2:9000/x"))
        assertFalse(host.matchesBuilder("http://10.0.2.2:9000/x"))
        assertFalse(host.matchesBuilder("http://10.0.2.2/x")) // port 80
    }

    @Test
    fun `another host does not match even when the backend name is embedded in it`() {
        val host = BackendHost("https://api.test")

        assertFalse(host.matchesUrl("https://storage.example/x"))
        assertFalse(host.matchesUrl("https://api.test.evil.example/x"))
        assertFalse(host.matchesUrl("https://evilapi.test/x"))
        assertFalse(host.matchesUrl("https://api.test@evil.example/x"))
        assertFalse(host.matchesUrl("https://evil.example/?u=api.test"))
        assertFalse(host.matchesBuilder("https://evil.example/api.test"))
    }

    @Test
    fun `a websocket url on the backend origin is still the backend`() {
        assertTrue(BackendHost("https://api.test").matchesUrl("wss://api.test/ws"))
        assertTrue(BackendHost("http://10.0.2.2:8080").matchesUrl("ws://10.0.2.2:8080/ws"))
    }

    @Test
    fun `a request in clear text does not match a base url that is https`() {
        val host = BackendHost("https://api.test:8443")

        assertFalse(host.matchesUrl("http://api.test:8443/x"))
        assertFalse(host.matchesBuilder("http://api.test:8443/x"))
        assertFalse(BackendHost("http://api.test:8080").matchesUrl("https://api.test:8080/x"))
    }

    @Test
    fun `a base url without a scheme and host is rejected at construction`() {
        // Ktor's parser turns most of these into "localhost", which would match nothing and silently
        // strip the token from every request in the app; the rest it refuses with its own exception type.
        listOf(
            "",
            "api.test",
            "api.test/api",
            "localhost:8080",
            "192.168.1.5:8080",
            "https://",
            "https:///path",
            "//api.test",
            "  ",
        ).forEach { bad ->
            assertFailsWith<IllegalArgumentException>("'$bad' must be rejected") { BackendHost(bad) }
        }
    }

    @Test
    fun `a real localhost base url is accepted and is not confused with the back-fill`() {
        val host = BackendHost("http://localhost:8080")

        assertTrue(host.matchesUrl("http://localhost:8080/api"))
        assertFalse(host.matchesUrl("http://localhost:9000/api"))
        assertFalse(host.matchesUrl("http://127.0.0.1:8080/api"))
    }

    @Test
    fun `surrounding blanks in the base url are ignored like Ktor does`() {
        assertTrue(BackendHost("  http://192.168.1.5:8080 ").matchesUrl("http://192.168.1.5:8080/x"))
    }

    @Test
    fun `an ipv6 base url matches itself and nothing else`() {
        val host = BackendHost("http://[::1]:8080")

        assertTrue(host.matchesUrl("http://[::1]:8080/x"))
        assertFalse(host.matchesUrl("http://[::2]:8080/x"))
    }

    @Test
    fun `isAbsoluteBackendUrl agrees with what the constructor accepts`() {
        listOf("http://10.0.2.2:8080", "https://api.test", " https://api.test ", "http://localhost:8080").forEach {
            assertTrue(BackendHost.isAbsoluteBackendUrl(it), "'$it' must be accepted")
            BackendHost(it) // and must not throw
        }
        listOf("", "  ", "api.test", "localhost:8080", "https://", "//api.test").forEach {
            assertFalse(BackendHost.isAbsoluteBackendUrl(it), "'$it' must be rejected")
        }
    }
}
