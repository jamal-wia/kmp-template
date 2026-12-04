package com.example.template.detekt

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Finding
import io.gitlab.arturbosch.detekt.test.TestConfig
import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class PropertyUsedBeforeDeclarationTest {

    private val rule: PropertyUsedBeforeDeclaration = PropertyUsedBeforeDeclaration()

    /**
     * Names of the properties reported, in source order. Asserted instead of a bare count so a test
     * cannot pass with the right number of findings pointing at the wrong properties.
     */
    private fun reported(code: String, withRule: PropertyUsedBeforeDeclaration = rule): List<String> =
        withRule.lint(code).map { finding: Finding ->
            QUOTED_NAME.find(finding.message)?.groupValues?.get(1)
                ?: error("message does not name a property: ${finding.message}")
        }

    // ── The rule's identity ─────────────────────────────────────────────────────────────────────
    // These bind the rule to detekt.yml and to every baseline entry. Renaming either silently
    // deactivates the rule repo-wide while every behavioural test below still passes.

    @Test
    fun `issue id is the name detekt config and baseline entries key on`() {
        assertEquals("PropertyUsedBeforeDeclaration", rule.issue.id)
    }

    @Test
    fun `finding signature carries the declaration, not just its name`() {
        // Reporting the bare name identifier yields the signature `Test.kt$items`, which as a
        // baseline ID suppresses every future property named `items` in any file of that name.
        val findings: List<Finding> = rule.lint(
            """
            class C {
                init { items.clear() }
                private val items = mutableListOf<String>()
            }
            """.trimIndent(),
        )

        val signature: String = findings.single().entity.signature
        assertTrue(
            signature.contains("private val items = mutableListOf<String>()"),
            "signature must contain the declaration text, was: $signature",
        )
    }

    // ── The crash that motivated the rule ───────────────────────────────────────────────────────

    @Test
    fun `reports the chat list shape - init launches a collector that writes a later property`() {
        // Reduced from ChatListScreenComponent: init calls a private method that launches a
        // collector on a background dispatcher, and the collector writes a field declared below.
        assertEquals(
            listOf("notifications"),
            reported(
                """
                class ChatList(private val scope: CoroutineScope) {
                    init {
                        loadCurrentUserId()
                        observeNotificationsForTheBell()
                        connectChatSocket()
                    }

                    private fun loadCurrentUserId() = Unit
                    private fun connectChatSocket() = Unit

                    private fun observeNotificationsForTheBell() {
                        scope.launch {
                            observeNotifications().collect { latest ->
                                notifications.value = latest
                            }
                        }
                    }

                    private val notifications = MutableValue(emptyList<String>())
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `is silent once the declaration is moved above init`() {
        // The actual fix. This is the regression guard: it must go green precisely when the bug
        // is fixed, and red again if anyone moves the declaration back down.
        assertEquals(
            emptyList(),
            reported(
                """
                class ChatList(private val scope: CoroutineScope) {
                    private val notifications = MutableValue(emptyList<String>())

                    init {
                        observeNotificationsForTheBell()
                    }

                    private fun observeNotificationsForTheBell() {
                        scope.launch {
                            observeNotifications().collect { latest ->
                                notifications.value = latest
                            }
                        }
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    // ── Reads and writes, direct and transitive ─────────────────────────────────────────────────

    @Test
    fun `reports a property read directly in init`() {
        assertEquals(
            listOf("count"),
            reported(
                """
                class C {
                    init { println(count) }
                    private val count = 1
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a write from init, which the declaration then overwrites`() {
        // `retries = 3` runs first, then `= 0` runs and discards it. No crash, wrong value.
        assertEquals(
            listOf("retries"),
            reported(
                """
                class C {
                    init { retries = 3 }
                    private var retries: Int = 0
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `names the zero default for a primitive and null for a reference`() {
        val primitive: String = rule.lint(
            """
            class C {
                init { retries = 3 }
                private var retries: Int = 0
            }
            """.trimIndent(),
        ).single().message
        val reference: String = rule.lint(
            """
            class C {
                init { items.clear() }
                private val items: MutableList<String> = mutableListOf()
            }
            """.trimIndent(),
        ).single().message

        assertTrue(primitive.contains("zero/false"), "was: $primitive")
        assertTrue(reference.contains("null"), "was: $reference")
    }

    @Test
    fun `follows two levels of member function calls`() {
        assertEquals(
            listOf("deep"),
            reported(
                """
                class C {
                    init { first() }
                    private fun first() { second() }
                    private fun second() { deep.touch() }
                    private val deep = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `survives mutually recursive member functions`() {
        // A naive transitive walk would not terminate here.
        assertEquals(
            listOf("late"),
            reported(
                """
                class C {
                    init { ping() }
                    private fun ping() { pong() }
                    private fun pong() { ping(); late.touch() }
                    private val late = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports through a custom getter reached from init`() {
        // Reading `visible` runs its getter, which reaches a field declared even lower.
        assertEquals(
            listOf("backing"),
            reported(
                """
                class C {
                    init { println(visible) }
                    private val visible: Int get() = backing.size
                    private val backing = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a property initializer that reads a property declared below it`() {
        // No init block at all — the hazard is between two property initializers, and here the
        // null is deterministic rather than a race.
        assertEquals(
            listOf("second"),
            reported(
                """
                class C {
                    private val first = second.length
                    private val second = "abc"
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a delegate expression that reads a property declared below it`() {
        assertEquals(
            listOf("seed"),
            reported(
                """
                class C {
                    private val cached by lazyOf(seed)
                    private val seed = "abc"
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports each late property once even when several executors reach it`() {
        assertEquals(
            listOf("shared"),
            reported(
                """
                class C {
                    init { shared.touch() }
                    init { shared.touch() }
                    private val shared = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `judges each init block separately when a property sits between two of them`() {
        // `middle` is below the first init and above the second: late for the first only, and
        // reported once. `top` is above both and must stay silent.
        assertEquals(
            listOf("middle"),
            reported(
                """
                class C {
                    private val top = Holder()
                    init { top.touch(); middle.touch() }
                    private val middle = Holder()
                    init { middle.touch(); top.touch() }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports every late property an init reaches, in source order`() {
        assertEquals(
            listOf("first", "second"),
            reported(
                """
                class C {
                    init { first.touch(); second.touch() }
                    private val first = Holder()
                    private val second = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    // ── Must stay silent: no ordering hazard exists ─────────────────────────────────────────────

    @Test
    fun `ignores a property declared above the init block that uses it`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val ready = Holder()
                    init { ready.touch() }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a lateinit var, which contributes no constructor code`() {
        // The declaration assigns nothing, so its position cannot make an init read stale.
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { later = Holder() }
                    private lateinit var later: Holder
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a getter-only property, which has no backing field`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { println(derived) }
                    private val derived: Int get() = 42
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a property used only from a function init never calls`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { used() }
                    private fun used() = Unit
                    fun onClick() { later.touch() }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a lambda passed to a lifecycle hook, which runs after construction`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val lifecycle: Lifecycle) {
                    init {
                        lifecycle.doOnResume { later.touch() }
                        lifecycle.doOnDestroy { later.release() }
                    }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `still reports a non-lambda argument of a call whose lambda is stored`() {
        // Only the stored lambda is skipped. Anything evaluated to build the call runs now.
        assertEquals(
            listOf("now"),
            reported(
                """
                class C(private val lifecycle: Lifecycle) {
                    init {
                        lifecycle.doOnResume(now.tag) { Unit }
                    }
                    private val now = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a same-named property read off another receiver`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val other: Other) {
                    init { other.items.clear() }
                    private val items = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports a member read through an explicit this qualifier`() {
        assertEquals(
            listOf("items"),
            reported(
                """
                class C {
                    init { this.items.clear() }
                    private val items = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a same-named named argument label`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { build(items = emptyList()) }
                    private fun build(items: List<String>) = Unit
                    private val items = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a local val that shadows the member name`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init {
                        val items = mutableListOf<String>()
                        items.clear()
                    }
                    private val items = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a lambda parameter that shadows the member name`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val source: List<Holder>) {
                    init {
                        source.forEach { later -> later.touch() }
                    }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a for-loop variable that shadows the member name`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val source: List<Holder>) {
                    init {
                        for (later in source) { later.touch() }
                    }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a catch parameter that shadows the member name`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init {
                        try { risky() } catch (later: Throwable) { later.printStackTrace() }
                    }
                    private fun risky() = Unit
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a function parameter that shadows the member name`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { handle(Holder()) }
                    private fun handle(later: Holder) { later.touch() }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a nested class body, which has its own constructor`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { Inner().touch() }

                    private class Inner {
                        fun touch() = Unit
                    }

                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `judges a nested class on its own ordering, not the outer one`() {
        // The outer class is clean; the inner one has the defect and must be reported on its own.
        assertEquals(
            listOf("innerLate"),
            reported(
                """
                class Outer {
                    private val outerFirst = Holder()
                    init { outerFirst.touch() }

                    class Inner {
                        init { innerLate.touch() }
                        private val innerLate = Holder()
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `checks an object declaration the same way as a class`() {
        assertEquals(
            listOf("late"),
            reported(
                """
                object Singleton {
                    init { late.touch() }
                    private val late = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a class with no init block and no early property read`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val a = Holder()
                    private val b = Holder()
                    fun use() { a.touch(); b.touch() }
                }
                """.trimIndent(),
            ),
        )
    }

    // ── Stored lambdas, references and constants — found by running the rule on this codebase ───

    @Test
    fun `ignores a lambda stored by an unrecognised higher-order call`() {
        // The project's `persistedSlice(key, serializer) { … }` shape: the lambda is kept and
        // invoked at save time, long after construction. Every screen component uses it, so
        // following it made the rule fire on nine files at once.
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val restored: Saved? = persistedSlice(key = "k", serializer = ser()) {
                        Saved((_state.value as? Content)?.email)
                    }
                    private val _state = MutableValue<State>(Content(""))
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a lambda stored as a constructor callback`() {
        // A manager's shape: suppliers handed to a collaborator, called back later.
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val gate = PermissionGate(
                        isDeviceOwner = { deviceOwner },
                        onCleared = { lockTask.release() },
                    )
                    private val deviceOwner = false
                    private val lockTask = LockTask()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a member function passed as a callable reference`() {
        // `::finishProvisioning` hands the function over; it is not called during construction.
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val gate = PermissionGate(onCleared = ::finish)
                    private fun finish() { lockTask.release() }
                    private val lockTask = LockTask()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a call on another receiver whose name matches a member`() {
        // `store.isRotOverlayEnabled()` is the store's function, not this class's property.
        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val store: Store) {
                    private val _isRotOverlayEnabled = MutableStateFlow(store.isRotOverlayEnabled())
                    val isRotOverlayEnabled: StateFlow<Boolean> = _isRotOverlayEnabled
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `ignores a const val, which the compiler inlines at every use`() {
        assertEquals(
            emptyList(),
            reported(
                """
                object Tabs {
                    val home = Tab(id = TAB_ID_HOME)
                    private const val TAB_ID_HOME = 1_000_001L
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports through an inline standard-library lambda, which runs in place`() {
        assertEquals(
            listOf("later"),
            reported(
                """
                class C(private val source: List<String>) {
                    init { source.forEach { name -> later.add(name) } }
                    private val later = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `reports through a coroutine builder other than launch`() {
        assertEquals(
            listOf("later"),
            reported(
                """
                class C(private val scope: CoroutineScope) {
                    init { scope.async { later.touch() } }
                    private val later = Holder()
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun `does not follow a lazy delegate, whose lambda runs on first read`() {
        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    private val derived by lazy { later.size }
                    private val later = mutableListOf<String>()
                }
                """.trimIndent(),
            ),
        )
    }

    // ── Configuration ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `a project function added to config is followed into its lambda`() {
        val configured = PropertyUsedBeforeDeclaration(
            TestConfig("immediateLambdaCallees" to listOf("runNow")),
        )

        assertEquals(
            listOf("later"),
            reported(
                """
                class C {
                    init { runNow { later.touch() } }
                    private val later = Holder()
                }
                """.trimIndent(),
                withRule = configured,
            ),
        )
    }

    @Test
    fun `a builder dropped from config is no longer followed`() {
        // Guards against the default list being hard-coded rather than read from config.
        val configured = PropertyUsedBeforeDeclaration(
            TestConfig("immediateLambdaCallees" to listOf("runNow")),
        )

        assertEquals(
            emptyList(),
            reported(
                """
                class C(private val scope: CoroutineScope) {
                    init { scope.launch { later.touch() } }
                    private val later = Holder()
                }
                """.trimIndent(),
                withRule = configured,
            ),
        )
    }

    @Test
    fun `the rule can be switched off through config`() {
        val inactive = PropertyUsedBeforeDeclaration(TestConfig("active" to "false"))

        assertEquals(
            emptyList(),
            reported(
                """
                class C {
                    init { later.touch() }
                    private val later = Holder()
                }
                """.trimIndent(),
                withRule = inactive,
            ),
        )
    }

    private companion object {
        /**
         * First quoted name in a finding's message — the reported property. A message that also
         * names the executor (`… used from the initializer of 'other'`) still yields the property,
         * because that name comes first.
         */
        private val QUOTED_NAME: Regex = Regex("'([^']+)'")
    }
}
