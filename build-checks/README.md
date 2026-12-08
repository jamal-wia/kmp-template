# `:build-checks` - repo-wide guards that run inside the test gate

A plain JVM module of build tooling. Nothing here ships in an app. Its tests read the Kotlin sources of EVERY module as
text and fail the build when a rule that used to hold "by convention" is broken. A new module is covered the day it
appears: the scan is a rule about paths (every `.kt` under any `src/` directory), not a list of modules.

## Where it runs

`:build-checks:test` is a dependency of `:app:testDebugUnitTest`, `:app:allTests`, `:app:check` and the root `check`
(the block at the end of the root `build.gradle.kts`). Running the app's tests therefore cannot skip the guards, and
`./gradlew testDebugUnitTest` for the whole project runs them too. Alone:

```bash
./gradlew :build-checks:test
```

The scanned sources are inputs of the task, so an edit anywhere reruns the guards instead of leaving them UP-TO-DATE.
The absolute repository root reaches the tests through an untracked `CommandLineArgumentProvider`, so the task stays
cacheable across checkouts.

## The guards

<!-- feature:guard-flaky-tests:begin -->
### Flaky patterns in tests - `FlakyPatternGuardTest`, `FlakyPattern.kt`

Scope: test sources (`src/test`, `src/<x>Test`) and every source set of `core/test-utils`. Forbidden:

- `Thread.sleep(` - the test waits for the wall clock, so it depends on machine speed. Wait for the event instead:
  virtual time in `runTest`, a `CompletableDeferred`, a bounded `withTimeout`.
- `Dispatchers.Default` / `Dispatchers.IO` / `DefaultAppDispatchers()` - real threads outside the virtual scheduler.
  Pass `TestAppDispatchers` (`core/test-utils`) or a `StandardTestDispatcher` on the test's scheduler.
- `CoroutineScope(` in a file that never cancels anything (`.cancel(` or `cancelAndJoin` nowhere in the file). Use
  `backgroundScope` of `runTest`, or cancel the scope in `@After`.

Justify a use in place, on its line or in the comment lines right above it:

```kotlin
// flaky-guard-allow(real-dispatcher): 64 callers on real threads race for the one delete, that race is the subject
```

The rule id is `thread-sleep`, `real-dispatcher` or `unowned-scope`. The reason has at least 20 characters and says why
the real thread or real time IS the subject of the test. A reason that postpones the fix ("TODO", "for now",
"temporary", "workaround", "not yet", ...) is rejected: fix the test instead. `flaky-guard-allow-file(<rule>): ...`
anywhere in a file justifies every use of that rule in it. An allowance with an unknown rule or no real reason fails
too. There is no baseline file: an old use is explained or removed, never recorded.
<!-- feature:guard-flaky-tests:end -->

<!-- feature:guard-main-dispatcher:begin -->
### `Dispatchers.setMain` / `resetMain` - `MainDispatcherSourceGuardTest`

Test sources call neither directly, except `MainDispatcherGuard` (`core/test-utils`), its own test and the guard itself.
A test that calls them can forget the reset, and the leak shows up in the next test of the JVM fork. Use
`MainDispatcherGuard` (`install` / `release`).
<!-- feature:guard-main-dispatcher:end -->

<!-- feature:guard-low-level-sync:begin -->
### Low-level synchronisation in production code - `LowLevelSyncGuardTest`, `LowLevelSync.kt`

Scope: every `.kt` under `src/<set>/` where `<set>` is not a test source set, outside `core/test-utils`, `build-checks`,
`detekt-rules`, `baselineprofile` and `tools`. Forbidden without a proof: `@Volatile`, `Atomic*` (JVM,
`kotlin.concurrent.atomics`, atomicfu), `@Synchronized` / `synchronized(...)`, `ReentrantLock` and the other
`java.util.concurrent` locks and latches, the Apple locks (`NSLock`, `dispatch_semaphore_*`, `pthread_mutex_*`, ...),
`SynchronizedObject`. Not forbidden: coroutine tools (`Mutex`, `Semaphore`, `StateFlow`) and thread-safe collections
(`ConcurrentHashMap`). Concurrency is done with the coroutine API: confine the state to one dispatcher, guard it with a
`Mutex`, hold it in a `MutableStateFlow` (`update`, `compareAndSet`), or use a `Channel`.

When nothing in the coroutine API fits, the use stays, with its proof as the FIRST line of the comment block directly
above the line that uses the primitive (a blank line breaks the association; a KDoc counts too), in the same form as the
project's Koin rule (`KoinSingleRequiresReason`):

```kotlin
// sync: CALLBACK — `host` is written in the activity's onDestroy on the main thread, while a request reads `host`
// on the caller's coroutine thread; that lifecycle callback is not suspend, so a Mutex cannot be taken there.
synchronized(lock) { ... }
```

