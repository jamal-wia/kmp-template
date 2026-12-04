package com.example.template.core.testutils

import com.example.template.core.testutils.source.braceBody
import com.example.template.core.testutils.source.memberBody
import com.example.template.core.testutils.source.withoutKotlinComments
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SourceTextTest {

    // ── withoutKotlinComments ───────────────────────────────────────────────────────────────────

    @Test
    fun `a line comment is removed and the newline is kept`() {
        val stripped: String = withoutKotlinComments("val a = 1 // the count\nval b = 2\n")

        assertEquals("val a = 1 \nval b = 2\n", stripped)
    }

    @Test
    fun `a block comment is removed however many lines it spans`() {
        val stripped: String = withoutKotlinComments("a/* one\ntwo */b")

        assertEquals("ab", stripped)
    }

    @Test
    fun `slashes inside a string literal are not a comment opener`() {
        // This is the whole reason the shared stripper is string-aware: the naive
        // `substringBefore("//")` cuts this line in half and the guard then checks nothing.
        val source = """val url = "https://example.com/path" // real comment"""

        val stripped: String = withoutKotlinComments(source)

        assertContains(stripped, "https://example.com/path")
        assertTrue("real comment" !in stripped)
    }

    @Test
    fun `a wildcard MIME pattern inside a string is not a block-comment opener`() {
        val source = "val pattern = \"audio/" + "*\"\nval next = 1\n"

        val stripped: String = withoutKotlinComments(source)

        assertEquals(source, stripped, "nothing in this source is a comment")
    }

    @Test
    fun `an escaped quote does not end the string it is inside`() {
        val source = """val quoted = "say \"hi\" // not a comment" // a comment"""

        val stripped: String = withoutKotlinComments(source)

        assertContains(stripped, """\"hi\" // not a comment""")
        assertTrue(stripped.trimEnd().endsWith("\""), "only the trailing comment should be gone")
    }

    @Test
    fun `a quote character literal does not open a string`() {
        val source = "val q = '\"' // gone\nval kept = 1"

        val stripped: String = withoutKotlinComments(source)

        assertContains(stripped, "val q = '\"'")
        assertContains(stripped, "val kept = 1")
        assertTrue("gone" !in stripped)
    }

    @Test
    fun `an unterminated block comment swallows the rest rather than throwing`() {
        val stripped: String = withoutKotlinComments("keep /* forever")

        assertEquals("keep ", stripped)
    }

    @Test
    fun `empty input stays empty`() {
        assertEquals("", withoutKotlinComments(""))
    }

    @Test
    fun `a line comment before a CRLF line end is removed and the line end becomes LF`() {
        assertEquals("a \nb", withoutKotlinComments("a // c\r\nb"))
    }

    @Test
    fun `a block comment spanning CRLF lines is removed and leaves no carriage return`() {
        val stripped: String = withoutKotlinComments("a/* one\r\ntwo */b\r\nc")

        assertEquals("ab\nc", stripped)
    }

    @Test
    fun `LF text passes through the comment stripper unchanged`() {
        val source = "val a = 1\nval b = \"x\"\n"

        assertEquals(source, withoutKotlinComments(source))
    }

    // ── memberBody ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `memberBody takes the text up to the member's closing brace`() {
        val source = """
            class A {
                fun onCreate() {
                    doThing()
                }

                fun other() {
                    notThis()
                }
            }
        """.trimIndent()

        val body: String = source.memberBody("fun onCreate() {")

        assertContains(body, "doThing()")
        assertTrue("notThis()" !in body)
    }

    @Test
    fun `memberBody refuses a missing marker instead of handing back the whole file`() {
        // The failure this guards: `substringAfter` on an absent marker returns everything, so the
        // guard then checks the entire file and passes — which is worse than no guard at all.
        val failure: IllegalArgumentException = assertFailsWith {
            "class A { }".memberBody("fun gone() {")
        }

        assertContains(failure.message.orEmpty(), "the guard would check the whole file")
    }

    @Test
    fun `memberBody on CRLF text equals the result on LF text and holds no carriage return`() {
        val lf = "class A {\n    fun onCreate() {\n        doThing()\n    }\n\n    fun other() {\n    }\n}\n"
        val crlf: String = lf.replace("\n", "\r\n")

        val fromCrlf: String = crlf.memberBody("fun onCreate() {")

        assertEquals(lf.memberBody("fun onCreate() {"), fromCrlf)
        assertTrue('\r' !in fromCrlf)
    }

    @Test
    fun `memberBody on CRLF text finds a closing brace alone on its line at four spaces`() {
        val crlf = "class A {\r\n    fun f() {\r\n        x()\r\n    }\r\n}\r\n"

        assertEquals("\n        x()", crlf.memberBody("fun f() {"))
    }

    @Test
    fun `memberBody on LF text is unchanged by the normalisation`() {
        val lf = "class A {\n    fun f() {\n        x()\n    }\n}\n"

        assertEquals("\n        x()", lf.memberBody("fun f() {"))
    }

    // ── braceBody ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `braceBody returns the balanced body of a declaration braces included`() {
        val source = "fun a() { one(); if (x) { two() } } fun b() { three() }"

        val body: String = braceBody(source, "fun a()")

        assertEquals("{ one(); if (x) { two() } }", body)
    }

    @Test
    fun `braceBody can drop the braces`() {
        val body: String = braceBody("fun a() { inner() }", "fun a()", includeBraces = false)

        assertEquals(" inner() ", body)
    }

    @Test
    fun `braceBody is not fooled by a nested block`() {
        val source = "fun a() { if (x) { y() } else { z() } }"

        assertEquals("{ if (x) { y() } else { z() } }", braceBody(source, "fun a()"))
    }

    @Test
    fun `braceBody refuses a missing signature`() {
        val failure: IllegalArgumentException = assertFailsWith { braceBody("fun b() {}", "fun a()") }

        assertContains(failure.message.orEmpty(), "\"fun a()\" not found in the source")
    }

    @Test
    fun `braceBody refuses a signature with no opening brace after it`() {
        val failure: IllegalArgumentException = assertFailsWith { braceBody("fun a()", "fun a()") }

        assertContains(failure.message.orEmpty(), "no opening brace")
    }

    @Test
    fun `braceBody reports unbalanced braces rather than returning a truncated body`() {
        val failure: IllegalStateException = assertFailsWith { braceBody("fun a() { if (x) { y() }", "fun a()") }

        assertContains(failure.message.orEmpty(), "unbalanced braces")
    }

    @Test
    fun `braceBody finds the first occurrence of a repeated signature`() {
        val source = "fun a() { first() }\nfun a() { second() }"

        assertEquals("{ first() }", braceBody(source, "fun a()"))
    }

    @Test
    fun `braceBody on CRLF text equals the result on LF text and holds no carriage return`() {
        val lf = "fun a() {\n    one()\n    if (x) {\n        two()\n    }\n}\nfun b() {}\n"
        val crlf: String = lf.replace("\n", "\r\n")

        val fromCrlf: String = braceBody(crlf, "fun a()")

        assertEquals(braceBody(lf, "fun a()"), fromCrlf)
        assertTrue('\r' !in fromCrlf)
    }

    @Test
    fun `braceBody of empty input is refused as a missing signature`() {
        val failure: IllegalArgumentException = assertFailsWith { braceBody("", "fun a()") }

        assertContains(failure.message.orEmpty(), "not found in the source")
    }
}
