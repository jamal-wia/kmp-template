# Flaky tests — what goes wrong, and the rules that stop it

Read this before you **write** a test that touches coroutines, threads, time, a database, a mock HTTP engine,
Robolectric or any process-wide state, and before you **fix** a test that fails "sometimes". The helpers named below
are in [`README.md`](README.md) of this module.

The rules come from the project this kit was first written for, where about 30 chains of commits were needed to close
flaky, hanging or leaking tests. Reading all of them showed that the *bugs* were few and the *ways of closing them
badly* were few too: a wrong diagnosis or "known flake"; only the symptom treated (a longer timeout, a sleep); the
positive cases fixed and the negative ones left vacuous; the same pattern fixed in one place and not everywhere; a new
helper that was itself defective; a fix never run under load.

## Root-cause classes

| # | Class | Typical symptom |
|---|---|---|
| C1 | Real thread / real dispatcher escapes the virtual scheduler (`Dispatchers.Default/IO`, Ktor `MockEngine`, the Room executor, compose-resources `getString`, an audio thread) | Passes alone, fails under the full suite or under load; `advanceUntilIdle()` returns with the work in flight |
| C2 | A coroutine, scope, thread or collector outlives its test | A **different, later** test in the same fork fails (`UncaughtExceptionsBeforeTest`); `runTest` never ends |
| C3 | Process-global or sandbox-global state shared between tests (a global logger, Robolectric auto-registered receivers, a custom shadow) | Order-dependent; the wrong test is blamed |
| C4 | Waiting on a clock or a sleep instead of on the event | Fails only on a slow machine; or passes silently when the check is "nothing happened" |
| C5 | Virtual time fights a production time bound | Watchdog fires early, or the test spins forever on a fixed clock |
| C6 | Wall-clock time bomb | Fails only on some calendar day (a clock assigned after construction) |
| C7 | A real race in production code that the test only sometimes loses | 1 in N; the stochastic test is the only evidence |
| C8 | A failing test **hangs** instead of failing (gate never opened, latch without bound, uncancellable block) | The build is stuck until an outside timeout; no message |
| C9 | First-use cost (class loading, Room open, resources) lands inside a bounded wait | Fails only on the first test of a cold JVM |
| C10 | Memory of a shared fork exhausted | An OOM that kills a random later test |
| C11 | The test cannot fail (vacuous, seeded in the expected state, one-sided) | Green for the wrong reason, so a flake "fix" was never really verified |
| C12 | A dependency bump changed sync semantics (a library started loading on a real pool) | The flake appears the day after a version bump |
| C13 | Test or harness config diverges from siblings (a unique Robolectric `qualifiers`) | Heap exhaustion or clipping in one class only |

## The rules

Rule ids are stable so a commit message or a review comment can cite them (`per F-P5`).

### Part P — closing a flaky test (process)

- **F-P1 Never write a failure off.** "Known flake", "passes alone", "only on CI" are symptoms, not causes.
  *Passes alone, fails in the suite* means shared state (C2, C3), a shared pool (C1) or a data race (C7).
- **F-P2 The failing test is often the victim.** `UncaughtExceptionsBeforeTest` is raised by the **next**
  `runTest` of the fork; the culprit travels as a *suppressed* exception. Read the full stack trace and look at the
  classes that ran before it in the same fork, not at the test that went red.
- **F-P3 Name the mechanism before touching code.** Write one sentence: *which* thread, dispatcher or clock
  runs *what*, and *what order* breaks. Prove it with a reproduction, not a hypothesis: a probe that parks the
  step on a latch, a thread dump, a stress loop. Compare with a passing sibling test first.
- **F-P4 A longer timeout, a `delay`, a retry, a re-run, `@Ignore` is not a fix.** No test-retry plugin.
  The only bounded wait allowed is the *hang detector* of F-W7, and it is never what makes the test pass.
- **F-P5 Prove it by fault injection.** Revert the production fix (or inject the bug) and watch the test go
  red; restore and watch it go green. Put the result in the commit body. A flake fix that was not seen red
  has not been verified (C11).
- **F-P6 Verify under load, not on a quiet machine.** Run the touched class at least 10 times in a row while the CPU
  is busy (`--rerun`, so Gradle cannot answer from its cache), then the full `testDebugUnitTest` once more at the end.
  There is no script for it in this project yet: a busy process per core and a loop over
  `./gradlew <task> --tests '<class>' --rerun` do it.
- **F-P7 Close the whole flake in one commit.** Root cause, the deterministic test, the sweep (F-P8) and the
  verification (F-P5, F-P6) go together. If all you can ship now is a mitigation, call it a mitigation in the
  KDoc and the commit message and keep the flake open in the report; do not present it as fixed.
