package com.example.template.core.testutils.coroutines

import java.util.concurrent.ConcurrentHashMap

private val warmedUp: MutableSet<String> = ConcurrentHashMap.newKeySet()

/**
 * Runs [warm] the first time it is called for [key] in this JVM, and never again once it has worked.
 *
 * For the first-use cost of a stack (the first composition, an HTTP client, a JSON decoder, a string resource): the
 * first test of a JVM pays it, and when that test also waits under a bound on the real clock the bound can be spent
 * on class loading, which a busy machine stretches. Doing one full round trip here, from a `@BeforeTest`, moves that
 * cost out of the bound; the bound of each test stays what it was. A mitigation: a failure this was meant to prevent
 * was never reproduced, so it is not shown that the first-use cost was its cause.
 *
 * [key] is the stack warmed (not the test class), so two classes that need the same stack pay once. The key is
 * recorded only AFTER [warm] returned: a warm-up that failed is tried again by the next test and fails that one too,
 * instead of being skipped for the rest of the JVM. Put the hang limit on the waits inside [warm], not a short one.
 */
fun warmUpOnce(key: String, warm: () -> Unit) {
    if (key in warmedUp) return
    warm()
    warmedUp += key
}
