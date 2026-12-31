# Code quality

This group is the template's quality gate: static analysis with zero tolerance, the project's own detekt rules for
conventions a generic linter cannot know, source-text guards that run inside the ordinary test tasks, and readable test
failures. The idea is that a convention is written as a rule that fails the build with a message, not as a sentence in a
guide that is read once.

<a id="detekt"></a>
## Strict static analysis

*Always included.*

`./gradlew detekt` runs detekt plus its formatting rules (ktlint-backed) over the production code. Any single finding
fails the build.

How it works:

- The root `build.gradle.kts` applies the detekt plugin and adds `detektPlugins(libs.detekt.formatting)`.
- `buildUponDefaultConfig = true`: `detekt.yml` lists only overrides, everything else keeps detekt's default.
- `build: maxIssues: 0` in `detekt.yml` makes one warning of any severity fail the task. `config: validation: true`
  fails on a rule or property name detekt does not know, so a typo cannot silently switch a rule off.
- The source is every `**/*.kt` except `build/`, `generated/`, `.gradle/`, `build-logic/` and test sources
  (`src/test`, `src/<target>Test`, `src/androidTest`). Test code is not held to the production style budget.
- The config is tuned for Compose: `@Composable` functions are exempt from `LongMethod`, `LongParameterList`,
  `CyclomaticComplexMethod` and `FunctionNaming`. Thresholds are raised where UI code legitimately needs it
  (`LongMethod` 100 lines, `LongParameterList` 12 for functions and 10 for constructors, `LargeClass` 600).
- `formatting` is active with `android: true` and `autoCorrect: false`: formatting is an explicit developer action,
  detekt never rewrites a file.
- `detekt-baseline.xml` exists and is empty. A new finding is fixed, not recorded.
- The `check` task runs `detekt`.

How to use it:

```bash
./gradlew detekt
```

Suppress deliberately with the `@NoDetekt` annotation (`core/util`). Most complexity rules and the project's own rules
carry `ignoreAnnotated: ['NoDetekt']`, so the exception is visible at the declaration.

Gotcha: detekt runs here without a compile classpath, so every rule that needs a type is not available; the project's
own rules are written to be purely syntactic.

<!-- feature:custom-detekt-rules:begin -->
<a id="custom-detekt-rules"></a>
## Project's own detekt rules

*Optional — `custom-detekt-rules`.*

A detekt plugin module, `detekt-rules/`, where the project's conventions become rules. They run with the ordinary
`./gradlew detekt`, so there is no second command to remember.

How it works:

