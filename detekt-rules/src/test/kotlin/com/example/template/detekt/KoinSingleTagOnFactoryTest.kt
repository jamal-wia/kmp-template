package com.example.template.detekt

import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import org.junit.Test

class KoinSingleTagOnFactoryTest {

    private val rule: KoinSingleTagOnFactory = KoinSingleTagOnFactory()

    private fun reportedLines(body: String, imports: String = KOIN_IMPORT): List<Int> =
        rule.lint("$imports\n${body.trimIndent()}").map { it.entity.location.source.line }

    @Test
    fun `issue id is the name detekt config keys on`() {
        assertEquals("KoinSingleTagOnFactory", rule.issue.id)
    }

    @Test
    fun `the finding says the class is either a single or the reason is stale`() {
        val message: String = rule.lint(
            "$KOIN_IMPORT\nval m = module {\n    // single: STATE — Keeps `x`.\n    factory { A() }\n}",
        ).single().message

        assertEquals(
            "A `single:` reason stands above this factory: either this class keeps that state or resource and " +
                "must be a single, or the reason is stale — remove it.",
            message,
        )
    }

    @Test
    fun `reports the tag above a factory in every shape of the definition`() {
        assertEquals(
            listOf(4, 6, 8, 10, 12, 14, 16, 18),
            reportedLines(
                """
                val m = module {
                    // single: STATE — Keeps `x`.
                    factory { A() }
                    // single: STATE — Keeps `x`.
                    factory<Api> { B() }
                    // single: STATE — Keeps `x`.
                    factory(named("x")) { C() }
                    // single: STATE — Keeps `x`.
                    factory { D() } bind Api::class
                    // single: STATE — Keeps `x`.
                    factory { E() }.bind(Api::class)
                    // single: STATE — Keeps `x`.
                    factoryOf(::F)
                    // single: STATE — Keeps `x`.
                    factory { G() } binds arrayOf(A::class, B::class)
                    // single: STATE — Keeps `x`.
                    factory {
                        H(get())
                    } bind Api::class
                }
                """,
            ),
        )
    }

    @Test
    fun `reports the tag in a Module extension, a scope block and a KDoc`() {
        assertEquals(
            listOf(4, 9, 14),
            reportedLines(
                """
                fun Module.audio() {
                    // single: RESOURCE — a socket.
                    factory { Player() }
                }
                val m = module {
                    scope(named("session")) {
                        // single: STATE — Keeps `x`.
                        factory { Session() }
                    }
                    /**
                     * single: RESOURCE — a socket
                     */
                    factory { Other() }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a tag that is not the first line of the block - a stale reason is stale anywhere in it`() {
        assertEquals(
            listOf(5),
            reportedLines(
                """
                val m = module {
                    // Not shared: it is rebuilt per screen.
                    // single: STATE — Keeps `x`.
                    factory { A() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a factory with no tag, with a description, or with the tag word elsewhere in a sentence`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { A() }
                    // A factory: nothing here is shared.
                    factory { B() }
                    // Not a single: it keeps nothing.
                    factory { C() }
                    // the word single: appears mid-line
                    factory { D() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag separated from the factory by a blank line, or above a previous statement`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    // single: STATE — Keeps `x`.
                    single { A() }
                    factory { B() }
                    // single: STATE — Keeps `y`.

                    factory { C() }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a tag above a single`() {
        assertEquals(
            emptyList(),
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
    fun `ignores a tag above a factory in a file that imports nothing from Koin, and the collection call`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun build(): Thing = with(items) {
                    // single: STATE — Keeps `x`.
                    factory { A() }
                }
                """,
                imports = "import kotlin.collections.List",
            ),
        )
    }

    private companion object {
        const val KOIN_IMPORT: String = "import org.koin.dsl.module"
    }
}
