# Testing

This group is the test tooling of the template: the tags that tests and device scripts use to find screens, the shared
test kit `:core:test-utils`, and the tool that renders Compose code into PNG files without a device. The kit is built
around one idea: a test that leaves work behind, or waits without a bound, must fail in its own run with a message that
names the cause, not hang or fail a random later test of the same JVM.

<a id="test-tags"></a>
## Test tags registry

*Always included.*

`TestTags` (`core/testing/src/commonMain/kotlin/com/example/template/core/testing/TestTags.kt`) is the single source of
`Modifier.testTag(...)` strings. Production screens apply the constants, Robolectric UI tests under `src/test` look
elements up by the same constants, and end-to-end flows find them as resource ids (see "Test tags as resource ids").

How it is organised:

- One nested `object` per screen or component: `Common`, `SampleList`, `SampleDetail`, `Settings`, `DevMenu`.
- Constants are `SCREAMING_SNAKE`, valued `"<screen>_<element>"`, for example `SampleList.ROOT` is `"sample_list_root"`.
- A tag that depends on data is a function: `TestTags.SampleList.item(id)`, `TestTags.Settings.themeOption(key)`,
  `TestTags.DevMenu.backendOption(name)`.
- Never reuse a value across screens. A test that composes several screens at once would find the wrong node.

Use it:

```kotlin
Text(title, modifier = Modifier.testTag(TestTags.SampleDetail.TITLE))

composeTestRule.onNodeWithTag(TestTags.SampleList.item("42")).performClick()
```

When you add a screen, add an object for it here and tag the elements a test needs. Do not write a tag string literal
in a screen or a test.

<a id="test-kit"></a>
## Shared test kit

*Always included.*

`:core:test-utils` (`core/test-utils`) holds the test helpers that know nothing about the app's domain: dispatchers,
leak checks, fake HTTP, clocks, flow recording, assertions and source-reading helpers. It is a library, and nothing in
it ships in the app: `kotlinx-coroutines-test` and Ktor's `MockEngine` must not reach a production source set.

How it is wired:

- The convention plugin for feature modules (`build-logic/src/main/kotlin/convention/FeatureConventionPlugin.kt`) adds
  `implementation(project(":core:test-utils"))` to every feature's `commonTest`. Other modules declare it themselves.
- Source sets are not inherited: `testImplementation` in a module reaches only its `src/test`. A `commonTest` or
  `androidUnitTest` consumer names the module in its own `dependencies` block.
- `commonMain` and `androidMain` of the kit are opted in to `kotlinx.coroutines.ExperimentalCoroutinesApi` in
  `core/test-utils/build.gradle.kts`, so a file naming `TestCoroutineScheduler` or `runTest` needs no `@OptIn`.
- What appears in the kit's signatures is `api`: coroutines-test, kotlin-test, serialization-json, the Ktor client with
  `MockEngine` and content negotiation, and on Android coroutines-android and JUnit 4.
- The kit does not depend on `:core:network` or on any feature, because their own tests use the kit and the reverse
  would be a project cycle. This is why `mockClient` repeats the app's JSON settings.
- `commonMain` holds what compiles for every target. `androidMain` holds what reads the real file system or uses JUnit 4
  or real threads; it is visible to Android unit tests only, because the module has no plain `jvm()` target.
- The module has its own tests in `commonTest` and `androidUnitTest`.

Check it:

```bash
./gradlew :core:test-utils:testDebugUnitTest
./gradlew :core:test-utils:compileTestKotlinIosSimulatorArm64   # proves commonTest compiles for iOS
```

`core/test-utils/README.md` lists every helper by package; `core/test-utils/README_FLAKY_TESTS.md` explains the
classes of flaky test the kit exists to prevent.

<a id="main-dispatcher-guard"></a>
## Main dispatcher guard

*Always included.*

Problem: a bare `Dispatchers.setMain(...)` / `resetMain()` pair protects only the test body. A coroutine still in flight
at `resetMain()` (a request on the mock engine that resumes through `Dispatchers.Main` from an IO thread) touches Main
while the next test rewrites it. The result is `Dispatchers.Main is used concurrently with setting it` or
`UncaughtExceptionsBeforeTest` in an unrelated test. The victim is random; the culprit is the test that leaked.

