# `:core:test-utils` — the domain-free test kit

Everything a test needs that does not know the app's domain: dispatchers, leak checks for coroutines and a fake HTTP
client; the other helpers are listed in the table below. It is a library: nothing here ships in the apps. Tests consume it from their test source
sets, never at run time.

The module is written for the test source sets of other modules. It has its own test suite, which lives in
`commonTest` (all targets) and `androidUnitTest` (the JVM-only parts; Robolectric is on that classpath for the rule).

Why the kit looks the way it does: [`README_FLAKY_TESTS.md`](README_FLAKY_TESTS.md).

## What is here

| Package | Contents |
|---|---|
| root | `TestAppDispatchers` (eager; `detached()`), `queuedAppDispatchers`, `appDispatchersOf`, `trackedAppDispatchers`; `MainDispatcherGuard`; `FakeHttp`: `mockClient { }`, `fixedClient`, `recordRequest` |
| `coroutines` (all targets) | `CoroutineLeakTracker` |
| `coroutines` (all targets) | `SuspendGate`, `CancellationProbe`; `runTestWithGates` with its `TestGates`: a `runTest` that opens every registered gate when the body returns, when it throws and when the test is cancelled by its real-time limit (so a body parked uncancellably on a registered gate fails after the limit instead of hanging; work parked on something NOT registered still hangs and only an outside bound catches it). `register(gate)` takes a `CompletableDeferred` or `SuspendGate`, `onEnd { }` anything else. Every opener runs even when one throws; the first failure is reported, the rest are attached to it, and a failing opener never replaces the failure of the body | <!-- feature:test-gates:line -->
| `coroutines` (all targets) | `withRealTimeout`, `awaitRealCondition` | <!-- feature:real-time-waits:line -->
| `coroutines` (all targets) | `TestScope.ownedScope(dispatcher)`: a scope whose work runs under `advanceUntilIdle()` (unlike `backgroundScope`) and is cancelled when `runTest` ends | <!-- feature:owned-scope:line -->
| `coroutines` (Android unit tests) | Bounded waits on real threads, latches and futures; expiry fails naming what was awaited: `joinOrFail`, `joinAllOrFail` (one deadline for the group), `awaitOrFail`, `getOrFail`, `awaitBlocking`.<br>`awaitBlockedOn(owner)` / `isBlockedOn(owner)`: waits until a thread waits for a lock the given thread holds, read from the JVM's lock-owner bookkeeping (`synchronized` and `ReentrantLock`; a thread parked on a latch does not count). Limit: it proves a lock of that owner, not which one.<br>`cancelAndJoinChildren`: cancels a scope and waits for its coroutines; runs the scheduler for a scope whose own dispatcher is a test dispatcher. Limits: a scope on `Dispatchers.Main` set to a test dispatcher is not recognised, children started after the call are not awaited, and on the Robolectric main thread a child that must end on `Dispatchers.Main` cannot, because the wait does not pump the looper: it fails with the timeout.<br>`closeAfterJoin(scopes) { close }`: the teardown of a test that owns scopes and something they use (a database): joins every scope within ONE shared deadline and runs `close` even when a join fails.<br>`warmUpOnce(key) { }`: a once-per-JVM first-use warm-up for a `@BeforeTest`, recorded only after it worked; a mitigation for the cost of a first use inside a bounded wait, not a proof that this was a failure's cause | <!-- feature:real-time-waits:line -->
| `coroutines` (Android unit tests) | `MainDispatcherRule`: see below |
| `MainDispatcherGuard` | `install()` / `release()` / `releaseAfter(steps)`: owns `Dispatchers.Main` for a test, waits for every coroutine dispatched through it and fails the test that leaked, naming the coroutine and the code that launched it. `MainDispatcherRule` (Android): the same as a JUnit 4 rule for a Robolectric test, plus a `TimeoutRule` (default 120 s, `timeLimitSeconds`) that turns a hung test into a failing one |
| `time` | `FixedClock`, `MovableClock`, `VirtualClock`, `TestScope.virtualClock(...)` | <!-- feature:test-clocks:line -->
| `flow` | `TestScope.recordIn(flow)`: a `FlowRecording` that collects emissions | <!-- feature:flow-recording:line -->
| `network` | `testHttpClient`, `TestJson`, `fakeEngine`, `respondingEngine`, `pairEngine` (each takes `dispatcher`: without it the MockEngine answers on `Dispatchers.IO`, a real thread; pass `StandardTestDispatcher(testScheduler)`), `inertEngine`, `unreachableEngine`, `RequestLog`, `respondJson`, `respondStatus`, `HttpRequestData.bodyText()` | <!-- feature:fake-http-engines:line -->
| `statekeeper` | `StateKeeperDispatcher.reload()`: reloads the Decompose state keeper through its serializers, the path a restored process takes | <!-- feature:state-keeper-reload:line -->
| `assertions` | `assertEmpty`, `assertNotEmpty`, `assertSize`, `singleOrFail`, `assertSorted`, `assertWithin`, `assertAll`, `assertAny`, `assertNone`, `assertIsInstance`, `assertContainsInstance`, text and predicate helpers | <!-- feature:assertion-kit:line -->
| `source` | `repoRoot()`, `readRepoFile(path)`, `kotlinFilesUnder`, `assertSourceContains`, `withoutKotlinComments`, `memberBody`, `braceBody`: the helpers a source-reading test is built from | <!-- feature:source-guard-helpers:line -->

