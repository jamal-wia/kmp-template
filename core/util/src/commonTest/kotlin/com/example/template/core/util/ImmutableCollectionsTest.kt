package com.example.template.core.util

import kotlin.test.Test
import kotlin.test.assertEquals

class ImmutableCollectionsTest {

    @Test
    fun `add returns a new list and leaves the original untouched`() {
        val original: ImmutableList<Int> = immutableListOf(1, 2)
        val added: ImmutableList<Int> = original.add(3)

        assertEquals(listOf(1, 2), original.toList())
        assertEquals(listOf(1, 2, 3), added.toList())
    }

    @Test
    fun `move reorders and ignores out-of-range indices`() {
        val list: ImmutableList<String> = immutableListOf("a", "b", "c")

        assertEquals(listOf("c", "a", "b"), list.move(fromIndex = 2, toIndex = 0).toList())
        assertEquals(list.toList(), list.move(fromIndex = 5, toIndex = 0).toList())
    }
}