`MainDispatcherGuard` (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/MainDispatcherGuard.kt`)
owns Main for one test:

- `install(scheduler = null, dispatcher = null)` sets Main to an `UnconfinedTestDispatcher` (on `scheduler` if given, or
  to `dispatcher` if the test brings its own, which must be a `Delay`), wrapped by a `CoroutineLeakTracker`. It first
  runs an empty `runTest` so that an unhandled exception left by an earlier test is reported here. Calling it twice
  without `release()` fails.
- `release(timeout = 10 s)` waits on the real clock for every coroutine dispatched through Main, reports uncaught
  coroutine exceptions, and calls `resetMain()` even when a check fails. A coroutine still running fails the test with
  `N coroutine(s) dispatched through Dispatchers.Main are still running ...`, listing each coroutine and the code that
  launched it. Leaked coroutines are cancelled first so they cannot fail a later test.
- `releaseAfter(step, step, ..., timeout)` is the teardown to write. It runs every step even if one throws, then
  `release()` last, throws the first failure and attaches the rest as suppressed.

```kotlin
private val mainGuard = MainDispatcherGuard()

@BeforeTest fun setUp() = mainGuard.install()

@AfterTest fun tearDown() = mainGuard.releaseAfter({ lifecycle.destroyFromAnyState() }, { stopKoin() })
```

Enforcement: `MainDispatcherSourceGuardTest` in `:build-checks` fails the build when a test source or a kit helper calls
`setMain(` or `resetMain(` anywhere except the guard, its own test and the scan itself.

Limits: a coroutine started with `CoroutineStart.UNDISPATCHED` is recorded only once it first suspends and resumes. The
recorded set is taken when `release` starts. The installed dispatcher is not a `TestDispatcher`, so a `runTest` inside a
guarded test does not share a scheduler with Main; pass the scheduler to `install` when the test advances virtual time.
Fix a reported leak at its owner (destroy the component, cancel the scope), not by cancelling from the test.

<a id="main-dispatcher-rule"></a>
## Robolectric main-thread rule

*Always included.*

`MainDispatcherRule` (`core/test-utils/src/androidMain/kotlin/com/example/template/core/testutils/coroutines/MainDispatcherRule.kt`)
is `MainDispatcherGuard` as a JUnit 4 `TestRule`, for Robolectric tests. Robolectric has no teardown hook that could wire
the guard automatically, so every Robolectric class declares the rule itself.

```kotlin
@get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()
@get:Rule val composeTestRule = createComposeRule()
```

How it works:

- It installs the main looper's handler dispatcher as `Dispatchers.Main` (default), tracked. A lambda
  (`mainDispatcher`) is the constructor parameter because the looper exists only once the test runs.
- After the test it idles the main looper (no clock is advanced), then inspects. A coroutine that was about to finish
  by itself is not reported; one that survives `idle()` is a real leak and fails the test, naming the coroutine and its
  launch site.
- The lowest `order` is the outermost rule, so the check runs after the compose rule has torn down the activity and the
  scopes it owns. A rule without `order` counts as -1.
- It also bounds the test: one that runs longer than `timeLimitSeconds` (default 120) is interrupted and fails with a
  timeout, whatever it blocks on (`runBlocking`, a latch, `Future.get`). It uses Robolectric's `TimeoutRule`, which keeps
  the test on its own thread. A test that ignores interrupts is not ended by it.

Enforcement: `RobolectricLeakGuardWiringTest` in `:build-checks` scans every `.kt` file under any `src` directory. Each
class annotated with the Robolectric runner (plain or parameterized) needs a `@get:Rule` / `@Rule` property initialised
with `MainDispatcherRule(...)`. A mention in a comment or a plain property does not count. The failure message gives the
line to add and says to fix the owner of a coroutine that outlives the test rather than drop the rule.

<a id="coroutine-leak-tracker"></a>
## Coroutine leak tracker

*Always included.*

`CoroutineLeakTracker`
(`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/coroutines/CoroutineLeakTracker.kt`)
finds the coroutines a test leaves running. A leak does not fail its own test; it fails a later one. The tracker makes it
fail where it happened.

How it works: `wrap(dispatcher)` returns a dispatcher that forwards everything to the original and, on the first call
for each coroutine (`isDispatchNeeded` runs when a coroutine starts, also on an eager dispatcher), records its `Job`, its
`CoroutineName` (or the job's class name) and the call stack of that call, with coroutine-library frames filtered out.
`wrapMain(dispatcher)` does the same as a `Dispatchers.Main` replacement; the delegate must be a `Delay`.

API:

- `leaked()`: recorded coroutines still active, outermost first (a coroutine whose parent is also listed is left out).
- `pending()`: every recorded coroutine that has not completed, a cancelled one still winding down included.
- `cancelLeaked()`, `inspect(source)` (cancels and returns a `LeakedCoroutinesError` or `null`) and
  `assertNoLeaks(source)` (throws it). The message reads `N coroutine(s) ... still running when <source> ended` with
  each coroutine and its launch site, and tells you to cancel the owning scope.

```kotlin
val tracker = CoroutineLeakTracker()
val scope = ApplicationScope(trackedAppDispatchers(tracker, testScheduler))
// ... the test ...
scope.cancel()
tracker.assertNoLeaks("MyTest")
```

Limits: a `CoroutineStart.UNDISPATCHED` coroutine is first seen when it resumes after its first suspension, and one that
never resumes is not seen. A coroutine on a dispatcher that was not wrapped is not seen. A wrapped test dispatcher is no
longer a `TestDispatcher`, so `runTest` does not adopt its scheduler. Only active coroutines count as leaks.

<a id="test-dispatchers"></a>
## Test dispatchers

*Always included.*

Production code receives its dispatchers as `AppDispatchers` (from `:core:coroutines`). The kit provides test
implementations in `core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/TestAppDispatchers.kt`:

| Helper | Behaviour |
|---|---|
| `TestAppDispatchers(scheduler)` | `io`, `main` and `default` are one `UnconfinedTestDispatcher`: work runs eagerly and deterministically. Exposes `testDispatcher`. |
| `TestAppDispatchers.detached()` | The same on a scheduler of its own that nothing advances. Work that waits on virtual time never resumes. Only for tests outside `runTest`, or fixtures built before `testScheduler` exists. |
| `queuedAppDispatchers(scheduler)` | All three slots are a `StandardTestDispatcher`: nothing runs until the test advances the scheduler. Use it when ordering is the subject, because eager dispatchers hide ordering bugs. |
| `trackedAppDispatchers(tracker, scheduler)` | Eager like `TestAppDispatchers`, with every coroutine noted by a `CoroutineLeakTracker`. |
| `appDispatchersOf(dispatcher)` | All three slots are the one dispatcher you give, replacing an anonymous `object : AppDispatchers`. |

Inside `runTest`, pass its `testScheduler`: `advanceUntilIdle()`, `runCurrent()` and `advanceTimeBy()` move only that
scheduler, so work on any other one is silently left behind. `detached()` is a named call, not a default argument, so a
detached scheduler is always a visible choice. The tracked dispatchers are wrapped and so are not `TestDispatcher`s.

<a id="fake-http"></a>
## Fake HTTP client

*Always included.*

`FakeHttp.kt` (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/FakeHttp.kt`) builds a Ktor
client over `MockEngine`, configured like the app's client so a feature's API class is tested unchanged.

- `mockClient { request -> respond(...) }`: one handler answers every request. The client installs content negotiation
  with JSON (`ignoreUnknownKeys`, `explicitNulls = false`, `encodeDefaults`, the app's settings repeated here), a default
  request to `TEST_BASE_URL` (`https://test.local`) with `Accept: application/json`, and `expectSuccess = false`.
- `fixedClient(status, body, contentType)`: every request gets the same answer.
- `recordRequest(responseJson = "{}", status = OK) { client -> ... }`: runs the call against a client that answers with
  `responseJson` and returns a `RecordedRequest(path, method, body)`. Mapping tests prove a DTO converts; this proves
  the API class sends it. It fails with `the call under test sent no request` if nothing was sent.

```kotlin
val sent = recordRequest { client -> SampleApi(client).create(NewItem("a")) }
assertEquals("POST", sent.method)
```

For a bare engine with a request log and a test dispatcher, see "Fake HTTP engines" if your project has it.

<a id="test-tags-resource-ids"></a>
## Test tags as resource ids

*Always included.*

`Modifier.testTagsAsResourceId()` (`core/testing/src/commonMain/kotlin/com/example/template/core/testing/TestTagsAsResourceId.kt`)
is an `expect` function. On Android (`TestTagsAsResourceId.android.kt`) it sets `semantics { testTagsAsResourceId = true }`,
so every `testTag` below the node becomes the accessibility resource id that UI Automator, Appium, Maestro and
`scripts/ui.sh` look for. On iOS it returns the modifier unchanged.

Use: it is applied once, at the root of the app content (the `Box` in `ThemedContent` in
`app/src/commonMain/kotlin/com/example/template/App.kt`). A `Dialog` renders in its own window, so its content needs the
modifier applied again inside it.

```bash
./scripts/ui.sh find sample_list_root      # by resource id (exact) or text (substring)
./scripts/ui.sh tap_id sample_list_settings_button
```

`scripts/ui.sh` is an adb helper (`dump`, `shot`, `find`, `tap_id`, `tap_text`, `tap_xy`, `type`, `clear_field`, `back`,
`restart_app`) that works in real device pixels from the uiautomator bounds.

Limit: this mechanism is separable in principle, but its marking was not finished and verified, so it stays in every
project.

<!-- feature:test-gates:begin -->
<a id="test-gates"></a>
## Test gates

*Optional — `test-gates`.*

Problem: the two questions a test asks about work in flight ("has it started?" and "what happens if something else
occurs while it is running?") need the work to stop at an observable point. A `delay` cannot answer them: virtual time
skips it, real time is slow and racy.

Files: `core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/coroutines/Gates.kt` and `TestGates.kt`.

- `SuspendGate`: the code under test calls `pass()`, which announces arrival and waits. The test calls
  `awaitEntered()` to know the code is inside, does what it wants to check, then `open()`. `isEntered` and `isOpen`
  expose the state; `pass()` may be called repeatedly, all callers wait for the same `open()`.
- `CancellationProbe`: `track { ... }` runs a block and counts which end it reached, then rethrows unchanged.
  Counters: `started`, `completed`, `cancelled`, `failed`, plus `wasCancelled` and `isRunning`. They are atomics, not a
  `Mutex`, because a lock would throw in an already-cancelled coroutine, which is exactly where the probe is used.
- `runTestWithGates(timeout = 20 s) { gates -> ... }`: a `runTest` that opens every registered gate when the body
  returns, when it throws, and when the test is cancelled by its time limit. Register with `gates.register(gate)` (a
  `CompletableDeferred<Unit>` or a `SuspendGate`) or `gates.onEnd { ... }` for anything else (a latch, a flag). Every
  opener runs even if one throws; the first failure is reported and the rest are attached; a failing opener never
  replaces the body's failure.

```kotlin
@Test
fun leavingTheScreenCancelsRefresh() = runTestWithGates { gates ->
    val gate = gates.register(SuspendGate())
    val job = launch { repository.refresh { gate.pass() } }
    gate.awaitEntered()
    component.onLeaveScreen()
    gate.open()
    job.join()
}
```

Why it exists: code parked uncancellably on a gate (`withContext(NonCancellable) { gate.await() }`) cannot be cancelled
by `runTest`. If an assertion fails first, a plain `runTest` waits forever, the failure is never reported and the build
queue stays blocked. Opening the gates on cancellation lets the parked work end, and `runTest` then reports its normal
time-limit failure.

Limits: work parked uncancellably on something that is not registered still hangs; only an outside bound (a JUnit
timeout, a watchdog around Gradle) catches it. On the success path parked work is released silently, so a test that
never opened its gate passes; assert on the state that matters.

Without it: a project created without it has no gate, probe or hang-proof `runTest` for tests of in-flight work.

<!-- feature:test-gates:end -->

<!-- feature:real-time-waits:begin -->
<a id="real-time-waits"></a>
## Real-time waits and thread joins

*Optional — `real-time-waits`.*

For the cases where a test must wait on something outside the coroutine test machinery (a real thread, a latch, a
platform callback), these helpers wait on the real clock with a bound and fail naming what they waited for. Code that
merely suspends belongs in virtual time.

`commonMain`, file `coroutines/RealTime.kt`:

- `withRealTimeout(timeout) { ... }`: runs the block on `Dispatchers.Default` so the timeout is real even inside
  `runTest`, where a plain `withTimeout` is virtual and fires while a real thread is still starting. Throws
  `TimeoutCancellationException` like `withTimeout`.
- `awaitRealCondition(timeout = 5 s, poll = 10 ms, description) { condition }`: polls against a monotonic deadline and
  fails with `AssertionError("timed out after <timeout> waiting for <description>")`.

`androidMain` (reachable from `androidUnitTest` only), under `coroutines/`:

- `ThreadJoins.kt`: `Thread.joinOrFail`, `Iterable<Thread>.joinAllOrFail` (one deadline for the whole group),
  `CountDownLatch.awaitOrFail`, `Future.getOrFail` (a failure inside the task is rethrown as its own cause),
  `Thread.isBlockedOn(owner)` and `Thread.awaitBlockedOn(owner)`. The last two read the JVM's lock-owner bookkeeping
  (`synchronized` and `ReentrantLock`) by reflection. They prove the thread waits for a lock that owner holds, not which
  one; a thread parked on a latch does not count.
- `AwaitBlocking.kt`: `awaitBlocking(...)`, the non-suspending counterpart of `awaitRealCondition` for tests that are
  not coroutine tests. Do not use it inside `runTest`: nothing advances virtual time while the thread is parked.
- `ScopeTeardown.kt`: `CoroutineScope.cancelAndJoinChildren(timeout = 10 s)` cancels a scope and waits for its
  coroutines, running the scheduler for a scope on a test dispatcher. `closeAfterJoin(scopes) { close }` joins every
  scope within one shared deadline and runs `close` even when a join fails (for example before closing an in-memory
  database that the coroutines use). The first failure is rethrown after `close` ran.
- `WarmUpOnce.kt`: `warmUpOnce(key) { ... }` runs a first-use warm-up once per JVM from a `@BeforeTest`, recorded only
  after it worked, so a failed warm-up is tried again.

Limits: `withRealTimeout` and `awaitRealCondition` run on a background thread and are not for Robolectric
looper-affine work. `cancelAndJoinChildren` does not pump the Robolectric main looper, so a child that must end on
`Dispatchers.Main` fails with the timeout; it does not recognise a scope on `Dispatchers.Main` set to a test dispatcher,
awaits only children that exist when it is called, and cannot end a child whose cleanup needs virtual time.
`warmUpOnce` is a mitigation for first-use cost inside a bounded wait, not proof of that cost being a failure's cause.

Without it: a project created without it has no bounded real-time waits or thread joins; tests would use unbounded
`Thread.join()` or `Future.get()`.

<!-- feature:real-time-waits:end -->

<!-- feature:owned-scope:begin -->
<a id="owned-scope"></a>
## Test-owned scope

*Optional — `owned-scope`.*

`TestScope.ownedScope(dispatcher)` (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/coroutines/OwnedScope.kt`)
returns a scope for the long-lived work of the code under test. `runTest` cancels it when the body ends, so it cannot
leak into the next test of the fork.

The difference from `backgroundScope` is what `advanceUntilIdle()` does. Work in `backgroundScope` is not waited for, so
a `delay` in it never runs under `advanceUntilIdle()`. Work in an owned scope counts as foreground and runs under
`advanceUntilIdle()`, `advanceTimeBy` and `runCurrent`. Its job is a child of the background scope's job, so a child that
never ends does not hold the test open.

```kotlin
@Test
fun pollsEveryMinute() = runTest {
    val scope = ownedScope(StandardTestDispatcher(testScheduler))
    val poller = Poller(scope)
    advanceTimeBy(3.minutes)
    assertEquals(3, poller.polls)
}
```

Use it when the test drives the work with `advanceUntilIdle()`; use `backgroundScope` when the test only uses
`runCurrent()`. The dispatcher must run on this test's scheduler; a dispatcher of another scheduler is not supported.

Without it: a project created without it builds such scopes by hand and must cancel them itself.

<!-- feature:owned-scope:end -->

<!-- feature:test-clocks:begin -->
<a id="test-clocks"></a>
## Test clocks

*Optional — `test-clocks`.*

Three `Clock` implementations in `core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/time/TestClocks.kt`
give time-dependent code a clock the test controls:

- `FixedClock(instant)`: never moves. There is no default instant on purpose; the test states the time it reasons about.
- `MovableClock(initial)`: moved by hand with `advanceTo(instant)`, `advanceBy(duration)` or by writing `current`
  directly. It is independent of any coroutine scheduler: moving virtual time does not move it, and the reverse.
- `VirtualClock(origin, scheduler)`: reads `origin + scheduler.currentTime`, so code that both suspends on virtual time
  and reads a clock sees the two agree (for example a countdown that delays until a deadline from `now()`). `setBackBy`
  models a wall clock set back while virtual time kept going. Inside `runTest`, use `TestScope.virtualClock(origin)`.

```kotlin
val clock = MovableClock(Instant.parse("2026-01-01T00:00:00Z"))
val sut = TokenCache(clock)
clock.advanceBy(2.hours)
assertTrue(sut.isExpired())
```

Without it: a project created without it has no ready test clocks; time-dependent tests define their own.

<!-- feature:test-clocks:end -->

<!-- feature:flow-recording:begin -->
<a id="flow-recording"></a>
## Flow recording

*Optional — `flow-recording`.*

`TestScope.recordIn(flow)` (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/flow/FlowRecording.kt`)
collects a flow into a list on `backgroundScope` and returns a `FlowRecording<T>`. Because `runTest` cancels
`backgroundScope` when the body ends, there is no `job.cancel()` tail to forget, and a collector on a flow that never
completes cannot hang the test.

`FlowRecording` is a readable view, not an await-based stream. It never waits, never times out and never fails for an
unconsumed emission:

- `values` (a snapshot), `size`, `isEmpty`, `first`, `last`, `lastOrNull`, and `clear()` to talk about "since this
  point".
- Nothing is collected until the scheduler runs the new coroutine. Drive the flow with the scheduler you already use
  (`runCurrent()`, `advanceTimeBy(...)`, `advanceUntilIdle()`) and then read.
- A flow that throws fails the test, because `backgroundScope` reports a failed child.

```kotlin
val states = recordIn(viewModel.state)
runCurrent()
viewModel.refresh()
advanceUntilIdle()
assertEquals(Loaded, states.last)
```

Without it: a project created without it records flows with hand-written lists and collector jobs.

<!-- feature:flow-recording:end -->

<!-- feature:fake-http-engines:begin -->
<a id="fake-http-engines"></a>
## Fake HTTP engines

*Optional — `fake-http-engines`.*

The `network` package (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/network/`) gives the
bare engine and the bare client, where `mockClient` gives a ready one. Both exist on purpose: `mockClient { }` suits a
feature's API class test; the engines suit a test that needs a request log or a test dispatcher.

- `testHttpClient(engine, json = null, expectSuccess = false, jsonDefaultContentType = false, configure = {})`: a client
  over any engine. Every default is the bare client, not production's configuration: no `ContentNegotiation` unless you
  pass `json`, and `expectSuccess` stays `false` so a test can inspect a raw 4xx or 5xx. `configure` is applied last.
  `TestJson` is the lenient `Json { ignoreUnknownKeys = true }` used for the suite's clients.
- `fakeEngine(log, dispatcher, handler)`: records into a `RequestLog`, then answers with the handler.
- `respondingEngine(status, body, log, dispatcher)` and `pairEngine(log, dispatcher) { request -> status to body }`.
- `inertEngine()` and `inertHttpClient()`: answer `200 OK` with an empty body, for a dependency nothing asserts on.
- `unreachableEngine(message)`: throws from inside the engine, to model an unreachable network, which is not the same as
  the server answering an error.
- `respondJson(body, status)` (sets `Content-Type: application/json`, without which content negotiation does not decode
  the body), `respondStatus(status)`, and `HttpRequestData.bodyText()` (plain, byte-array and streamed multipart bodies,
  the multipart one drained concurrently with the writer).
- `RequestLog`: `requests`, `size`, `last`, `single()`, `clear()`.

The dispatcher matters: without `dispatcher`, the mock engine answers on `Dispatchers.IO`, a real thread, so a test that
waits with `runCurrent()` or `advanceUntilIdle()` races it. Pass `StandardTestDispatcher(testScheduler)` and the scheduler
delivers the answer in the round that asks for it. `inertEngine` and `unreachableEngine` take no dispatcher.

```kotlin
val log = RequestLog()
val client = testHttpClient(
    respondingEngine(body = """{"id":"1"}""", log = log, dispatcher = StandardTestDispatcher(testScheduler)),
    json = TestJson,
)
```

Without it: a project created without it keeps `mockClient`, but has no request log and its mock engine answers on a real
IO thread.

<!-- feature:fake-http-engines:end -->

<!-- feature:state-keeper-reload:begin -->
<a id="state-keeper-reload"></a>
## State keeper reload

*Optional — `state-keeper-reload`.*

`StateKeeperDispatcher.reload()` (`core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/statekeeper/StateKeeperReload.kt`)
serializes the saved Decompose state to a JSON string and rebuilds a new `StateKeeperDispatcher` from it. This is what
the Android saved-state bundle does across a process kill.

The shortcut it prevents is passing `save()` straight into a new dispatcher: that keeps the objects in memory, so a slice
whose serializer is broken, missing or lossy round-trips perfectly and the test claims a process-death guarantee the app
does not have. Going through a string makes every slice's real serializer run.

```kotlin
val keeper = StateKeeperDispatcher()
val first = SampleListComponent(stateKeeper = keeper)
first.onQueryChanged("abc")

val restored = SampleListComponent(stateKeeper = keeper.reload())
assertEquals("abc", restored.state.value.query)
```

The module depends on essenty's state keeper as `api`, because the function names the type directly.

Without it: a project created without it has no process-death round trip helper for component state.

<!-- feature:state-keeper-reload:end -->

<!-- feature:assertion-kit:begin -->
<a id="assertion-kit"></a>
## Assertion kit

*Optional — `assertion-kit`.*

Assertions in `core/test-utils/src/commonMain/kotlin/com/example/template/core/testutils/assertions/` whose failure
messages print the elements involved. Each computes its verdict with the same expression a hand-written assertion would
use and only then builds a message, so adopting one does not change what a test accepts. Messages are bounded (`Preview`)
so a failing large list or a six-hundred-line source file does not print pages of text. Most take an optional `subject`
that names the collection in the first line of the failure.

| Group | Helpers |
|---|---|
| Collections | `assertEmpty`, `assertNotEmpty` (collection, map, text), `assertSize` (collection, map, array), `singleOrFail`, `firstOrFail`, `lastOrFail`, `assertDoesNotContain`, `assertSameElements` |
| Predicates | `assertIsInstance<T>` (returns the value, with the same contract as `assertIs`), `assertAll`, `assertAny`, `assertNone`, `assertContainsInstance<T>`, `assertNoInstance<T>` |
| Order | `assertSorted`, `assertSortedDescending`, `assertSortedBy`; the failure names the first adjacent pair out of order |
| Tolerance | `assertWithin` for `Int`, `Long`, `Float`, `Double` and `Dp` (the `Dp` overload defaults to `1.dp`) |
| Text | `assertDoesNotContain(text, needle)` shows a window around the hit; `assertSourceContains` and `assertSourceDoesNotContain` require `subject` and `why` |

For example, `singleOrFail("captured requests")` fails with
`captured requests: expected exactly one element but had 2: [GET /a, GET /b]` instead of a bare
`IllegalArgumentException`.

Gotchas: `assertAll` on an empty collection passes, as `all {}` does. `assertSameElements` ignores order and duplicates in
`actual`. `assertIsInstance` is not named `assertIs`, so that a file declaring its own `assertIs` is not silently
shadowed. The `Dp` overload makes the module depend on Compose UI (`api(libs.compose.ui)`).

Without it: a project created without it uses the plain kotlin-test assertions and their shorter messages.

<!-- feature:assertion-kit:end -->

<!-- feature:source-guard-helpers:begin -->
<a id="source-guard-helpers"></a>
## Source-reading helpers

*Optional — `source-guard-helpers`.*

The pieces an architecture test that reads the real source is built from. Because such a test reads text, a rule can be
checked without compiling anything.

`commonMain`, `source/SourceText.kt`:

- `withoutKotlinComments(rawSource)`: the text with comments removed, aware of string and character literals (the
  slashes of a URL are not a comment), so a guarded word in prose neither trips nor satisfies a guard.
- `String.memberBody(marker)`: the declaration starting at `marker`, up to the first line closing a member at four spaces
  of indent. It fails when the marker is absent instead of returning the whole file.
- `braceBody(source, signature, includeBraces = true)`: the brace-balanced body of any declaration, independent of its
  indentation. Strip comments first if a brace inside a comment could unbalance the count.

`androidMain`, `source/RepoRoot.kt`, `source/KotlinComments.kt` (Android unit tests):

- `repoRoot()`: walks up from the working directory to the first `settings.gradle.kts`. The terminator is that file, not
  a folder name, and the walk stops at the first match so a git worktree resolves to itself.
- `readRepoFile(relativePath)`: reads a file relative to the root, failing with the relative path when it is gone;
  `File.readSourceText()` normalises `\r\n`.
- `kotlinFilesUnder(vararg roots, skipDirs)`: every `.kt` file under repo-relative roots. Each root must exist and hold
  at least one Kotlin file, so a guard over a renamed directory fails instead of passing on nothing. `build` and
  `.claude` are always skipped.
- `sourceNamed(name, vararg roots)`: the one file with that name; fails on none or several.
- `String.sliceBetween(from, to)` and `String.sliceFrom(from)`: fail when a marker is missing.
- `String.withoutKotlinComments()`: blanks comments but keeps layout and offsets, so an index in the result is an index in
  the original.

Together with `assertSourceContains` from the assertion kit (when present), these let a guard say what text it relies on and
why.

Gotchas: `repoRoot()` reads the real tree, so a failure of the kind "is gone" usually means a file moved, not that the
test is wrong. The JVM-only helpers sit in `androidMain`, so they are visible only to Android unit tests.

Without it: a project created without it has no shared way to write tests that read the sources.

<!-- feature:source-guard-helpers:end -->

<!-- feature:screenshots:begin -->
<a id="screenshots"></a>
## Screenshots without a device

*Optional — `screenshots`.*

`./gradlew screenshot -Psource=<what>` renders real Compose code of your project into PNG files without an emulator or a
device, so UI can be checked by eye. Files: `tools/screenshot/` (the renderer library, `screenshot.gradle.kts`, applied
from the root build, and `tools/screenshot/README.md`).

`-Psource` is one of:

| Value | Renders |
|---|---|
| a full function name, for example `com.example.template.feature.sample.presentation.list.SampleListContentPreview` | one top-level `@Composable` with no parameters, or with defaults for all; the module is found by itself |
| a path to a `.kt` or `.txt` file | a snippet compiled against a module (`-Pmodule`, default `:app`) |
| a module path such as `:app` | every `@Preview` function of that module |
| `previews` | every `@Preview` function of the whole project (slow) |

`-Pfilter=<text>` keeps only pictures whose name (`<File>.<function>`) contains the text. A snippet is either a body (the
inside of a composable) or a set of top-level functions (its `@Preview` functions are rendered, or its parameterless
`@Composable` functions when it has none). A `package` line is ignored, and common Compose, Material 3 and theme
packages are imported for you.

Variants: every flag takes a comma-separated list, and a picture is rendered once per combination. The default is 8
variants: light and dark, English and Arabic (right to left), phone and narrow.

| Flag | Default | Values |
|---|---|---|
| `-Ptheme` | `light,dark` | `light`, `dark` |
| `-Plocale` | `en,ar` | any language tag the app has strings for |
| `-Pdir` | `auto` | `auto` (from the language), `ltr`, `rtl` |
| `-Psize` | `phone,narrow` | `phone` 412x915, `narrow` 320x640, `tablet` 800x1280, `<w>x<h>` or `<w>` in dp |
| `-Pdensity` | `420` | dpi, a factor such as `2.625`, or `mdpi` to `xxxhdpi` |
| `-PfontScale` | `1` | a number such as `1.3` |
| `-Pout` | `build/screenshots` | another folder; the default one is emptied on every run, a given one is not |

File names carry the variant: `<picture>__<theme>_<locale>_<dir>_<size>_<dpi>dpi_fs<scale>.png`.

```bash
./gradlew screenshot -Psource=:app -Pfilter=Settings -Ptheme=dark -Plocale=ar -PfontScale=1.5
```

How it works: only in a build that asks for `screenshot`, the script resolves the source to modules and composables,
writes a generated runner class (a Robolectric parameterized test, native graphics, SDK 34) and a spec file into the
module's `build/generated/screenshot/`, adds that folder and `:tools:screenshot` to the module's Android unit-test source
set, and runs only that class through `testDebugUnitTest`. Other builds are untouched. Each picture gets a fresh
activity and is wrapped in the app's language switch, theme and background; `LocalInspectionMode` is on. At the end the
task prints how many pictures were written, what failed, and the folder. Failures go to `failures.txt` in that folder, and
the task ends with an error after writing every picture it could.

Limits:

- A screen that needs live data (`koinInject`, a Decompose component, a server) does not render by its public function.
  Render its `@Preview`, or a snippet that calls the inner content composable with a ready state.
- A function with a parameter without a default, a function inside a class or object, and a `@PreviewParameter` preview
  are not rendered by name.
- `@Preview` arguments (`widthDp`, `locale`, `uiMode`, ...) are ignored; the flags decide the variants.
- A `Dialog`, `Popup` or `ModalBottomSheet` opens its own window and is not captured; render its content instead.
- Robolectric cannot compile every runtime shader, so a blur fails with `RuntimeShaderRenderEffectException`.
- Android only: previews in `iosMain` or `jvmMain` are not found.

Without it: a project created without it has no device-free rendering; UI is checked on a device or emulator.

<!-- feature:screenshots:end -->
