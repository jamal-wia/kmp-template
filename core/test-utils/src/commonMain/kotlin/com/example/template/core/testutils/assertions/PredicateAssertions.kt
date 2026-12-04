package com.example.template.core.testutils.assertions

import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import kotlin.test.fail

/**
 * Asserts [actual] is a `T`, and returns it as one.
 *
 * `kotlin.test.assertIs` prints the two class names and discards the value — but on
 * `expected <Retry> but was <Drop>` the reader's next question is always *why* it dropped, and the
 * answer was in the value that got thrown away. This prints it.
 *
 * Named `assertIsInstance`, not `assertIs`: a file that still declares its own `assertIs` would
 * silently shadow an imported one of the same name, and the shadow need not mean the same thing. A
 * distinct name makes every migrated call site a visible edit.
 *
 * Carries the same `contract` as the stdlib assertion, so a smart cast after the call still compiles.
 */
@OptIn(ExperimentalContracts::class)
inline fun <reified T> assertIsInstance(actual: Any?, subject: String? = null): T {
    contract { returns() implies (actual is T) }
    if (actual !is T) {
        fail(
            "${subject.subjectPrefix()}expected <${T::class.simpleName}> but was " +
                "<${actual?.let { it::class.simpleName }}>: ${actual.previewValue()}",
        )
    }
    return actual
}

/**
 * Asserts every element of [actual] satisfies [predicate], and on failure names the ones that did not.
 *
 * The verdict is `actual.all(predicate)`, unchanged — **including that an empty [actual] passes**.
 * That vacuous pass is preserved deliberately: several existing `all {}` sites have no non-empty
 * guard, and adding one here would turn a test that cannot fail into one that can, which is a change
 * of verdict rather than a change of message.
 */
inline fun <T> assertAll(actual: Iterable<T>, subject: String? = null, predicate: (T) -> Boolean) {
    if (actual.all(predicate)) return
    val offenders: List<T> = actual.filterNot(predicate)
    fail(
        "${subject.subjectPrefix()}${offenders.size} of ${actual.count()} element(s) did not match: " +
            offenders.previewElements(),
    )
}

/** Asserts at least one element of [actual] satisfies [predicate]. Verdict: `actual.any(predicate)`. */
inline fun <T> assertAny(actual: Iterable<T>, subject: String? = null, predicate: (T) -> Boolean) {
    if (actual.any(predicate)) return
    fail(
        "${subject.subjectPrefix()}no element of ${actual.count()} matched; " +
            "elements: ${actual.previewElements()}",
    )
}

/** Asserts no element of [actual] satisfies [predicate]. Verdict: `actual.none(predicate)`. */
inline fun <T> assertNone(actual: Iterable<T>, subject: String? = null, predicate: (T) -> Boolean) {
    if (actual.none(predicate)) return
    val offenders: List<T> = actual.filter(predicate)
    fail(
        "${subject.subjectPrefix()}expected none of ${actual.count()} element(s) to match, but " +
            "${offenders.size} did: ${offenders.previewElements()}; all elements: ${actual.previewElements()}",
    )
}

/**
 * Asserts [actual] holds at least one `T`, and returns the first one.
 *
 * The verdict is `actual.any { it is T }`; ignoring the return value leaves the assertion exactly as
 * strong as the `assertTrue(list.any { it is Foo })` it replaces.
 */
inline fun <reified T : Any> assertContainsInstance(actual: Iterable<*>, subject: String? = null): T {
    val found: T? = actual.filterIsInstance<T>().firstOrNull()
    return found ?: fail(
        "${subject.subjectPrefix()}expected an element of type <${T::class.simpleName}> but found none " +
            "among ${actual.count()}: ${actual.previewElements()}",
    )
}

/** Asserts [actual] holds no `T`, and on failure says where the offender was. */
inline fun <reified T : Any> assertNoInstance(actual: Iterable<*>, subject: String? = null) {
    val index: Int = actual.indexOfFirst { element: Any? -> element is T }
    if (index < 0) return
    fail(
        "${subject.subjectPrefix()}found ${T::class.simpleName} at index $index: ${actual.previewElements()}",
    )
}