- **F-P8 Sweep the class.** After the cause is known, search the repository for the same pattern and fix
  every instance in the same change, or add a guard (F-G) when it can be found mechanically.
- **F-P9 A production race gets a deterministic twin.** When the flake is a real race in production code
  (C7), fix the production code and add a test that cannot "lose the race": eager dispatchers so the job ends
  inside its own `cancel()`, a gate that holds one side, or a threaded stress test (8 threads, thousands of
  rounds) that fails when the fix is reverted. The original stochastic test alone proves nothing.
- **F-P10 A new helper, rule or guard gets its own test before anyone depends on it** — including a test of
  what it does when the body *fails*.
- **F-P11 A dependency bump is the first suspect** for a flake that starts right after it (C12). Run the
  suite several times on the bump branch before merging; read the library's changelog for "async",
  "background", "cache".

### Part W — writing deterministic tests

- **F-W1 Virtual time by default.** `runTest` with injected dispatchers and an injected clock. No
  `Thread.sleep`, no real `delay` to "let it settle", no polling with a fixed sleep. A real thread is
  allowed only where the real thread **is** the subject (a lock, Binder, an audio reader); then use
  `runBlocking`, say why in a comment next to it, and bound every wait.
  The helpers for it are `awaitRealCondition`, `withRealTimeout`, `joinOrFail` and `awaitOrFail`. <!-- feature:real-time-waits:line -->
- **F-W2 Production code that hops threads takes its dispatcher as a parameter, and the test passes the test
  dispatcher.** A unit test never runs on real `Dispatchers.Default` / `IO` (C1). That includes the mock HTTP
  engine and `TestAppDispatchers`, which takes its scheduler explicitly.
  The engine helper takes it as `fakeEngine(dispatcher = ...)`. <!-- feature:fake-http-engines:line -->
  Treat
  every call that *can* dispatch as asynchronous, even when it happens to be inline today: `getString()`, Room,
  `withContext(IO)` (inline when the block ends before the caller suspends), `Dispatchers.Main.immediate`.
- **F-W3 Clocks are constructor parameters.** Never assigned after construction, never `Clock.System` or
  `System.currentTimeMillis()` in a test. Pin boundary cases far before **and** far after today. A fixed test clock
  against a production loop that waits for the clock to move is a hang: check the loop.
  `VirtualClock` is the clock that follows the scheduler. <!-- feature:test-clocks:line -->
- **F-W4 `advanceUntilIdle()` is not "wait for everything".** It jumps the virtual clock over production
  timeouts and idle timers, does not run `backgroundScope` work, and does not wait for real threads. Use
  `runCurrent()` and `advanceTimeBy()` when a bound or a timer matters. When virtual time meets real work, hold the
  clock still until the real work is blocked, then step. A livelock or retry storm never goes idle, so
  `advanceUntilIdle()` never returns on it: bound such a test with `advanceTimeBy(window)` and an attempt count.
- **F-W5 Wait for the effect you assert, not for the step before it and not for a clock.** Pick the signal
  that comes **last** in production order. A barrier write racing Room's executor is not a signal; count the real
  calls through a wrapper.
- **F-W6 A "nothing happened" assertion never uses a sleep.** Emit a marker into the same ordered flow and
  await it, or make the wrong dispatch land first (warm the cache). A sleeping negative check passes silently on a
  slow machine. Prove the negative test is *reachable*: break the code and see it fail.
- **F-W7 A real-time bound is a hang detector, not an assertion on speed.** Make it generous (seconds), give
  the specific wait its own tight bound rather than the whole-test bound, and make the failure message name what was
  awaited. Never assert wall-clock upper limits in helper tests; performance budgets only with a 50-100x margin.
- **F-W8 Keep first-use cost outside every bounded wait.** Class loading, opening Room, loading resources:
  pay it in a once-per-JVM warm-up, recorded only after it worked, and call it a mitigation in the
  KDoc (C9).
  `warmUpOnce` is that warm-up. <!-- feature:real-time-waits:line -->
- **F-W9 Test doubles written from several threads are thread-safe.** A plain list, map or counter in a fake
  that two coroutines can hit loses entries "now and then". Use a synchronised or atomic structure by default
  whenever production code can call the fake concurrently.
- **F-W10 Production state shared between threads changes by compare-and-set**, not read-then-write:
  `MutableStateFlow.update` / `getAndUpdate` in common code. The test is a threaded stress test that fails when the
  fix is reverted, and it bounds its own memory.
