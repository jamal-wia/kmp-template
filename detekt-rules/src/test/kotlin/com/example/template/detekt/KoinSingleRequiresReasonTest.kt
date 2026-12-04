package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import org.junit.Test

class KoinSingleRequiresReasonTest {

    private val rule: KoinSingleRequiresReason = KoinSingleRequiresReason()

    /**
     * Source lines of the reported singles (1-based, counted in the snippet as written — the Koin
     * import is line 1). Asserted instead of a bare count so a test cannot pass with the right
     * number of findings pointing at the wrong definitions.
     */
    private fun reportedLines(body: String, imports: String = KOIN_IMPORT): List<Int> =
        rule.lint("$imports\n${body.trimIndent()}").map { it.entity.location.source.line }

    private fun messages(body: String): List<String> =
        rule.lint("$KOIN_IMPORT\n${body.trimIndent()}").map { it.message }

    // ── The rule's identity ─────────────────────────────────────────────────────────────────────

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("KoinSingleRequiresReason", rule.issue.id)
    }

    @Test
    fun `finding sends the author to the decision first, then shows the tag with its five reasons`() {
        // The message is what the author acts on. Pinned word for word: it is the only place the criteria are
        // shown, and softening it back to "add a comment" is what made every class stay a single with a description.
        val message: String = rule.lint(
            "$KOIN_IMPORT\nval m = module {\n    single { Mapper() }\n}",
        ).single().message

        assertEquals(
            "This single has no valid reason tag. First decide whether it should be a single at all. A class with " +
                "no state of its own (it only forwards to its dependencies) is a factory; but no state of its own " +
                "does not mean no state inside a library object it wraps, and a library's documented \"one " +
                "instance per process\" is the LIBRARY reason. Keep single only if the instance must be shared, " +
                "and say so as the FIRST line of the comment directly above: " +
                "`// single: <REASON> — <concrete reason>`, where REASON is one of " +
                "STATE (in-memory state every consumer must see; name the member in backticks), " +
                "RESOURCE (an owned platform or native resource or an open connection), " +
                "STARTUP (work that must run once per process), " +
                "EXPENSIVE (a costly build that is safe to share), " +
                "LIBRARY (the library documents one instance per process; quote or cite it). " +
                "The separator is an em dash with a space on each side.",
            message,
        )
    }

    @Test
    fun `a STATE tag without a member gets its own message`() {
        assertEquals(
            listOf(
                "This single is tagged STATE but names no member. Name, in backticks, the member that holds the " +
                    "state (`// single: STATE — Keeps `_fractions` …`). Open the class: if it has no such member " +
                    "(a MutableStateFlow, a Mutex, a cache, a counter), this is a factory.",
            ),
            messages(
                """
                val m = module {
                    // single: STATE — keeps the cache
                    single { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `finding signature is the whole definition, not just the word single`() {
        // A bare `Test.kt${'$'}single` would, as a baseline ID, suppress every single in the file.
        val findings: List<Finding> = rule.lint(
            "$KOIN_IMPORT\nval m = module {\n    single { UserRepositoryImpl(get()) }\n}",
        )

        assertEquals(
            "Test.kt${'$'}single { UserRepositoryImpl(get()) }",
            findings.single().entity.signature,
        )
    }

    @Test
    fun `definitions that differ only in what they bind get different signatures`() {
        // Otherwise one baseline entry would cover both, and adding the second would go unseen.
        val signatures: List<String> = rule.lint(
            "$KOIN_IMPORT\nval m = module {\n" +
                "    single { Impl() } bind A::class\n    single { Impl() } bind B::class\n}",
        ).map { it.entity.signature }

        assertEquals(
            listOf(
                "Test.kt${'$'}single { Impl() } bind A::class",
                "Test.kt${'$'}single { Impl() } bind B::class",
            ),
            signatures,
        )
    }

    // ── Reported: no tag ────────────────────────────────────────────────────────────────────────

    @Test
    fun `reports a single with nothing above it`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    single { UserRepositoryImpl(get()) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports every shape of the definition when nothing is above it`() {
        assertEquals(
            listOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 14, 17, 21),
            reportedLines(
                """
                val m = module {
                    single<Api> { Impl() }
                    single(named("x")) { Impl() }
                    single { Impl() } bind Api::class
                    single { Impl() }.bind(Api::class)
                    singleOf(::Impl)
                    single(createdAtStart = true) { Impl() }
                    single { Impl() } binds arrayOf(A::class, B::class)
                    single { Impl() } withOptions { createdAtStart() }
                    single {
                        Impl(get())
                    } bind Api::class
                    single { Impl() }
                        .bind(Api::class)
                    scope(named("session")) {
                        single { Session() }
                    }
                }
                fun Module.audio() {
                    single { Player() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a descriptive comment - it is the habit this rule exists to stop`() {
        assertEquals(
            listOf(4),
            reportedLines(
                """
                val m = module {
                    // Holds the open socket; a second instance would open a second connection.
                    single { ChatSocket(get()) } bind ChatConnection::class
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a reason that is not one of the five, or not written exactly`() {
        assertEquals(
            listOf(4, 6, 8, 10, 12, 14, 16),
            reportedLines(
                """
                val m = module {
                    // single: OTHER — because
                    single { A() }
                    // single: state — lower case
                    single { B() }
                    // single: SHARED — not on the list
                    single { C() }
                    // single:STATE — no space after the colon
                    single { D() }
                    // Single: STATE — capital S
                    single { E() }
                    // single: STATE
                    single { F() }
                    // single: — nothing
                    single { G() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports another separator - a hyphen, an en dash or a colon - and an empty reason`() {
        assertEquals(
            listOf(4, 6, 8, 10, 12),
            reportedLines(
                """
                val m = module {
                    // single: RESOURCE - owns a socket
                    single { A() }
                    // single: RESOURCE – owns a socket
                    single { B() }
                    // single: RESOURCE: owns a socket
                    single { C() }
                    // single: RESOURCE —
                    single { D() }
                    // single: RESOURCE —    
                    single { E() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a STATE reason that names no member in backticks, or empty backticks`() {
        assertEquals(
            listOf(4, 6, 10),
            reportedLines(
                """
                val m = module {
                    // single: STATE — keeps its cache
                    single { A() }
                    // single: STATE — keeps `` and ` `
                    single { B() }
                    // single: STATE — keeps its cache
                    // and, further down, nothing in backticks either
                    // (only a comma, a colon and parentheses)
                    single { C() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when a blank line separates the tag from the single - that is a section heading`() {
        assertEquals(
            listOf(5),
            reportedLines(
                """
                val m = module {
                    // single: STATE — Keeps `x`.

                    single { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the tag is above the previous statement and not directly above this one`() {
        assertEquals(
            listOf(5),
            reportedLines(
                """
                val m = module {
                    // single: STATE — Keeps `x`.
                    factory { A() }
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the tag is not the first line of the block`() {
        assertEquals(
            listOf(5, 8),
            reportedLines(
                """
                val m = module {
                    // Holds the open socket.
                    // single: RESOURCE — owns the socket
                    single { A() }
                    // see below
                    // single: STATE — Keeps `x`
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the only comment above trails the previous statement`() {
        assertEquals(
            listOf(4),
            reportedLines(
                """
                val m = module {
                    factory { A() } // single: STATE — Keeps `x`
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the comment trails the opening brace`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module { // single: STATE — Keeps `x`
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the comment above is empty, in any comment form`() {
        assertEquals(
            listOf(4, 6, 8),
            reportedLines(
                """
                val m = module {
                    //
                    single { A() }
                    /* */
                    single { B() }
                    /** */
                    single { C() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a trailing comment on the single's own line, and a comment placed inside the lambda`() {
        assertEquals(
            listOf(3, 4),
            reportedLines(
                """
                val m = module {
                    single { A() } // single: STATE — Keeps `x`
                    single {
                        // single: STATE — Keeps `x`
                        B()
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a block comment on the single's own line - above means the line above`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    /* single: RESOURCE — a socket */ single { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a KDoc whose tag is not its first text line`() {
        assertEquals(
            listOf(7),
            reportedLines(
                """
                val m = module {
                    /**
                     * Shared.
                     * single: RESOURCE — owns the socket
                     */
                    single { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a single that does not start its own statement even with a tag above it`() {
        // The comment describes the outer statement, not the definition inside it.
        assertEquals(
            listOf(4, 6, 8, 10, 12, 12, 14),
            reportedLines(
                """
                fun Module.defs(): Any {
                    // single: STATE — Keeps `x`
                    val definition = single { A() }
                    // single: STATE — Keeps `x`
                    register(single { B() })
                    // single: STATE — Keeps `x`
                    holder = single { C() }
                    // single: STATE — Keeps `x`
                    if (debug) single { D() }
                    // single: STATE — Keeps `x`
                    val m = module { single { E() }; single { F() } }
                    // single: STATE — Keeps `x`
                    return single { G() }
                }
                """,
            ),
        )
        assertEquals(
            listOf(3),
            reportedLines(
                """
                // single: STATE — Keeps `x`
                fun Module.last() = single { G() }
                """,
            ),
        )
    }

    @Test
    fun `reports when the stacked lines are only bare comments leading back to a trailing comment`() {
        assertEquals(
            listOf(5),
            reportedLines(
                """
                val m = module {
                    factory { A() } // single: STATE — Keeps `x`
                    //
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports when the gap is a line holding only spaces`() {
        assertEquals(
            listOf(5),
            rule.lint("$KOIN_IMPORT\nval m = module {\n    // single: STATE — Keeps `x`\n    \n    single { A() }\n}")
                .map { it.entity.location.source.line },
        )
    }

    @Test
    fun `known limit - a receiverless collection single in a file that imports Koin is reported`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                fun pick(items: List<Int>): Int = with(items) {
                    single { it > 0 }
                }
                """,
            ),
        )
    }

    // ── Not reported: a valid tag ───────────────────────────────────────────────────────────────

    @Test
    fun `accepts each of the five reasons with a concrete reason`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    // single: STATE — Keeps `_fractions` in memory; the screen and the handler must share it.
                    single { A() }
                    // single: RESOURCE — owns the open socket.
                    single { B() }
                    // single: STARTUP — starts the sweep when it is created.
                    single { C() }
                    // single: EXPENSIVE — building it reads the whole model file.
                    single { D() }
                    // single: LIBRARY — "hold it for the life of the process" (the library's docs).
                    single { E() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag line followed by continuation lines`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    // single: RESOURCE — owns the open socket;
                    // a second instance would open a second connection.
                    single<Api> { A() }
                    // single: STATE — Keeps `_state`,
                    // `_errors` in memory behind a Mutex.
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a STATE member named on a continuation line`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    // single: STATE — the in-memory map of the uploads under way,
                    // held in `activeUploadStartTimes`.
                    single { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag above every shape of the definition`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    // single: RESOURCE — a socket.
                    single<Api> { A() }
                    // single: RESOURCE — a socket.
                    single(named("x")) { B() }
                    // single: RESOURCE — a socket.
                    single { C() } bind Api::class
                    // single: RESOURCE — a socket.
                    single { D() }.bind(Api::class)
                    // single: RESOURCE — a socket.
                    singleOf(::E)
                    // single: STARTUP — runs at start.
                    single(createdAtStart = true) { F() }
                    // single: RESOURCE — a socket.
                    single { G() } binds arrayOf(A::class, B::class)
                    // single: RESOURCE — a socket.
                    single { H() } withOptions { createdAtStart() }
                    // single: RESOURCE — a socket.
                    single {
                        I(get())
                    } bind Api::class
                    // single: RESOURCE — a socket.
                    single { J() }
                        .bind(Api::class)
                    scope(named("session")) {
                        // single: STATE — Keeps `x` for the session.
                        single { Session() }
                    }
                }
                fun Module.audio() {
                    // single: RESOURCE — a socket.
                    single { Player() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a KDoc or a block comment whose first text line is the tag`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    /**
                     * single: RESOURCE — owns the open socket
                     * and says more here.
                     */
                    single { A() }
                    /** single: STARTUP — starts the sweep. */
                    single { B() }
                    /* single: EXPENSIVE — reads the model. */
                    single { C() }
                    /*
                     * single: STATE — Keeps `x`.
                     */
                    single { D() }
                }
                """,
            ),
        )
    }

    @Test
    fun `skips bare comment lines at the top of the block - the tag is the first line with text`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    //
                    // single: RESOURCE — a socket.
                    single { A() }
                    // single: RESOURCE — a socket.
                    //
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag after a blank line and another statement`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { A() }

                    // single: EXPENSIVE — building it reads the model.
                    single { B() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag in a file with Windows line endings`() {
        assertEquals(
            emptyList(),
            rule.lint("$KOIN_IMPORT\r\nval m = module {\r\n    // single: RESOURCE — a socket\r\n    single { A() }\r\n}"),
        )
    }

    // ── Not Koin's single ───────────────────────────────────────────────────────────────────────

    @Test
    fun `ignores factory and the other definitions`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { A() }
                    factory<Api> { A() }
                    scoped { B() }
                    viewModel { C() }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores the collection single, which always has a receiver`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun pick(items: List<Int>, koin: Koin) {
                    items.single()
                    items.single { it > 0 }
                    items?.single { it > 0 }
                    this.single { it > 0 }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores a bare single in a file that imports nothing from Koin`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun pick(items: List<Int>): Int = with(items) {
                    single { it > 0 }
                }
                """,
                imports = "import kotlin.collections.List",
            ),
        )
    }

    @Test
    fun `recognises a Koin file by any org koin import, including a star import`() {
        val body = """
            fun Module.audio() {
                single { Player() }
            }
        """
        assertEquals(listOf(3), reportedLines(body, imports = "import org.koin.core.module.Module"))
        assertEquals(listOf(3), reportedLines(body, imports = "import org.koin.dsl.*"))
        assertEquals(listOf(3), reportedLines(body, imports = "import org.koin.*"))
    }

    @Test
    fun `ignores a file whose import only resembles Koin, and one with no imports`() {
        val body = """
            fun pick(items: List<Int>): Int = with(items) {
                single { it > 0 }
            }
        """
        assertEquals(emptyList(), reportedLines(body, imports = "import org.koinx.Thing"))
        assertEquals(emptyList(), reportedLines(body, imports = ""))
    }

    private companion object {
        const val KOIN_IMPORT: String = "import org.koin.dsl.module"
    }
}
