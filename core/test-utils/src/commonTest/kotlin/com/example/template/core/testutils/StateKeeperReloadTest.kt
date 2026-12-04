package com.example.template.core.testutils

import com.example.template.core.testutils.statekeeper.reload
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@Serializable
private data class SavedSlice(val page: Int, val query: String)

private class NotSerializable(val value: Int)

class StateKeeperReloadTest {

    @Test
    fun `a saved slice comes back through a real serialization round trip`() {
        val keeper: StateKeeperDispatcher = StateKeeperDispatcher()
        keeper.register("search", SavedSlice.serializer()) { SavedSlice(page = 12, query = "alpha") }

        val revived: StateKeeperDispatcher = keeper.reload()

        assertEquals(SavedSlice(12, "alpha"), revived.consume("search", SavedSlice.serializer()))
    }

    @Test
    fun `a key that was never saved comes back absent not as a default`() {
        val revived: StateKeeperDispatcher = StateKeeperDispatcher().reload()

        assertNull(revived.consume("missing", SavedSlice.serializer()))
    }

    @Test
    fun `several slices survive one reload independently`() {
        val keeper: StateKeeperDispatcher = StateKeeperDispatcher()
        keeper.register("a", SavedSlice.serializer()) { SavedSlice(1, "one") }
        keeper.register("b", SavedSlice.serializer()) { SavedSlice(2, "two") }

        val revived: StateKeeperDispatcher = keeper.reload()

        assertEquals(SavedSlice(1, "one"), revived.consume("a", SavedSlice.serializer()))
        assertEquals(SavedSlice(2, "two"), revived.consume("b", SavedSlice.serializer()))
    }

    @Test
    fun `consuming a slice twice yields it only once as a real restore does`() {
        val keeper: StateKeeperDispatcher = StateKeeperDispatcher()
        keeper.register("a", SavedSlice.serializer()) { SavedSlice(1, "one") }
        val revived: StateKeeperDispatcher = keeper.reload()

        assertEquals(SavedSlice(1, "one"), revived.consume("a", SavedSlice.serializer()))
        assertNull(revived.consume("a", SavedSlice.serializer()))
    }

    @Test
    fun `the original keeper is not consumed by reloading it`() {
        val keeper: StateKeeperDispatcher = StateKeeperDispatcher()
        keeper.register("a", SavedSlice.serializer()) { SavedSlice(3, "three") }

        keeper.reload()

        assertEquals(SavedSlice(3, "three"), keeper.reload().consume("a", SavedSlice.serializer()))
    }

    @Test
    fun `a slice that cannot really be serialized fails here instead of passing on an in-memory shortcut`() {
        // The whole reason for going through a string: handing `save()` straight into a new
        // dispatcher keeps the objects in memory, so a broken or missing serializer round-trips
        // perfectly and the test claims a process-death guarantee the app does not have.
        val keeper: StateKeeperDispatcher = StateKeeperDispatcher()
        keeper.register("bad", ThrowingSerializer) { NotSerializable(1) }

        // Since kotlinx-serialization 1.12.0 the JSON encoder wraps whatever a serializer throws in a
        // JsonEncodingException, so the exception TYPE is the library's business. What the requirement
        // keeps is that the reload fails loudly and the serializer's own reason stays in the cause chain.
        val failure: Throwable = assertFailsWith<Throwable> { keeper.reload() }
        val reasons: List<Throwable> = generateSequence(failure) { it.cause }.toList()
        val original: Throwable? = reasons.firstOrNull { it is IllegalStateException }
        assertNotNull(original, "the serializer's IllegalStateException is lost from the chain: $reasons")
        assertEquals("this slice has no working serializer", original.message)
    }
}

private object ThrowingSerializer : kotlinx.serialization.KSerializer<NotSerializable> {
    override val descriptor: kotlinx.serialization.descriptors.SerialDescriptor =
        kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "NotSerializable",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: NotSerializable) {
        error("this slice has no working serializer")
    }

    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): NotSerializable =
        error("this slice has no working serializer")
}