- **F-W11 Every test must be able to fail (C11).** Before committing, break the code or revert the fix and see
  red. Seed the state *opposite* to the expected result; a fake must not start in the state the scenario is meant to
  reach; a test of a loop advances more than one iteration; a helper never quietly widens an assertion. If no
  deterministic test can reach a race, say so in the commit instead of adding a test that passes on nothing.
- **F-W12 Test names in `commonTest` carry none of `. , ; : / \ < > [ ] ( ) { } ? @ # $ % & * | ~`.** Only the iOS
  compile shows it. Run `./gradlew detektTestNames` **before the commit** of any change that adds a `commonTest` test.
- **F-W13 A stress variant is a twin, not a substitute.** Real threads (`withContext(Dispatchers.Default)`, or
  threads released by one latch) only where the deterministic test cannot reach the race: a read and a write with no
  suspension between them, platform or native callbacks. A fresh object per round, the round number in every message,
  assertions that do not depend on who wins, a hang bound (`runTest(timeout = 30.seconds)`, `joinAllOrFail`). Small
  ones (16 callers x 50 rounds) belong in the normal run. Proven like any other: break the fix and see most of 10
  loaded runs fail.

### Part O — ownership and teardown

- **F-O1 Whatever a test starts, the test ends** — before the test returns, on success **and** on failure:
  cancel and join in `@AfterTest` / `finally`. This covers scopes, jobs, threads, collectors, receivers and
  process-wide registrations. A forever loop uses `backgroundScope`. No `CoroutineScope(SupervisorJob())` that
  nothing cancels. Take a scope's job with `coroutineContext.job` (throws), never `coroutineContext[Job]`
  (null silently gives an unowned root).
- **F-O2 `cancel()` does not stop work already running.** Cancel **and join** before deleting a directory or
  closing a database; join the scopes, then close the database, and close it even when a join fails.
  `closeAfterJoin` does exactly that. <!-- feature:real-time-waits:line -->
  Keep the **first** failure when teardown fails too.
- **F-O3 A leak must fail where it was made.** `MainDispatcherRule` on every Robolectric class,
  `MainDispatcherGuard` for Kotlin tests, `CoroutineLeakTracker` for app scopes. A leak that survives `idle()` is
  fixed at the owner of the scope, never retried or waited out.
- **F-O4 Long-lived production owners are cancellable** (`dispose()` / `doOnDestroy`) so a test can tear them
  down, and a periodic loop re-arms its timer only on a visible change, not on every emission (it never finishes
  under virtual time otherwise).
- **F-O5 Process-global state is replaced by a per-test instance, or restored by a rule that clears it before
  and after, also on failure.** A rule takes its snapshot in the state it needs and has its own test. The class
  defends itself in `@BeforeTest`; it never relies on execution order. An assertion on process-wide registrations
  measures a **delta** against a capture taken in `@BeforeTest`, not "any receiver is registered".
- **F-O6 Robolectric sandboxes.** A sandbox is keyed by sdk, instrumentation config and resources / looper /
  graphics modes, **not by shadows**. A class with custom shadows sets its own `instrumentedPackages`. Use the same
  `qualifiers` as the sibling tests. Do not retain big buffers in fakes of a shared fork; stream big fixtures to disk.
- **F-O7 Not every `runBlocking` becomes `runTest`.** `runTest` cannot interrupt a `NonCancellable` block and
  cannot see real time. Where production code has a wall-clock timeout and the engine answers on a real thread, the
  test stays on `runBlocking`, with the reason beside it, or the bound becomes a parameter.

### Part H — a broken test fails, it does not hang

<!-- feature:test-gates:begin -->
- **F-H1 `runTestWithGates` for any test that parks on a gate.** It opens every registered gate when the body
  returns, throws or is cancelled by the time limit.
<!-- feature:test-gates:end -->
- **F-H2 Every wait on a real thread, latch or future has a bound** and fails naming what was awaited.
  The helpers are `joinOrFail`, `joinAllOrFail`, `awaitOrFail`, `getOrFail` and `awaitBlockedOn`. <!-- feature:real-time-waits:line -->
  A bare `latch.await()`,
  `future.get()` or `Thread.join()` in a test is a defect.
- **F-H3 A bound covers suspensions only**, not blocking platform calls: run a possibly blocking call as a child of
  the test and release the fake in `finally`.
- **F-H4 A deadlock under virtual time is detected, not waited for.** When the scheduler is idle and a call is still
  suspended, nothing will ever resume it. That holds only when every dispatcher of the class and its fakes is the test
  scheduler's: `runCurrent()`, then assert `job.isCompleted && !job.isCancelled` with a message naming the call.
  Never `advanceUntilIdle()` for this: it jumps over a production `withTimeout`, the cancelled call counts as
  completed and the deadlock passes. With a real dispatcher in the class idle proves nothing: use bounded
  real-thread waits (F-H2).