`REASON` is exactly one of:

| Reason | The proof has to say |
| --- | --- |
| `CALLBACK` | a platform or library callback arrives on a thread outside coroutines: which callback, which thread, which other thread touches the member |
| `NON_SUSPENDING` | the API contract is not suspend and cannot become one: which interface or entry point forces it, who calls it from which threads |
| `PRIMITIVE` | the member IS the implementation of a higher-level primitive (claim once, latch, gate): which one, so callers never touch the low-level tool |
| `ONCE` | one-time initialisation or a once-only claim: who races for it and what must happen exactly once |

The separator is an em dash with a space on each side. The proof (the rest of the tag line and the further lines of the
block) has at least 60 characters, names the shared member in backticks, and does not postpone the fix (the same
deferral words as the flaky guard). The guard checks the form; that the proof is true, and that a `Mutex`, a confined
dispatcher or a `StateFlow` really does not fit, is for the reviewer. Import lines are not uses; the declaration is.

The rule starts from an empty baseline: there is no baseline file and no regenerate mode. A use whose proof cannot be
written honestly is a finding to fix (or to decide on), not something to record.

`stripCommentsAndStrings` blanks comments and string contents before the search, so a mention in prose or in a sample
source text is not a use. The finder is tested with positive and negative samples in `LowLevelSyncScannerTest`, so
"found nothing" cannot pass because the finder went blind.
<!-- feature:guard-low-level-sync:end -->

### The scanner helpers - `KotlinSource.kt`, `KotlinSourceTest`

`stripKotlinComments` blanks comments (string contents stay) before any pattern search, so a mention in prose is not a
use. Each guard tests its own finders with positive and negative samples, and `KotlinSourceTest` tests these helpers,
so "found nothing" cannot pass because a finder went blind.

<!-- feature:guard-robolectric-leak:begin -->
### Robolectric tests run under the leak guard - `RobolectricLeakGuardWiringTest`

Every Robolectric test class carries `@get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()`
(`core/test-utils`), which fails a test that leaves a coroutine running on `Dispatchers.Main` or on a tracked app
dispatcher, naming the coroutine and the code that launched it. Robolectric offers no hook that applies a rule to every
test (see "Leaked coroutines" in `core/test-utils/README.md`), so the rule is written in each class and this test keeps
the next class from being written without it. The check is per class: each `@RunWith(RobolectricTestRunner::class)`
(or the parameterized runner) needs a rule member (`@get:Rule` / `@Rule` on a property initialised with
`MainDispatcherRule(...)`) in its own body, or a base class (in the sources, any depth) that has one. A mention in a
comment or a plain property without the annotation does not count. `MainDispatcherRuleTest` is exempt: it builds the
rule by hand. When the rule reports a leak, fix its owner (destroy the component, cancel the scope the test built);
there is no allow-list.
<!-- feature:guard-robolectric-leak:end -->

<!-- feature:hang-guard:begin -->
### The test hang and memory watchdog - `TestHangGuardTest`

Applies the real `gradle/test-hang-guard.gradle.kts` to throwaway fixture builds (Gradle TestKit, real JUnit tests,
the JUnit jars of this module's own class path, so no network) and checks that: a test that never ends fails the build
in about the limit, is named (`HUNG TEST: Class.method`) and leaves a thread dump that shows it; a thread that swallows
interrupts is ended too (the worker process is killed); a hang in a frame that does not name the test class (a rule's
teardown) is still ended; a hang in one project does not kill the workers of another project of the same build; tests
inside the limit pass, and a slow one is only reported (`SLOW TEST`); a worker whose heap is really filled is ended as
`TEST WORKER OUT OF MEMORY` at once, with the class named and a histogram saved, one that ends close to its limit passes
with a `TEST MEMORY` warning, and one that freed its memory passes without. The limits are set through the script's own
properties (`-PtestHangLimitSeconds`, `-PtestHangCheckSeconds`, `-PtestSlowLimitSeconds`, `-PtestMemoryWindowSeconds`,
`-PtestMemoryWarnPercent`), so the whole class takes about a minute.

The script is an input of the Test task and its absolute path reaches the test as `template.hangGuardScript`; TestKit
works in `build/testkit` (`template.testKitDir`), not in `~/.gradle`.
<!-- feature:hang-guard:end -->

## Not here yet

- A module-boundary check (which module may depend on which).

## Adding a guard

A test class in `src/test/kotlin/com/example/template/buildchecks/`. Read the repository through the `template.repoRoot` system
property and the helpers in `KotlinSource.kt` (`kotlinSourcesUnderSrc`, `isTestSourcePath`). Test the finder itself with
positive and negative samples. If the guard reads a file that is not a Kotlin source under `src/`, declare that file as
an input of the Test task in `build.gradle.kts`, or an edit to it will not rerun the guard.
