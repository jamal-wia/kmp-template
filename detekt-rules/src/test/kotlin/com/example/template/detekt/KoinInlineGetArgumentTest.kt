package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import org.junit.Test

class KoinInlineGetArgumentTest {

    private val rule: KoinInlineGetArgument = KoinInlineGetArgument()

    private fun findings(body: String, imports: String = KOIN_IMPORT): List<Finding> =
        rule.lint("$imports\n${body.trimIndent()}")

    /** Source lines of the reported lookups (1-based; the Koin import is line 1), in source order. */
    private fun reportedLines(body: String, imports: String = KOIN_IMPORT): List<Int> =
        findings(body, imports).map { it.entity.location.source.line }.sorted()

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("KoinInlineGetArgument", rule.issue.id)
    }

    // ── Reported ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `reports each inline lookup passed as an argument`() {
        assertEquals(
            listOf(3, 3),
            reportedLines(
                """
                val m = module {
                    factory { UserRepository(dao = get(), api = get<Api>()) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a positional lookup`() {
        assertEquals(listOf(3), reportedLines("val m = module {\n    factory { Mapper(get()) }\n}"))
    }

    @Test
    fun `reports a lookup that is read through inside an argument`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Client(baseUrl = get<BackendEndpoint>().baseUrl) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup that is read through as the result of the definition`() {
        assertEquals(
            listOf(3, 4),
            reportedLines(
                """
                val m = module {
                    factory { get<SessionManager>().handler }
                    single { get<Settings>().value }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup used as a condition or an operand`() {
        assertEquals(
            listOf(3, 4, 5),
            reportedLines(
                """
                val m = module {
                    factory { if (get<BuildFlags>().isDev) A() else B() }
                    factory { get<Retries>() + 1 }
                    factory { Timeout(millis = base * get<Factor>().value) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports getAll, getOrNull and inject the same way`() {
        assertEquals(
            listOf(3, 3, 3),
            reportedLines(
                """
                val m = module {
                    single { Engine(handlers = getAll(), header = getOrNull(), later = inject()) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup nested in another call's argument`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Outer(inner = Inner(dao = get())) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a qualified lookup passed as an argument and one that builds a qualifier`() {
        assertEquals(
            // Line 4 twice: the qualified lookup itself, and the lookup that builds its qualifier.
            listOf(3, 4, 4),
            reportedLines(
                """
                val m = module {
                    factory { Api(client = get(named("device"))) }
                    factory { Other(client = get(named(get<Names>().device()))) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup inside a lambda nested in the definition`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Poller(session = Session { get<Auth>().token() }) }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup that is a statement in the middle of the body`() {
        assertEquals(
            listOf(4),
            reportedLines(
                """
                val m = module {
                    factory {
                        get<Warm>()
                        Foo()
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports injectOrNull in place and accepts it as a local's initializer`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Foo(later = injectOrNull<Bar>()) }
                    factory {
                        val later: Lazy<Bar>? = injectOrNull()
                        Foo(later = later)
                    }
                }
                """,
            ),
        )
    }

    /**
     * The delegate form of a local is not the initializer the rule allows: the project writes a lazy dependency as
     * `val x: Lazy<T> = inject()`, so `val x by inject()` inside a definition is reported and rewritten.
     */
    @Test
    fun `reports a delegated local, the explicit Lazy initializer is the form`() {
        assertEquals(
            listOf(4),
            reportedLines(
                """
                val m = module {
                    factory {
                        val later: Lazy<Bar> by inject()
                        Foo(later = later)
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup in a member property of an object built inside the definition`() {
        assertEquals(
            listOf(6),
            reportedLines(
                """
                val m = module {
                    factory {
                        Foo(
                            helper = object : Helper {
                                val dep: Dao = get()
                            },
                        )
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup in a definition whose lambda is a parenthesised argument`() {
        assertEquals(
            listOf(3, 4),
            reportedLines(
                """
                val m = module {
                    factory(named("x"), { Foo(dep = get()) })
                    factory(definition = { Foo(dep = get()) })
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup in a definition that is bound with the infix bind and accepts the resolved form`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Foo(dep = get()) } bind Port::class
                    factory {
                        val dep: Dao = get()
                        Foo(dep = dep)
                    } bind Port::class
                }
                """,
            ),
        )
    }

    @Test
    fun `reports a lookup that is only part of a local's initializer`() {
        assertEquals(
            listOf(4, 5),
            reportedLines(
                """
                val m = module {
                    factory {
                        val url: String = get<BackendEndpoint>().baseUrl
                        val flag: Boolean = get<Flags>() == null
                        Api(url, flag)
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `reports inside a definition with a qualifier, a Koin scope block and a Module extension`() {
        assertEquals(
            listOf(3, 5, 9),
            reportedLines(
                """
                val m = module {
                    factory(named("a")) { A(b = get()) }
                    scope(named("s")) {
                        single { C(d = get()) }
                    }
                }
                fun Module.defs() {
                    factory { E(f = get()) }
                }
                """,
            ),
        )
    }

    @Test
    fun `the finding names the lookup and the fix`() {
        val message: String = findings("val m = module {\n    factory { Mapper(dao = get<UserDao>()) }\n}").single().message

        assertEquals(
            "'get<UserDao>()' is used in place. Resolve it into a typed local at the top of the definition " +
                "(`val x: Type = get()`) and use the local.",
            message,
        )
    }

    // ── Not reported ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `accepts every lookup resolved into a typed local`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory {
                        val dao: UserDao = get()
                        val backend: BackendEndpoint = get()
                        val sources: List<Source> = getAll()
                        val later: Lazy<Heavy> = inject()
                        val client: HttpClient = get(named("device"))
                        val header: Header? = getOrNull()
                        UserRepository(dao = dao, baseUrl = backend.baseUrl, sources = sources, later = later)
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts an alias, a lookup that is the whole result of the definition`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { get<UserRepositoryImpl>() }
                    factory(named("a")) {
                        val x: Dep = get()
                        get<Impl>()
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `an alias is allowed only as the definition's own result, not inside a nested lambda`() {
        assertEquals(
            listOf(3),
            reportedLines(
                """
                val m = module {
                    factory { Holder(later = Later { get<Impl>() }) }
                }
                """,
            ),
        )
    }

    @Test
    fun `accepts a definition with no lookups at all`() {
        assertEquals(emptyList(), reportedLines("val m = module {\n    single { Cache(size = 10) }\n}"))
    }

    @Test
    fun `ignores a call named like a lookup that is made on something`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    factory { params ->
                        ListScreen(pageSize = params.getOrNull<Int>() ?: 25, row = rows.get(0), all = this.getAll())
                    }
                }
                """,
            ),
        )
    }

    @Test
    fun `ignores definitions that are not single or factory, and calls outside a definition`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                val m = module {
                    scoped { A(b = get()) }
                    viewModel { C(d = get()) }
                }
                fun build(): Thing = Thing(dep = get())
                """,
            ),
        )
    }

    @Test
    fun `ignores a bare get in a file that imports nothing from Koin`() {
        assertEquals(
            emptyList(),
            reportedLines(
                """
                fun pick(items: List<Int>) = with(items) {
                    single { Holder(value = get()) }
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