- **F-H5 A dialog test at a display width above 320 dp can hang with `AppNotIdleException`.** Under Robolectric a
  wrap-content dialog window gets the full display width, while Android first measures it at the preferred dialog
  width (320 dp). A Material `TextField` writes its text layout during measure, so the alternating widths keep a
  relayout pending and Compose never gets idle. Phones size the window to what they measured, so this is a
  Robolectric artifact. Pin `@Config(qualifiers = "w320dp-h891dp")` on the class or give the dialog a full-width
  layout; never raise a timeout.

### Part G — guards (tests that read source)

- **F-G1 A guard declares the files it scans as task inputs**, scans by rule not by list (every module, every source
  set), strips comments and strings with one shared stripper, and requires a real member,
  not a text match.
  The stripper is `withoutKotlinComments`. <!-- feature:source-guard-helpers:line -->
- **F-G2 A guard is proven by fault injection** with a probe file (red, then green) and has a self-test with
  positive and negative samples, so "found nothing" cannot pass.

## Checklist before you commit a test that touches async, time, threads or global state

1. Which dispatcher and which clock does each piece run on? Is every one injected and a test one? (F-W1-W3)
2. Am I waiting for the **last** effect, with an event or state, never a sleep? (F-W5, F-W6)
3. Does every scope, thread, collector and global I started end — joined — in `@AfterTest` / `finally`? (F-O1, F-O2, F-O5)
4. Can a broken implementation make this test hang instead of fail? Are all waits bounded and named? (F-H)
5. Did I see it **red** with the bug present? Is the negative case reachable? (F-P5, F-W11)
6. Did I run it 10 times under load, and the full suite at the end? (F-P6)
7. Did I search for the same pattern elsewhere? (F-P8)
8. For `commonTest`: `./gradlew detektTestNames` before the commit. (F-W12)
9. Does the class have concurrent entry points? Then is it covered by a threaded twin? (F-W13, F-H4)

If the task is a *flake fix*, add: the root cause in one sentence, the evidence, the fault-injection result and
the load runs — all in the commit body (F-P3, F-P5-P7).

## What a machine enforces today, and what only this file does

| Enforced now | By |
|---|---|
| A coroutine left running on `Dispatchers.Main` fails its own test, when the test uses the rule or the guard | `MainDispatcherGuard`, `MainDispatcherRule` (a test that does not use them is not checked) |
| A Robolectric test that blocks fails after 120 s instead of hanging | `MainDispatcherRule` (`TimeoutRule`), when the class declares the rule |
| Forbidden characters in `commonTest` names | `detektTestNames` (part of `check`) |

| Not yet enforced (the rule exists only in this file) | Would be enforced by |
|---|---|
| Every Robolectric class declares `MainDispatcherRule` (F-O3) | a guard that scans test sources |
| No direct `Dispatchers.setMain` / `resetMain` in test sources (F-O3) | a guard that scans test sources |
| No `Thread.sleep`, no real `Dispatchers.Default` / `IO`, no `CoroutineScope(` in a file that never cancels anything (F-W1, F-W2, F-O1), unless the use carries a reason in place | a guard that scans test sources (F-G1, F-G2) |
| A test that never ends cannot stop the build (a worker watchdog) (F-H) | a build-level hang guard |
| A worker that ran out of memory is ended and named as that, not as a hung test, so the test that was merely slowed by it is not blamed | the same build-level guard (it reads every worker's collection log) |
| "Passes alone, hangs in the full run" does not depend on how many forks the machine runs: a worker is replaced after a fixed number of classes | `forkEvery` in the app's test task | <!-- feature:test-worker-recycling:line -->
| `Clock.System` / `System.currentTimeMillis` in tests (F-W3) | a guard |
| Bare `.await()` / `.get()` / `.join()` on real threads (F-H2) | a guard |
| `@Ignore` / `@Disabled` kept at zero (F-P4) | a guard |
| Load runs before declaring a flake fixed (F-P6) | a stress script |

A guard follows F-G1 and F-G2 and starts with its existing uses justified in place. A justified use (the real thread
or real time IS what the test checks) carries its reason next to the code, and a reason that postpones the fix
("not yet moved to virtual time", "TODO", "for now") is not a reason.

**Honest limit:** no tool proves the absence of a flake. Guards forbid the known sources and bound every hang; an
unknown race still has to be found with repeated runs under load (F-P6).
