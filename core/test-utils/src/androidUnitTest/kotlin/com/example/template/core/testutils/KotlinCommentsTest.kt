package com.example.template.core.testutils

import com.example.template.core.testutils.source.withoutKotlinComments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Requirements: comments go, strings stay, and nothing moves. */
class KotlinCommentsTest {

    @Test
    fun aLineComment_isBlanked_andTheCodeBeforeItStays() {
        val result: String = "val x = 1 // AlertDialog(\nval y = 2".withoutKotlinComments()

        assertTrue("val x = 1" in result)
        assertFalse("AlertDialog" in result)
        assertTrue("val y = 2" in result)
    }

    @Test
    fun aSlashesInsideAString_doNotStartAComment() {
        val result: String = "val u = \"https://example.com\"; AlertDialog(x)".withoutKotlinComments()

        assertTrue("AlertDialog(x)" in result, "a call after a URL string was cut away: $result")
        assertTrue("https://example.com" in result)
    }

    @Test
    fun aSlashesInsideARawString_doNotStartAComment() {
        val result: String = "val r = \"\"\"a // b /* c\"\"\"; Popup(y)".withoutKotlinComments()

        assertTrue("Popup(y)" in result)
        assertTrue("a // b /* c" in result)
    }

    @Test
    fun anEscapedQuote_doesNotEndTheString() {
        val result: String = "val s = \"say \\\"// not a comment\\\"\"; Dialog(z)".withoutKotlinComments()

        assertTrue("// not a comment" in result)
        assertTrue("Dialog(z)" in result)
    }

    @Test
    fun aQuoteInACharLiteral_doesNotStartAString() {
        val result: String = "val q = '\"'; Dialog(a) // tail".withoutKotlinComments()

        assertTrue("Dialog(a)" in result)
        assertFalse("tail" in result)
    }

    @Test
    fun aBlockComment_isBlanked_nestedOnesToo_andLineBreaksStay() {
        val source = "a /* one /* two */ still */ b\nc"
        val result: String = source.withoutKotlinComments()

        assertEquals(source.length, result.length)
        assertEquals(source.count { it == '\n' }, result.count { it == '\n' })
        assertTrue(result.startsWith("a "))
        assertTrue(result.contains(" b\nc"))
        assertFalse("one" in result || "two" in result || "still" in result)
    }

    @Test
    fun aKDocWithACodeSample_isGone() {
        val result: String = "/**\n * Use AlertDialog(x) here.\n */\nfun f() = Unit".withoutKotlinComments()

        assertFalse("AlertDialog" in result)
        assertTrue("fun f() = Unit" in result)
    }

    @Test
    fun anUnterminatedString_doesNotLoopOrThrow() {
        assertEquals("val s = \"open", "val s = \"open".withoutKotlinComments())
    }
}