- `detekt-rules` is a plain JVM module (the catalog's Java level, no Android or Kotlin Multiplatform plugins). Nothing in it ships in an
  app: detekt loads the jar into its own classloader when a detekt task runs.
- Wiring: `include(":detekt-rules")` in `settings.gradle.kts`, `detektPlugins(project(":detekt-rules"))` in the root
  `build.gradle.kts`, and a `project:` section in `detekt.yml` (and `detekt-tests.yml`, when present) that switches each
  rule on with its settings.
- `ProjectRuleSetProvider` registers the rule set (id `project`). detekt finds it through the ServiceLoader entry in
  `detekt-rules/src/main/resources/META-INF/services/`.
- detekt is a `compileOnly` dependency of the module: detekt supplies its own API at analysis time, and bundling a second
  copy would put a second Kotlin compiler on its classpath.
- Every rule is purely syntactic. Each rule's KDoc lists what is and is not reported, and the tests in
  `detekt-rules/src/test` are the specification.

How to use it:

```bash
./gradlew :detekt-rules:test   # the rules' own tests
./gradlew detekt               # the rules run on the production code
```

To add a rule: write a class in `detekt-rules/src/main/kotlin/com/example/template/detekt/`, list it in
`ProjectRuleSetProvider`, add its test, and give it a section under `project:` in `detekt.yml`.

Every rule below is a separate choice and can be left out on its own.

Without it: the project has detekt with its default and formatting rules only, no module `detekt-rules`, and none of the
rules below.

<!-- feature:custom-detekt-rules:end -->

<!-- feature:rule-explicit-types:begin -->
<a id="rule-explicit-types"></a>
## Explicit types rule

*Optional — `rule-explicit-types`.* Needs `custom-detekt-rules`.

Rule `ExplicitTypeAnnotation`. A declaration whose initializer does not show its type has to be annotated, so a reader
never has to open another file or trace a call chain to learn the type.

Reported:

```kotlin
val repository = createRepository()                    // type invisible
fun computeScore(w: List<Word>) = w.sumOf { it.confidence }
val repo by inject()                                   // delegates are checked too
```

Not reported, because the right-hand side already names the type:

```kotlin
val repository: UserRepository = createRepository()
val count = 0                                          // Int, from the literal
val ratio = 0.5f                                       // Float, from the suffix
val matcher = SlidingWindowMatcher(config)             // constructor call
fun buildMatcher() = SlidingWindowMatcher(config)
val repo: UserRepository by inject()
```

How it works: the check asks whether an annotation is present and whether the initializer names its type, never what the
inferred type is, so it needs no type resolution. Files: `ExplicitTypeAnnotation.kt` and `ExplicitTypeAnnotationTest.kt`
under `detekt-rules/src/`. In `detekt.yml` the rule is `active: true` and honours `@NoDetekt`.

Without it: type annotations are left to each author's taste.

<!-- feature:rule-explicit-types:end -->

<!-- feature:rule-koin-support:begin -->
<a id="rule-koin-support"></a>
## Koin rule helpers

*Optional — `rule-koin-support`.* Needs `custom-detekt-rules`.

`KoinDefinitions.kt` is the shared reader of Koin definitions that the Koin rules are built on. It has no rule of its own;
any Koin rule brings it in.

Because detekt runs without a compile classpath, "is this `single` Koin's?" is answered from the text. `isKoinDefinition`
needs both signals:

- the call has no receiver (Koin writes `single { }` bare inside a `module { }` block, while the standard library's
  `single` is called on a collection, as in `items.single()`);
- the file imports something from `org.koin`.

Known misses, by choice: a receiverless collection `single` in a file that also imports Koin is reported (rare, and the
finding is visibly wrong rather than silently missing); a definition written with an explicit receiver
(`module.single { }`) or inside a project-made builder in a file without an `org.koin` import is not seen.

Without it: nothing visible, unless a Koin rule is chosen, which then brings this file along.

<!-- feature:rule-koin-support:end -->

<!-- feature:rule-koin-single-reason:begin -->
<a id="rule-koin-single-reason"></a>
## Koin single needs a reason

*Optional — `rule-koin-single-reason`.* Needs `custom-detekt-rules`, `rule-koin-support`.

`factory` is the default. A `single` keeps its instance, and everything the instance holds, for the life of the process;
that is a decision, so it carries a written reason. Two rules enforce it.

`KoinSingleRequiresReason`: the first line of the comment block directly above a `single` or `singleOf` is a tag:

```kotlin
// single: STATE — Keeps `_fractions` in memory; the screen and the handler must share it.
// The explanation may go on in further comment lines.
single { ChatVoiceUploadProgress() }
```

- `REASON` is exactly one of `STATE` (in-memory state every consumer must see), `RESOURCE` (an owned platform resource or
  open connection), `STARTUP` (work that runs once per process), `EXPENSIVE` (a costly build that is safe to share),
  `LIBRARY` (the library documents one instance per process).
- The separator is an em dash with a space on each side; a hyphen or an en dash is rejected so the tags stay greppable.
- For `STATE` the comment block names the member that holds the state in backticks.
- A KDoc or block comment counts when its first text line is the tag. A blank line breaks the association, and a trailing
  comment of the previous statement does not count.
- The comment must stand above the statement the `single` starts (for `single { } bind Api::class`, the whole chain). A
  `single` passed as an argument, assigned, returned, or written on one line with its `module { }` is reported until it
  stands on a line of its own.

`KoinSingleTagOnFactory`: the tag may stand above a `single` only. Above a `factory` or `factoryOf` it is reported,
because it is the trace of a stateful single turned into a factory, which silently loses its shared state. Either the
class keeps what the tag says and must be a `single` again, or the tag is stale and goes. The whole block is read, not
only its first line. `KoinCommentBlock.kt` finds the statement and the comment block for both rules.

Limits: the rules check the form, never the truth. That `STATE`'s member really is mutable is for the reviewer. Both
rules start from an empty baseline; an entry for them in `detekt-baseline.xml` is a regression.

Without it: `single` and `factory` are chosen without a recorded reason.

<!-- feature:rule-koin-single-reason:end -->

<!-- feature:rule-koin-bind-over-type-argument:begin -->
<a id="rule-koin-bind-over-type-argument"></a>
## Koin bind, not type argument

*Optional — `rule-koin-bind-over-type-argument`.* Needs `custom-detekt-rules`, `rule-koin-support`.

Rule `KoinBindInsteadOfTypeArgument`. A definition is written `single { Impl() } bind Api::class`, not
`single<Api> { Impl() }`, so what a definition registers is visible in the definition itself.

Reported:

```kotlin
single<UserRepository> { UserRepositoryImpl(get()) }
factory<AudioRecorder>(named(CHAT_VOICE_RECORDER)) { createAudioRecorder(config) }
```

Not reported:

```kotlin
single { UserRepositoryImpl(get()) } bind UserRepository::class
single(ThemeStorageQualifier) { createStorage(NAME) }   // the lambda already returns the type
single { UserMapper() }                                 // nothing to bind
get<UserRepository>()                                   // a lookup, not a definition
```

Converting is not a text replacement:

- `single<Api> { Impl() }` registers `Api` only; `single { Impl() } bind Api::class` registers `Impl` as well, so the
  implementation becomes injectable and overrides an earlier definition of the same implementation type, if any.
- Where the lambda already returns the type (a `createX()` function typed as the interface), dropping the type argument is
  the whole fix.
- `single<Api> { get<Impl>() }` must not be converted as written: the lambda would be registered under `Impl` and resolve
  itself. Bind `Api` on the definition of `Impl` instead.

Without it: the registered type can hide in a type argument.

<!-- feature:rule-koin-bind-over-type-argument:end -->

<!-- feature:rule-koin-no-inline-get:begin -->
<a id="rule-koin-no-inline-get"></a>
## Koin dependencies in typed locals

*Optional — `rule-koin-no-inline-get`.* Needs `custom-detekt-rules`, `rule-koin-support`.

Rule `KoinInlineGetArgument`. A `single` or `factory` definition resolves each dependency once, into a typed local at its
top, and uses the locals. The lookups it recognises are `get`, `getAll`, `getOrNull`, `inject` and `injectOrNull`, told by
name and without a receiver (`map.get(key)` is not one).

Reported:

```kotlin
factory { UserRepository(dao = get(), api = get<Api>()) }       // inline lookups
factory { Client(baseUrl = get<BackendEndpoint>().baseUrl) }    // read through
factory { if (get<BuildFlags>().isDev) A() else B() }           // a condition
```

Not reported:

```kotlin
factory {
    val dao: UserDao = get()
    val backend: BackendEndpoint = get()
    val client: HttpClient = get(named("device"))               // qualified, into a local
    UserRepository(dao = dao, baseUrl = backend.baseUrl)
}
factory { get<UserRepositoryImpl>() }                           // an alias: the lookup is the whole definition
```

The only places a lookup may stand are the initializer of a local `val` or `var` and the whole result of the definition.
A delegated local (`val later: Lazy<T> by inject()`) is reported; write `val later: Lazy<T> = inject()`. Lambdas nested in
the definition are followed. Definitions written as `factory(named("x"), { ... })` and followed by infix `bind` are found.

Without it: a definition can hide its dependencies inside argument lists.

<!-- feature:rule-koin-no-inline-get:end -->

<!-- feature:rule-koin-no-function-arguments:begin -->
<a id="rule-koin-no-function-arguments"></a>
## No lambdas into Koin constructors

*Optional — `rule-koin-no-function-arguments`.* Needs `custom-detekt-rules`, `rule-koin-support`.

Rule `KoinFunctionArgumentToConstructor`. A class built in a Koin definition takes the objects it calls, not lambdas or
method references. A function parameter in a constructor is a port with no name, and the logic that fills it ends up in
the module. Every port is a named interface with an adapter.

Reported:

```kotlin
factory { RestartButton(restart = { restarter.restart() }) }   // a lambda
single { Player(onEnd = controller::stop) }                    // a method reference
factory { Mapper(clock) { it.toDomain() } }                    // a trailing lambda
```

Not reported:

```kotlin
factory { RestartButton(restarter = restarter) }                      // the object itself
factory { createAlarmScheduler(handlerProvider = handlers::all) }     // a function, not a constructor
```

A constructor is recognised by a name that starts with an upper-case letter, so a factory function written like one
(`Foo { ... }`) is held to the same rule. A library type that genuinely requires a function (a library `fun interface`)
goes in `allowedConstructors` under the rule in `detekt.yml`, by name, with the reason next to it. The default is an
empty list.

Without it: lambdas can be passed into constructors from the module.

<!-- feature:rule-koin-no-function-arguments:end -->

<!-- feature:rule-property-before-declaration:begin -->
<a id="rule-property-before-declaration"></a>
## Property used before declaration

*Optional — `rule-property-before-declaration`.* Needs `custom-detekt-rules`.

Rule `PropertyUsedBeforeDeclaration`. Kotlin runs property initializers and `init` blocks in the order they are written,
so a property declared below an `init` block holds `null`, `0` or `false` while that block runs. Two failures follow, and
the rule's KDoc says both have happened:

- a read sees `null` (an `init` started a collector on a background dispatcher, and the collector wrote to a property
  declared much lower, which was still `null`);
- a write is discarded (`init { retryCount = 3 }` above `private var retryCount: Int = 0`: the declaration's initializer
  then overwrites it with 0).

Reported:

```kotlin
init { observe() }                                    // reaches `items` through a member function
private fun observe() { scope.launch { items.value = load() } }
private val items = MutableValue(emptyList<Item>())   // still null while init runs
```

Not reported: a property declared before the `init` block; a lambda that is only stored (`init { doOnResume { ... } }`);
a function reference that is passed, not called; `lateinit` (no initializer); `const val`; a use from a function that
runs after construction (`fun onClick() = items.refresh()`).

The fix is always to move the declaration above the `init` block. Because that is cheap, the rule does not try to prove
the race can be won.

Without it: such an ordering bug shows up at run time as a null or a lost assignment.

<!-- feature:rule-property-before-declaration:end -->

<!-- feature:native-test-names:begin -->
<a id="native-test-names"></a>
## Kotlin/Native-safe test names

*Optional — `native-test-names`.* Needs `custom-detekt-rules`.

A backtick test name such as `` fun `parked, not dropped`() `` compiles for JVM and Android, so unit tests and the IDE stay
green, and fails only in the iOS test compile with `Name contains illegal characters: ","`. `detektTestNames` finds it
before that.

How it works:

- Rule `NativeIllegalTestName` (`detekt-rules/src/main/kotlin/com/example/template/detekt/`) forbids the characters in its
  `forbiddenCharacters` setting. `detekt-tests.yml` sets it to `,()[]{}<>`. The comma and the parentheses are proven to
  fail; the brackets are forbidden in advance. `-`, `+`, `'`, `=` and the em dash compile for native and are allowed.
- The task is registered in the root `build.gradle.kts`. It uses `detekt-tests.yml` with `buildUponDefaultConfig = false`,
  every rule set switched off and only this rule on, so the full run's production style budget does not apply to tests.
- It scans the sources a Kotlin/Native test compilation really compiles: for every native target, the test compilation's
  source sets and every set they depend on (`commonTest`, `iosTest`, ...), read from the Kotlin Gradle model. A module that
  gains an iOS target is covered without an edit; a module without one is not scanned. JVM-only test source sets are not
  reported.
- Every module's `check` and `allTests` depend on `detektTestNames`, so the name check runs in the build that runs tests.
- `verifyTestNameSources` fails with `detektTestNames has no Kotlin/Native test sources to scan, although a module has a
  native target` when the walk finds nothing. Without it detekt would skip the task as having no sources and report green.

How to use it:

```bash
./gradlew detektTestNames   # before the commit of any change that adds a commonTest test
./gradlew check             # detekt + detektTestNames
```

Without it: an illegal character in a `commonTest` name is found only when the iOS tests compile, and `allTests` and
`check` do not catch it earlier.

<!-- feature:native-test-names:end -->

<!-- feature:detekt-diff:begin -->
<a id="detekt-diff"></a>
## Detekt on changed files

*Optional — `detekt-diff`.*

`./gradlew detektDiff` runs detekt on only the files about to be committed. It uses the same config
(`detekt.yml`), baseline and plugins as `detekt`, so findings match the full run one to one, just scoped.

How to use it (paths are relative to the repository root):

```bash
./gradlew detektDiff -PdetektFiles=path/A.kt,path/B.kt
./gradlew detektDiff -PdetektFilesFile=changed.txt     # one path per line
```

Details of the task in the root `build.gradle.kts`:

- `-PdetektFiles` is comma separated. `-PdetektFilesFile` is for long lists, because the Windows shell refuses a command
  line of about 8000 characters; a relative file name is read from the repository root. The file may be UTF-8 (with or
  without a byte order mark) or UTF-16 with one, which is what Windows shells write. Both properties may be given, and
  the lists are joined.
- Files under `/build/`, `/generated/`, `/.gradle/`, `/src/test/`, `/build-logic/` and `src/<target>Test/` are skipped,
  the same exemptions as the full run. The filter is applied in code on the path relative to the root, because Gradle's
  exclude patterns match an explicitly passed file by name only.
- A path that is no longer on disk (a deletion in a list built from `git status`) is skipped and named in the output. If
  none of the paths exist the task fails: `detektDiff: none of the N requested path(s) exist`. A path that is a directory
  fails with `detektDiff: a list names a directory, not a file`.

Without it: only the full `detekt` run is available before a commit.

<!-- feature:detekt-diff:end -->

<!-- feature:build-checks:begin -->
<a id="build-checks"></a>
## Repo-wide source guards

*Optional — `build-checks`.*

`build-checks/` is a plain JVM module of build tooling; nothing in it ships in an app. Its tests read the Kotlin sources of
every module as text and fail the build when a convention that used to hold "by convention" is broken. Each rule below
is a guard in it.

How it works:

- The scan is a rule about paths (every `.kt` under any `src/` directory), not a list of modules, so a new module is
  covered the day it appears. Helpers are in `KotlinSource.kt` (`kotlinSourcesUnderSrc`, `isTestSourcePath`,
  `stripKotlinComments`), tested by `KotlinSourceTest`.
- `:build-checks:test` is a dependency of `:app:testDebugUnitTest`, `:app:allTests`, `:app:check` and the root `check`
  (the block at the end of the root `build.gradle.kts`). Running the app's tests therefore cannot skip the guards.
- The scanned sources are inputs of the test task, so an edit anywhere reruns the guards instead of leaving them
  UP-TO-DATE. The repository root reaches the tests through the `template.repoRoot` system property, set by an untracked
  argument provider, so the task stays cacheable across checkouts.
- Each guard tests its own finders with positive and negative samples, so "found nothing" cannot pass because a finder
  went blind.

How to use it:

```bash
./gradlew :build-checks:test
```

To add a guard, write a test class in `build-checks/src/test/kotlin/com/example/template/buildchecks/`, read the repository
through `template.repoRoot`, and test the finder with samples. If the guard reads a file that is not a Kotlin source
under `src/`, declare it as an input of the test task in `build-checks/build.gradle.kts`, or an edit to it will not rerun
the guard.

Limits: a module-boundary check (which module may depend on which) does not exist yet.

Without it: none of the guards below, and no module `build-checks`.

<!-- feature:build-checks:end -->

<!-- feature:guard-flaky-tests:begin -->
<a id="guard-flaky-tests"></a>
## Flaky test patterns guard

*Optional — `guard-flaky-tests`.* Needs `build-checks`.

`FlakyPatternGuardTest` (finders in `FlakyPattern.kt`) fails the build on constructs that make tests depend on the
machine, unless a written reason stands on the line. Scope: test sources (`src/test`, `src/<target>Test`) and every
source set of `core/test-utils`.

| Rule id | Forbidden | Use instead |
|---|---|---|
| `thread-sleep` | `Thread.sleep(` | virtual time in `runTest`, a `CompletableDeferred`, a bounded `withTimeout` |
| `real-dispatcher` | `Dispatchers.Default`, `Dispatchers.IO`, `DefaultAppDispatchers()` | `TestAppDispatchers` or a `StandardTestDispatcher` on the test's scheduler |
| `unowned-scope` | `CoroutineScope(` in a file that never cancels anything (no `.cancel(` or `cancelAndJoin`) | `backgroundScope` of `runTest`, or cancel the scope in `@After` |

Justify a use in place, on its line or in the comment lines right above it:

```kotlin
// flaky-guard-allow(real-dispatcher): 64 callers on real threads race for the one delete, that race is the subject
```

- The reason has at least 20 characters and says why the real thread or real time is the subject of the test.
- A reason that postpones the fix ("TODO", "for now", "temporary", "workaround", "not yet", ...) is rejected.
- `flaky-guard-allow-file(<rule>): ...` anywhere in a file justifies every use of that rule in it.
- An allowance with an unknown rule or no real reason fails too.
- There is no baseline file: an old use is explained or removed, never recorded.

Without it: sleeps, real dispatchers and unowned scopes in tests are not checked.

<!-- feature:guard-flaky-tests:end -->

<!-- feature:guard-main-dispatcher:begin -->
<a id="guard-main-dispatcher"></a>
## Main dispatcher guard

*Optional — `guard-main-dispatcher`.* Needs `build-checks`.

`MainDispatcherSourceGuardTest` keeps `Dispatchers.setMain` and `Dispatchers.resetMain` out of test sources. A test that
calls them directly can forget the reset, and the leak then shows up in the next test of the same JVM fork. Tests install
and restore `Dispatchers.Main` through `MainDispatcherGuard` (`core/test-utils`), with `install` and `release`.

How it works: the test strips comments from every test source (and the test helpers of `core/test-utils`) and fails on a
line that contains `setMain(` or `resetMain(`. The failure message names `path:line` of each call and says to use
`MainDispatcherGuard`. The exceptions are listed by full path: `MainDispatcherGuard.kt`, its own test, and the guard test
itself.

Without it: a test can set the main dispatcher and forget to reset it.

<!-- feature:guard-main-dispatcher:end -->

<!-- feature:guard-low-level-sync:begin -->
<a id="guard-low-level-sync"></a>
## Low-level sync guard

*Optional — `guard-low-level-sync`.* Needs `build-checks`.

`LowLevelSyncGuardTest` (finder in `LowLevelSync.kt`, finder tests in `LowLevelSyncScannerTest`) fails the build on
low-level synchronisation in production code unless a `// sync:` proof stands directly above it.

Scope: every `.kt` under `src/<set>/` where `<set>` is not a test source set, outside `core/test-utils`, `build-checks`,
`detekt-rules` (when present), `baselineprofile` and `tools`.

Forbidden without a proof: `@Volatile`; `Atomic*` (JVM, `kotlin.concurrent.atomics`, atomicfu); `@Synchronized` and
`synchronized(...)`; `ReentrantLock` and the other `java.util.concurrent` locks and latches; the Apple locks (`NSLock`,
`dispatch_semaphore_*`, `pthread_mutex_*`, ...); `SynchronizedObject`. Not forbidden: coroutine tools (`Mutex`,
`Semaphore`, `StateFlow`) and thread-safe collections (`ConcurrentHashMap`). The preferred tools are the coroutine API:
confine the state to one dispatcher, guard it with a `Mutex`, hold it in a `MutableStateFlow` (`update`,
`compareAndSet`), or use a `Channel`.

When nothing in the coroutine API fits, the proof is the first line of the comment block directly above the line that
uses the primitive (a blank line breaks the association; a KDoc counts):

```kotlin
// sync: CALLBACK — `host` is written in the activity's onDestroy on the main thread, while a request reads `host`
// on the caller's coroutine thread; that lifecycle callback is not suspend, so a Mutex cannot be taken there.
synchronized(lock) { ... }
```

| Reason | The proof has to say |
|---|---|
| `CALLBACK` | which platform or library callback arrives on a thread outside coroutines, and which other thread touches the member |
| `NON_SUSPENDING` | which interface or entry point forces a non-suspend API, and who calls it from which threads |
| `PRIMITIVE` | which higher-level primitive (claim once, latch, gate) the member implements, so callers never touch the low-level tool |
| `ONCE` | who races for a one-time initialisation or once-only claim and what must happen exactly once |

The separator is an em dash with a space on each side. The proof has at least 60 characters, names the shared member in
backticks, and does not postpone the fix (the same deferral words as the flaky guard). Comments and string contents are
blanked before the search, so a mention in prose is not a use; import lines are not uses, the declaration is.

Limits: the guard checks the form. That the proof is true, and that a `Mutex`, a confined dispatcher or a `StateFlow` truly
does not fit, is for the reviewer. There is no baseline file and no regenerate mode.

Without it: locks and atomics can enter production code without a stated reason.

<!-- feature:guard-low-level-sync:end -->

<!-- feature:guard-robolectric-leak:begin -->
<a id="guard-robolectric-leak"></a>
## Robolectric leak-rule guard

*Optional — `guard-robolectric-leak`.* Needs `build-checks`.

`RobolectricLeakGuardWiringTest` fails the build when a Robolectric test class does not carry the coroutine leak rule.
The rule is `MainDispatcherRule` (`core/test-utils`), written as:

```kotlin
@get:Rule(order = -1000) val mainLeakGuard = MainDispatcherRule()
```

It fails a test that leaves a coroutine running on `Dispatchers.Main` or on a tracked app dispatcher, naming the coroutine
and the code that launched it. Robolectric has no hook that applies a rule to every test, so the rule is written in each
class and this test keeps the next class from being written without it.

How it works:

- The check is per class: each `@RunWith(RobolectricTestRunner::class)` (or the parameterized runner) needs a rule member
  in its own body (`@get:Rule` or `@Rule` on a property initialised with `MainDispatcherRule(...)`), or a base class in the
  sources, at any depth, that has one.
- A mention in a comment, or a plain property without the annotation, does not count.
- `MainDispatcherRuleTest` is exempt because it builds the rule by hand.

When the rule reports a leak, fix its owner (destroy the component, cancel the scope the test built); there is no
allow-list.

Without it: a Robolectric test class can be written without the leak rule, and a leaked coroutine goes unnoticed there.

<!-- feature:guard-robolectric-leak:end -->

<!-- feature:power-assert:begin -->
<a id="power-assert"></a>
## Readable assertion failures

*Optional — `power-assert`.*

A failing bare `assertTrue` or `assertFalse` in a test prints the value of every sub-expression instead of just
`Assertion failed`. The compiler plugin rewrites the failure message only; it changes no verdict.

How it works: `configurePowerAssert()` in `build-logic/src/main/kotlin/convention/KmpLibraryConventionPlugin.kt` configures
the Kotlin Power-Assert plugin for every module that uses the `convention.kmp.library` plugin:

- functions: `kotlin.test.assertTrue`, `kotlin.test.assertFalse`, `kotlin.assert`;
- included source sets: `commonTest`, `androidUnitTest`, `iosTest`, so a production source set can never pick up the
  rewrite.

`assertEquals` is deliberately not in the list, because it already prints both sides. The plugin comes from the version
catalog (`kotlinPowerAssert`) and is declared once in the root `build.gradle.kts` with `apply false`.

How to use it: nothing to do; write `assertTrue(items.size == expected && items.all { it.ready })` and a failure shows each
part's value. To cover another assertion function, add its fully qualified name to the `functions` list.

Without it: a failing `assertTrue` or `assertFalse` reports only `Assertion failed`.

<!-- feature:power-assert:end -->