<!-- feature:fake-http-engines:begin -->
`FakeHttp` and the `network` package overlap on purpose and do not duplicate each other: `mockClient { }` builds a
ready client (JSON, base URL) from one handler, which is what a feature's API class test wants; the `network` engines
and `testHttpClient` give the bare engine and the bare client, with a request log and a test dispatcher.
<!-- feature:fake-http-engines:end -->

The `androidMain` source set holds what reads the real file system or uses JUnit 4 or real threads (the `TestRule`s above all):
it compiles for Android only and is reached from the `androidUnitTest` of a consumer, not from `commonTest`.

## Leaked coroutines

A coroutine a test leaves running does not fail its own test: it fails a LATER test in the same JVM fork, usually a
`runTest` that has nothing to do with it (`UncaughtExceptionsBeforeTest`). The leak check makes it fail where it was
made, with the name of the coroutine and the code that launched it.

- **Main, Kotlin tests:** `MainDispatcherGuard`: `install()` in `@BeforeTest`, and `releaseAfter({ destroy components }, ...)`
  in `@AfterTest`; every step runs even when an earlier one throws, and `release` runs last. A coroutine started on
  `Dispatchers.Main` that is still running then fails the test; the leaked coroutines are cancelled first.
- **Main, Robolectric / JUnit 4 tests:** `@get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()`.
  The lowest order is the outermost rule, so the check runs after the unordered compose rule has torn the activity
  and its scopes down. Robolectric offers no teardown hook, so no automatic wiring exists: every Robolectric class declares
  the rule itself (or extends a base class that does), and `RobolectricLeakGuardWiringTest` in `:build-checks` fails the
  build for a class that does not.
- **App scope or any dispatcher:** `CoroutineLeakTracker().wrap(dispatcher)` (or `trackedAppDispatchers(tracker,
  scheduler)` for an `ApplicationScope`), then `tracker.assertNoLeaks("MyTest")` at the end.
- **When the check runs:** the Robolectric rule idles the main looper (no clock is advanced) and only then inspects, so
  a coroutine that was about to finish by itself, for example an IO result already posted back to Main, is not
  reported. A leak that survives `idle()` is a real leak: the owner of the scope fixes it, it is never retried or
  waited for.
- **Fix a reported leak at its cause:** the owner of the coroutine stops it (destroy the Decompose component,
  cancel the scope the test built). Do not cancel from the test just to silence the report unless that is what the
  production owner does on teardown.
- **Limits:** a wrapped test dispatcher is no longer a `TestDispatcher`, so `runTest` does not take its scheduler;
  pass the scheduler to `MainDispatcherGuard.install(scheduler)`, or the dispatcher to `runTest`, when the test needs
  the same virtual time. A coroutine started with `UNDISPATCHED` that never resumes is not seen.

## Dependencies

- Depends on, all as `api` (a consumer that uses these types needs them on its compile path): `:core:coroutines`
  (`AppDispatchers`), kotlin-test, coroutines-test, serialization-json, Ktor client with `MockEngine`, content
  negotiation; Android only: coroutines-android, JUnit 4.
<!-- feature:state-keeper-reload:begin -->
- Also essenty state keeper: `StateKeeperDispatcher.reload()` names the type.
<!-- feature:state-keeper-reload:end -->
<!-- feature:assertion-kit:begin -->
- Also Compose UI: `Dp` in `assertWithin`.
<!-- feature:assertion-kit:end -->
- Deliberately does **not** depend on `:core:network` or any feature (their own tests use this module, so the reverse
  would be a cycle). That is why `FakeHttp` repeats the app's JSON settings.
- Not a production dependency: `kotlinx-coroutines-test` and `MockEngine` must not reach the app.

## How to test

- `./gradlew :core:test-utils:testDebugUnitTest`: this module's own suite (the `commonTest` and `androidUnitTest`
  tests, on the JVM). `./gradlew :core:test-utils:compileTestKotlinIosSimulatorArm64` proves `commonTest` compiles for iOS.
- A change here is also checked by the consumers: `./gradlew testDebugUnitTest`.

## Pitfalls

- **Source sets are not inherited.** `testImplementation` in a module reaches only its `src/test`. A source set that is
  not `src/test` (`commonTest`, `androidUnitTest`) needs this module in its own `dependencies` block.
<!-- feature:source-guard-helpers:begin -->
- **`repoRoot()` reads the real tree.** It walks up from the working directory to the first `settings.gradle.kts`, so it
  resolves to the checkout (or git worktree) the test runs in. A test that fails with "is gone" usually means the file
  moved, not that the test is wrong.
<!-- feature:source-guard-helpers:end -->
- **The JVM-only helpers are in `androidMain`.** The module has no `jvm()` target, so they are visible to Android unit
  tests only.
- **Do not cancel a production scope in a test.** Build a scope of your own with `TestAppDispatchers` instead.
