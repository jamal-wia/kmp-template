package com.example.template.core.designsystem

import com.example.template.core.designsystem.component.avatar.initialsOf
import kotlin.test.Test
import kotlin.test.assertEquals

class InitialsTest {

    @Test
    fun `two words give two upper-case letters`() {
        assertEquals("AL", initialsOf("ada lovelace"))
    }

    @Test
    fun `only the first two words count`() {
        assertEquals("JR", initialsOf("John Ronald Reuel Tolkien"))
    }

    @Test
    fun `extra spaces are ignored`() {
        assertEquals("A", initialsOf("   Ada   "))
    }

    @Test
    fun `an empty name shows a question mark`() {
        assertEquals("?", initialsOf("  "))
    }
}
