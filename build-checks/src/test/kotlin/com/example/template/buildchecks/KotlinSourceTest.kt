package com.example.template.buildchecks

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The comment stripper behind the scans of this module. */
class KotlinSourceTest {

    @Test
    fun `a line comment is blanked and the code before it is kept`() {
        assertEquals("val a = 1       ", stripKotlinComments("val a = 1 // x y"))
    }

    @Test
    fun `a block comment is blanked and keeps its newlines`() {
        val stripped: String = stripKotlinComments("a /* one\ntwo */ b")

        assertEquals(2, stripped.split("\n").size)
        assertFalse("one" in stripped)
        assertTrue(stripped.endsWith(" b"))
    }

    @Test
    fun `block comments nest`() {
        val stripped: String = stripKotlinComments("/* a /* inner */ still */ code")

        assertFalse("inner" in stripped)
        assertFalse("still" in stripped)
        assertTrue("code" in stripped)
    }

    @Test
    fun `a string with slash star does not open a comment`() {
        val text = "val t = \"image/*\"\nval rule = MainDispatcherRule()\n"

        assertEquals(text, stripKotlinComments(text))
    }

    @Test
    fun `a string with two slashes keeps the rest of the line`() {
        val text = "val url = \"http://x\" ; val b = 2"

        assertEquals(text, stripKotlinComments(text))
    }

    @Test
    fun `a raw string and a char literal are left alone`() {
        val text = "val r = \"\"\"a // b /* c\"\"\"\nval c = '\"' ; val d = 1\n"

        assertEquals(text, stripKotlinComments(text))
    }

    @Test
    fun `a mention in a comment is gone`() {
        assertFalse("MainDispatcherRule" in stripKotlinComments("// MainDispatcherRule()\nval x = 1\n/** MainDispatcherRule() */"))
    }
}
