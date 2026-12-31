# KMP Template

A Kotlin Multiplatform + Compose Multiplatform app for Android and iOS: one shared UI, one shared business layer,
thin native shells.

<!-- template:start -->
**What it is for.** This repository is a ready-made starting point for such an app, with the engineering work that
usually takes the first months of a project already done. A new project normally starts empty: no build conventions, no code-quality rules, no test kit, no
network and session layer, no release pipeline. This repository is a complete, working app frame with all of that
wired and documented. You clone it, run one script, and get your own project — with your name and package, with
exactly the mechanisms you chose, and with a clean git history. It is a template, not a dependency: nothing is
published to an artifact repository, and the created project never refers back to this one.
<!-- template:end -->

**Stack:** Kotlin 2.5 · Compose Multiplatform 1.12 (Material 3) · Decompose + DecomposeNavigator ·
Koin · Ktor · kotlinx.serialization · Room KMP · Coil 3 · KMPToolkit (storage, language, system bars,
logging, uploader) · Firebase (optional) · detekt with project rules · Robolectric · Maestro.

<!-- template:start -->
## How to use it

```bash
git clone git@github.com:jamal-wia/kmp-template.git
cd kmp-template
./scripts/init.sh --name "My App" --package com.company.myapp
```

The script copies the template to `../MyApp` (`--dest` to choose), renames the package (code and directories), the
project name, the display name and the bundle ids, generates a fresh debug keystore, writes `local.properties`, and
creates a git repository with one commit. The template stays untouched. `--project MyApp` sets the Gradle/Xcode name
when it should differ from the display name.

Choosing what the project gets — three modes:

```bash
./scripts/init.sh --name "My App" --package com.company.myapp                           # everything (default)
./scripts/init.sh --name "My App" --package com.company.myapp --without dev-menu,screenshots   # everything but these
./scripts/init.sh --name "My App" --package com.company.myapp --features splash-screen,outbox-background-wake   # only these
./scripts/init.sh --list-features                                                       # the names
```

`--features none` gives the bare frame. What a chosen feature needs is added and named; dropping a feature that a kept
one needs stops the script with both names. Details: [docs/creating-a-project.md](docs/creating-a-project.md).

Then, in the new project: replace the sample feature with real ones, set the backend URLs in `BackendEnvironment`, the
palette in `core/designsystem/.../theme/Palettes.kt`, the icons, and the Apple team id in
`iosApp/Configuration/Config.xcconfig`.

## Documentation

- This README: the short list of every mechanism, then the architecture and the everyday commands.
- [docs/](docs/README.md): the full description of every mechanism, one file per group.
<!-- template:end -->

<!-- features:start -->
## What this template adds to a plain KMP project

Everything below is already wired and working. **Base** items are the frame every project gets. An item
with a `name` is optional: `scripts/init.sh` takes `--features name,name` (only these),
`--without name,name` (everything but these) or neither (everything); `--list-features` prints the list.
Each title links to the full description of the mechanism in `docs/`.

### Build and machine

In detail: [docs/build-and-machine.md](docs/build-and-machine.md).

- [**Pinned Gradle wrapper**](docs/build-and-machine.md#gradle-wrapper) — every machine builds with the same Gradle version, downloaded from the official address and checked before it runs.
- [**One version catalog**](docs/build-and-machine.md#version-catalog) — every library, plugin and version is written once in `gradle/libs.versions.toml`, and all KMPToolkit artifacts share one version, so an upgrade is a one-line change.
- [**Language versions in the catalog**](docs/build-and-machine.md#toolchain-versions) — the Kotlin version, the Java bytecode level and the Swift language mode are written next to each other in `gradle/libs.versions.toml`, and Android and iOS read them there.
- [**App identity in one place**](docs/build-and-machine.md#app-identity) — the app id, product name, version code and version name are written once in the catalog, and the Gradle project name, the Android build, the scripts and the iOS build all read them.
- [**Convention plugins**](docs/build-and-machine.md#convention-plugins) — targets, SDK levels, the JVM level, the Compose compiler, Room and Robolectric are set up once in the `build-logic` composite build, so a module's `plugins` block says what the module is and modules refer to each other as `projects.core.util`.
- [**Sized Gradle and Kotlin heaps**](docs/build-and-machine.md#gradle-heap) — the Gradle daemon gets 8 GB and the Kotlin daemon 3 GB, enough for the Kotlin/Native release compile that makes the iOS archive.
- [**Pinned build JDK**](docs/build-and-machine.md#jdk-pin) — the Gradle daemon always runs on the same JetBrains JDK 21, downloaded on a fresh machine, so a terminal build and an IDE build share one daemon.
- [**Android Gradle flags**](docs/build-and-machine.md#android-build-flags) — the deliberate AGP properties, among them the two flags that let `com.android.library` sit next to `kotlin.multiplatform` under AGP 9, are set in `gradle.properties` and repeated for the convention plugins' build.
- [**Git ignore rules**](docs/build-and-machine.md#gitignore) — build output, IDE state, keystores, local properties and per-developer files stay out of git while the files that have to be shared stay tracked.
- [**JDK download resolver**](docs/build-and-machine.md#toolchain-resolver) — Gradle can fetch a missing JDK for a toolchain or for the daemon pin from the foojay catalog instead of failing on a fresh machine.
- [**Git worktree builds**](docs/build-and-machine.md#worktree-support) — a git worktree builds without a hand-made `local.properties`: the main checkout's file and Android SDK are used underneath its own, and the release keystore is looked up in both.
- [**Stray-space check on the SDK path**](docs/build-and-machine.md#sdk-dir-check) — an `sdk.dir` that ends in a space, as Windows `echo` writes it, is refused with a message that names the cause instead of failing later on a missing NDK.
- [**Build cache and parallel builds**](docs/build-and-machine.md#build-cache-parallel) (`build-cache-parallel`) — the Gradle build cache, parallel project execution and parallel IDE sync are switched on to shorten builds.
- [**Configuration cache pinned off**](docs/build-and-machine.md#configuration-cache-off) (`configuration-cache-off`) — the Gradle configuration cache is switched off on purpose, because a cached configuration once served stale source-set wiring.
- [**One Gradle build at a time**](docs/build-and-machine.md#gradle-queue) (`gradle-queue`) — `gradlew` and `gradlew.bat` queue behind a build of the same project that is already running on the machine, instead of two builds fighting for memory and cores.
- [**Builds on Windows and Linux**](docs/build-and-machine.md#windows-host) (`windows-host`) — on a host that is not macOS the iOS and Apple tasks are disabled so `allTests` and `check` run their Android and JVM parts, and Kotlin module names carry no `:`, so Compose reports can be written on Windows.
- [**Line endings and binary files**](docs/build-and-machine.md#git-attributes) (`git-attributes`) — `gradlew` and shell scripts stay LF, `.bat` files stay CRLF, and jars, images and keystores are never treated as text, whatever the developer's git settings.
- [**Test hang and memory watchdog**](docs/build-and-machine.md#hang-guard) (`hang-guard`) — a test that never ends is killed, named and fails the build with a thread dump; a test worker that ran out of memory is ended by that name, with what fills it and the test classes after which the memory stayed in use; slow tests are reported.
- [**Fresh test workers**](docs/build-and-machine.md#test-worker-recycling) (`test-worker-recycling`) — the app's test workers are replaced by fresh ones after a fixed number of test classes, so what a worker accumulates, and with it whether the suite passes, does not depend on how many forks the machine runs.
- [**Compose stability file**](docs/build-and-machine.md#compose-stability) (`compose-stability`) — `compose-stability.conf` lists immutable library types (dates, durations) that the Compose compiler must treat as stable, so composables that take them can skip recomposition.

### Code quality

In detail: [docs/code-quality.md](docs/code-quality.md).

- [**Strict static analysis**](docs/code-quality.md#detekt) — `./gradlew detekt` runs detekt and its formatting rules over the production code with a config tuned for Compose, and any single finding fails the build.
- [**Project's own detekt rules**](docs/code-quality.md#custom-detekt-rules) (`custom-detekt-rules`) — a detekt plugin module where this project's conventions become rules that run with `./gradlew detekt`; every rule below is a separate choice.
- [**Explicit types rule**](docs/code-quality.md#rule-explicit-types) (`rule-explicit-types`) — a declaration whose initializer does not show its type has to be annotated, so `val repo = create()` is reported while `val count = 0` is not.
- [**Koin rule helpers**](docs/code-quality.md#rule-koin-support) (`rule-koin-support`) — the shared reader of Koin definitions that the Koin rules are built on; any of those rules brings it in.
- [**Koin single needs a reason**](docs/code-quality.md#rule-koin-single-reason) (`rule-koin-single-reason`) — `factory` is the default: a Koin `single` must carry a `// single: <REASON>` tag, and that tag may not stand above a `factory`.
- [**Koin bind, not type argument**](docs/code-quality.md#rule-koin-bind-over-type-argument) (`rule-koin-bind-over-type-argument`) — `single { Impl() } bind Api::class` is written instead of `single<Api> { Impl() }`, so what a definition registers is visible.
- [**Koin dependencies in typed locals**](docs/code-quality.md#rule-koin-no-inline-get) (`rule-koin-no-inline-get`) — a Koin definition declares each dependency once as a typed local at its top instead of calling `get()` inline.
- [**No lambdas into Koin constructors**](docs/code-quality.md#rule-koin-no-function-arguments) (`rule-koin-no-function-arguments`) — a class built in a Koin definition takes the objects it calls, not lambdas, so every port is a named interface with an adapter.
- [**Property used before declaration**](docs/code-quality.md#rule-property-before-declaration) (`rule-property-before-declaration`) — a property read or written from an `init` block before its own declaration has run is reported, instead of silently seeing null or zero.
- [**Kotlin/Native-safe test names**](docs/code-quality.md#native-test-names) (`native-test-names`) — `detektTestNames` fails a backtick test name with a character Kotlin/Native rejects, which otherwise shows only in the iOS test compile, and every module's `check` and `allTests` run it.
- [**Detekt on changed files**](docs/code-quality.md#detekt-diff) (`detekt-diff`) — `./gradlew detektDiff -PdetektFiles=…` runs detekt on just the files about to be committed, with the same configuration as the full run.
- [**Repo-wide source guards**](docs/code-quality.md#build-checks) (`build-checks`) — a plain JVM module whose tests read the sources of every module as text and fail the build when a convention is broken; it runs inside the ordinary test gate, so it cannot be skipped.
- [**Flaky test patterns guard**](docs/code-quality.md#guard-flaky-tests) (`guard-flaky-tests`) — `Thread.sleep`, real dispatchers and unowned coroutine scopes in tests fail the build unless a written reason stands on the line.
- [**Main dispatcher guard**](docs/code-quality.md#guard-main-dispatcher) (`guard-main-dispatcher`) — tests may call `Dispatchers.setMain` and `resetMain` only through `MainDispatcherGuard`, so a reset cannot be forgotten.
- [**Low-level sync guard**](docs/code-quality.md#guard-low-level-sync) (`guard-low-level-sync`) — `@Volatile`, atomics, locks and `synchronized` in production code fail the build unless a `// sync:` proof stands directly above them.
- [**Robolectric leak-rule guard**](docs/code-quality.md#guard-robolectric-leak) (`guard-robolectric-leak`) — every Robolectric test class has to carry the coroutine leak rule, itself or through a base class, so a leaked coroutine fails its own test.
- [**Readable assertion failures**](docs/code-quality.md#power-assert) (`power-assert`) — a failing bare `assertTrue` or `assertFalse` in a test prints the value of every sub-expression instead of just `Assertion failed`.

### Testing

In detail: [docs/testing.md](docs/testing.md).

- [**Test tags registry**](docs/testing.md#test-tags) — `TestTags` is the one source of `Modifier.testTag` strings, an object per screen, shared by production screens, UI tests and end-to-end flows.
- [**Shared test kit**](docs/testing.md#test-kit) — `:core:test-utils` is a domain-free library of test helpers, opted in to the coroutines test API, that every module's tests use and that never ships in the app.
- [**Main dispatcher guard**](docs/testing.md#main-dispatcher-guard) — `MainDispatcherGuard` owns `Dispatchers.Main` in a test and fails the test that leaves a coroutine running on it, naming the coroutine and where it was launched.
- [**Robolectric main-thread rule**](docs/testing.md#main-dispatcher-rule) — `MainDispatcherRule` is the same guard as a JUnit 4 rule for Robolectric tests, with a 120 second limit that turns a hung test into a failing one.
- [**Coroutine leak tracker**](docs/testing.md#coroutine-leak-tracker) — `CoroutineLeakTracker` records where each coroutine was launched and reports the ones a test left running.
- [**Test dispatchers**](docs/testing.md#test-dispatchers) — `TestAppDispatchers` and its siblings give production code eager, queued or leak-tracked dispatchers on the test's scheduler.
- [**Fake HTTP client**](docs/testing.md#fake-http) — `mockClient { }`, `fixedClient` and `recordRequest` build a Ktor client from one handler, with the app's JSON settings.
- [**Test tags as resource ids**](docs/testing.md#test-tags-resource-ids) — `Modifier.testTagsAsResourceId()` exposes every test tag as an Android resource id for UI Automator, Appium, Maestro and `scripts/ui.sh`.
- [**Test gates**](docs/testing.md#test-gates) (`test-gates`) — `SuspendGate`, `CancellationProbe` and `runTestWithGates` park a coroutine on purpose and open every gate when the test ends, so a broken test fails instead of hanging.
- [**Real-time waits and thread joins**](docs/testing.md#real-time-waits) (`real-time-waits`) — `withRealTimeout`, `awaitRealCondition` and the thread, latch and future joins wait on the real clock with a bound and fail naming what they waited for.
- [**Test-owned scope**](docs/testing.md#owned-scope) (`owned-scope`) — `TestScope.ownedScope(dispatcher)` runs its work under `advanceUntilIdle()` and is cancelled when `runTest` ends, unlike `backgroundScope`.
- [**Test clocks**](docs/testing.md#test-clocks) (`test-clocks`) — `FixedClock`, `MovableClock` and `VirtualClock` give time-dependent code a clock the test controls.
- [**Flow recording**](docs/testing.md#flow-recording) (`flow-recording`) — `TestScope.recordIn(flow)` collects emissions into snapshots without hanging on a flow that never completes.
- [**Fake HTTP engines**](docs/testing.md#fake-http-engines) (`fake-http-engines`) — `testHttpClient` and the fake, responding, inert and unreachable engines, with a request log, keep Ktor's mock engine off real threads.
- [**State keeper reload**](docs/testing.md#state-keeper-reload) (`state-keeper-reload`) — `StateKeeperDispatcher.reload()` round-trips Decompose state through its serializers, the path a restored process takes.
- [**Assertion kit**](docs/testing.md#assertion-kit) (`assertion-kit`) — collection, predicate, ordering, tolerance and text assertions whose failure messages print the elements.
- [**Source-reading helpers**](docs/testing.md#source-guard-helpers) (`source-guard-helpers`) — `repoRoot()`, `readRepoFile`, `kotlinFilesUnder`, `withoutKotlinComments`, `memberBody` and `braceBody` are the pieces an architecture test that reads the real source is built from.
- [**Screenshots without a device**](docs/testing.md#screenshots) (`screenshots`) — `./gradlew screenshot -Psource=…` renders a composable, a snippet file, a module's previews or all previews into PNG files, in every theme, language and size.

### App frame

In detail: [docs/app-frame.md](docs/app-frame.md).

- [**Idempotent app start-up**](docs/app-frame.md#app-startup) — one process-wide start, guarded by an atomic flag, brings up the DI graph and the outbox engine once, however many entry points (application, app delegate, first scene) ask for it.
- [**Koin dependency graph**](docs/app-frame.md#dependency-graph) — one Koin module per layer collected into one list, platform bindings per platform, and every definition written under the project's detekt rules.
- [**Screen registry and root stack**](docs/app-frame.md#navigation) — every screen is registered once, the root stack has a fixed id so it survives process death and rotation, and features reach other features' screens only through route ports.
- [**Sign-out returns to the start screen**](docs/app-frame.md#force-logout) — ending a session by force (sign-out, a rejected refresh token) returns the root navigation to the start screen, and the handler belongs to one Activity instance so a late teardown cannot clear a new one's.
- [**Build types and build flags**](docs/app-frame.md#build-types) — one Gradle table classifies every Android build type as a developer build or not and names its backend variant, the code reads the answer through one `buildFlags` value on both platforms, and an unclassified build type fails at configuration.
- [**Backend environments**](docs/app-frame.md#backend-environments) — the backend URLs of production and staging are written in one place, and a build starts on the one its build type implies.
- [**Release shrinking and lint rules**](docs/app-frame.md#release-shrinking) — R8 runs on release builds with keep rules for the serialized navigation configs, resource shrinking stays off because Compose resources are assets, and a lint file records each ignored check with its reason.
- [**Backups switched off**](docs/app-frame.md#backups-off) — Android auto backup is off so the secure session can never be restored on another device.
- [**Edge-to-edge and system bars**](docs/app-frame.md#edge-to-edge) — the app draws edge-to-edge with transparent system bars whose icons follow the theme, on Android and through a bridge to the SwiftUI host on iOS.
- [**Unit test task defaults**](docs/app-frame.md#test-task-defaults) — unit test tasks get the heap, the JVM flag and the parallel forks that Robolectric needs, failed-test logging with full stacks, and the activity stubs its Compose rule starts.
- [**iOS framework export**](docs/app-frame.md#ios-framework) — the Compose code is built into one static iOS framework with a bundle id derived from the app id, exporting the modules Swift names.
- [**Debug dev menu**](docs/app-frame.md#dev-menu) (`dev-menu`) — a DEV badge in debug builds opens a dialog that switches the backend (production, staging, local or a custom address), signs out and restarts the app; release builds have none.
- [**Sample feature**](docs/app-frame.md#sample-feature) (`sample-feature`) — a complete reference slice (screens, use cases, repository, Room table, API, outbox handler, session cleaner, tests) to copy the shape of every new feature from; without it the app starts on an empty home screen.
- [**Theme and language switching**](docs/app-frame.md#app-settings) (`app-settings`) — the app follows the device theme and language or a choice the user saved, applied to every string, the locale, the layout direction and the theme.
- [**Settings screen**](docs/app-frame.md#settings-feature) (`settings-feature`) — a screen where the user picks the theme and the language and sees the app version, opened from the sample list.
- [**Baseline profile**](docs/app-frame.md#baseline-profile) (`baseline-profile`) — a separate module records a cold start on a device and writes the baseline profile that the release build ships, so the app starts faster after install.
- [**Debuggable release build type**](docs/app-frame.md#release-debuggable) (`release-debuggable`) — a `releaseDebuggable` build type: the release code path, debuggable and not minified, for stepping through release behaviour on a device.
- [**Build type guard tests**](docs/app-frame.md#build-type-guards) (`build-type-guards`) — a behaviour matrix of every build type and iOS configuration is checked against the Gradle table, the values the build recorded and the xcconfig files, and a source guard stops code from reading the build type anywhere else.
- [**Dependency graph test**](docs/app-frame.md#koin-graph-test) (`koin-graph-test`) — a test starts the whole production Koin graph and resolves its entry points, and checks that every layer registers its session cleaner, so a missing binding fails the build instead of the launch.
- [**Outbox store contract test**](docs/app-frame.md#outbox-contract-test) (`outbox-contract-test`) — the Room outbox store runs against the uploader library's own contract suite (dedup, order, leases, parking, wipes) on the real table.
- [**Translation parity test**](docs/app-frame.md#locale-parity-test) (`locale-parity-test`) — a test fails the build when a translation has a different set of strings from the default language in any module.
- [**Image loading**](docs/app-frame.md#image-loading) (`image-loading`) — Coil is the app's image loader and fetches through its own HTTP client, which carries no token and no device headers, so a third-party image host never sees them.
- [**Splash screen handover**](docs/app-frame.md#splash-screen) (`splash-screen`) — the Android system splash shows the launcher icon and hands over to the app theme on the first frame.

### UI kit

In detail: [docs/ui-kit.md](docs/ui-kit.md).

- [**Design tokens and theme**](docs/ui-kit.md#design-theme) — colours, type, shapes, spacing and sizes are named tokens read through `AppTheme.*` and mirrored into `MaterialTheme`, so stock Material 3 components follow the palette and a rebrand is one palette file.
- [**Preview theme**](docs/ui-kit.md#preview-theme) — `AppPreviewTheme` styles `@Preview`s and UI tests without Koin or settings, and debug builds carry the Compose tooling that renders previews.
- [**Shared strings and icons**](docs/ui-kit.md#shared-resources) — the design system publishes localised strings (retry, loading, empty, back, error messages) and icons in English, Russian and Arabic for every UI module.
- [**Buttons with a loading state**](docs/ui-kit.md#app-buttons) — `AppPrimaryButton` swaps its label for a spinner and ignores clicks meanwhile (a double-tap guard), with secondary and text variants that wrap at large fonts.
- [**Text field**](docs/ui-kit.md#app-text-field) — `AppTextField` is a labelled field that leaves the value to the caller and shows its error in red under the field.
- [**Top bar**](docs/ui-kit.md#app-top-bar) — `AppTopBar` has a centred title, a back arrow that mirrors in right-to-left languages, a test-tagged back button and an actions slot.
- [**Loading, error and empty states**](docs/ui-kit.md#screen-states) — `AppLoadingState`, `AppErrorState` with retry, `AppEmptyState` and `AppInlineErrorFooter` give every screen the same localised, test-tagged states.
- [**Localised API error text**](docs/ui-kit.md#api-error-text) — `ApiErrorKind.toUiText()` maps each failure kind of a call to one shared localised message.
- [**Context-free UI text**](docs/ui-kit.md#ui-text) — `UiText` lets a view model carry a localisable message without a `Context`; it is read in a composable or in a coroutine for notifications and workers.
- [**Immutable collections**](docs/ui-kit.md#immutable-collections) — `ImmutableList`, `ImmutableMap` and `ImmutableSet` wrap read-only collections so Compose can skip recomposition, with copy-on-write helpers.
- [**App version value**](docs/ui-kit.md#app-version) — `AppVersion(name, code)` is built from the generated build constants and handed to the network headers and the settings screen.
- [**The @NoDetekt exemption**](docs/ui-kit.md#no-detekt) — `@NoDetekt` exempts a reviewed class or function from the detekt rules that honour it.
- [**Palette contrast test**](docs/ui-kit.md#contrast-test) (`contrast-test`) — `ContrastTest` fails the build when a text and background pair of the light or dark palette falls below WCAG AA.
- [**Font scale**](docs/ui-kit.md#font-scale) (`font-scale`) — `AppTheme(fontScale)` multiplies the system font size for an in-app text-size setting, and `withoutFontScale` / `scaledLikeText` keep fixed-size graphics and text boxes right at any size.
- [**User avatar**](docs/ui-kit.md#user-avatar) (`user-avatar`) — `UserAvatar` shows a photo through Coil over initials (up to two letters, `?` when empty) that ignore the font size.
- [**Count badge**](docs/ui-kit.md#count-badge) (`count-badge`) — `AppCountBadge` is hidden at zero, shows `99+` above 99 and grows with the text.
- [**Offline banner**](docs/ui-kit.md#offline-banner) (`offline-banner`) — `OfflineBanner` slides in while the device is offline, driven by the connectivity observer.
- [**Confirm and message dialogs**](docs/ui-kit.md#app-dialogs) (`app-dialogs`) — `AppConfirmDialog` (with a destructive colour) and `AppMessageDialog` give questions and outcomes one look and shared test tags.
- [**Bottom sheet**](docs/ui-kit.md#bottom-sheet) (`bottom-sheet`) — `AppBottomSheet` opens fully expanded, so a half-open sheet never hides the action.
- [**One-time code field**](docs/ui-kit.md#otp-field) (`otp-field`) — `AppOtpField` draws one cell per digit over a single hidden text field, so paste and SMS autofill work, with digits only and an error outline.
- [**Password field**](docs/ui-kit.md#password-field) (`password-field`) — `AppPasswordField` hides its text with a Show/Hide toggle that survives rotation.
- [**Skeleton placeholder**](docs/ui-kit.md#skeleton-placeholder) (`skeleton-placeholder`) — `AppSkeleton` is a pulsing placeholder whose alpha is read in the draw phase, so it never recomposes.
- [**Form screen container**](docs/ui-kit.md#form-container) (`form-container`) — `FormScreenContainer` scrolls, stays above the keyboard, caps its width on tablets and clears focus on a tap outside.
- [**One-off message bus**](docs/ui-kit.md#transient-messages) (`transient-messages`) — `TransientMessageBus` carries one-off messages that a rotation does not replay, shown as a snackbar by `ObserveTransientMessages`.
- [**Plural strings for any language**](docs/ui-kit.md#plural-fallback) (`plural-fallback`) — `appPluralStringResource` shows a single form for a language without CLDR plural rules instead of crashing Compose.
- [**Email validator**](docs/ui-kit.md#email-validator) (`email-validator`) — `EmailValidator` checks an address structurally without a regular expression, so it runs on every platform.
- [**Password validator**](docs/ui-kit.md#password-validator) (`password-validator`) — `PasswordValidator` returns the first unmet rule (too short, no capital, no digit) of a password.
- [**Name validator**](docs/ui-kit.md#name-validator) (`name-validator`) — `NameValidator.hasInvalidChars` accepts letters of any script, spaces, hyphens and apostrophes in a person's name.
- [**Duration formatting**](docs/ui-kit.md#duration-format) (`duration-format`) — `formatSecondsToMinutesSeconds` turns seconds into `mm:ss`.
- [**Current time in milliseconds**](docs/ui-kit.md#current-time-millis) (`current-time-millis`) — `currentTimeMillis()` reads the system clock on every platform through `kotlin.time`.

### Network, session, data

In detail: [docs/network-session-data.md](docs/network-session-data.md).

- [**HTTP client**](docs/network-session-data.md#http-client) — one Ktor client per platform engine with JSON that tolerates new server fields, timeouts, request logging that never prints bodies or tokens, and a default base URL.
- [**Typed API results**](docs/network-session-data.md#typed-results) — every call returns a sealed result (success, failure with the server's error, network error) and never throws except on cancellation, and a failure maps to a user-facing error kind.
- [**Start-up configuration snapshot**](docs/network-session-data.md#app-config) — an immutable snapshot of the backend address and debug flag is built before the DI graph starts and never changes in place.
- [**Bearer token with one refresh**](docs/network-session-data.md#token-refresh) — the access token is read from storage per request, a 401 from the backend triggers exactly one single-flight refresh and one re-send, and a rejected refresh token ends the session.
- [**Backend origin guard**](docs/network-session-data.md#backend-origin-guard) — the token goes only to the backend's exact origin, and a base URL that is not absolute is rejected when the client is built.
- [**Requests pinned to their session**](docs/network-session-data.md#session-pinning) — each request is stamped with the session it was sent under and is never re-sent under another user.
- [**Secure session storage**](docs/network-session-data.md#token-storage) — the session (tokens, user id, session id) lives in the platform's secure store, survives a reboot's keychain delay, and a damaged entry is discarded and reported once.
- [**Session manager**](docs/network-session-data.md#session) — a forced logout runs every layer's session cleaner concurrently, each bounded and isolated, then navigates, and a session ends once however many parties notice.
- [**Room database**](docs/network-session-data.md#room-database) — one Room database for the app with schema export, an empty migration list, bundled SQLite on both platforms and a per-platform file path.
- [**Transactional outbox**](docs/network-session-data.md#outbox) — work owed to the backend is queued in the app database in the same transaction as the local write, survives process death, waits for the network, retries with back-off and parks poison items, and the platform wakes it (WorkManager, background task).
- [**Connectivity observer**](docs/network-session-data.md#connectivity) — a flow says whether the device is online, from the platform's network callbacks, starting optimistic.
- [**Injected dispatchers and app scope**](docs/network-session-data.md#coroutines) — code takes its dispatchers and the process-lifetime scope as injected types instead of naming them, so tests can replace them.
- [**Logging**](docs/network-session-data.md#logging) — a tag logger with lazy messages, verbose in debug and warnings only in release, working before the DI graph starts.
- [**Analytics and crash reporter seams**](docs/network-session-data.md#analytics-seams) — features log events and non-fatal errors through two small interfaces with no-op defaults, so no feature names a vendor, and sign-out clears the user ids.
- [**Persisted app settings**](docs/network-session-data.md#settings-store) — the theme mode and the language are kept in the plain store, published as flows and applied to the platform, with a catalog of the supported languages.
- [**Device and app headers**](docs/network-session-data.md#device-headers) (`device-headers`) — every backend request carries the app version, build, variant, platform, OS, device model and a persistent device id, and only the backend's own origin receives them.
- [**Mock backend**](docs/network-session-data.md#mock-backend) (`mock-backend`) — a debug build can answer every request in process from per-feature mock responders, so the app runs end to end with no server.
- [**Open links in the browser**](docs/network-session-data.md#url-opener) (`url-opener`) — `UrlOpener` hands an absolute URL to the platform (browser or the app that owns the link) from shared code.
- [**Queue work until signed in**](docs/network-session-data.md#signed-in-constraint) (`signed-in-constraint`) — an outbox constraint that holds queued work back until a user is signed in, and releases it when a session starts.
- [**Retry on network failure**](docs/network-session-data.md#request-retry) (`request-retry`) — the HTTP client repeats a request that failed in transport, with exponential back-off and a cap, while its session is still current.
- [**Errors in the log reach the crash reporter**](docs/network-session-data.md#crash-log-bridge) (`crash-log-bridge`) — every error logged through the logger becomes a non-fatal crash report and every warning a breadcrumb.
- [**Crash written to a file**](docs/network-session-data.md#crash-capture) (`crash-capture`) — an uncaught exception is saved to a file before the process dies and logged as an error at the next start, on both platforms.

### Builds and release

In detail: [docs/builds-and-release.md](docs/builds-and-release.md).

- [**Project generator**](docs/builds-and-release.md#project-generator) — `scripts/init.sh` copies the template, renames the package, display name and bundle ids, and creates a git repository with one commit.
- [**Secrets and generated files ignored**](docs/builds-and-release.md#secrets-and-generated-ignores) — `.gitignore` keeps keystores, `local.properties`, Xcode user data and generated files out of git while the Xcode project and its shared schemes stay tracked.
- [**Beta build channel**](docs/builds-and-release.md#beta-channel) — a `beta` Android build type and an iOS Beta configuration run the release code path under their own `.beta` ids, so a QA build installs next to the store build.
- [**Release signing from local.properties**](docs/builds-and-release.md#release-signing) — the release, beta and release-debuggable builds are signed with a keystore named by the `signing.*` keys of the git-ignored `local.properties`, with a documented template file.
- [**adb UI helper**](docs/builds-and-release.md#adb-ui-helper) — `./scripts/ui.sh` dumps the screen, finds an element by test tag or text, taps, types and takes screenshots over adb, for manual and exploratory testing.
- [**Optional Firebase**](docs/builds-and-release.md#firebase) — analytics and Crashlytics on both platforms switch on when the project's `google-services.json` / `GoogleService-Info.plist` is present, and stay off (no-op implementations) otherwise.
- [**Push notifications**](docs/builds-and-release.md#push) — pushes from FCM (Android) and APNs (iOS) reach one event bus and router, a tapped notification opens the app with its data, and the device's push token goes out as a request header.
- [**First-time setup check**](docs/builds-and-release.md#setup-script) (`setup-script`) — `./scripts/setup.sh` checks the tools the build needs and writes `local.properties` with this machine's Android SDK.
- [**Android build script**](docs/builds-and-release.md#build-android) (`build-android`) — `./scripts/build-android.sh <debug|beta|release>` builds one Android variant and copies its APK (and AAB) into a folder, failing if nothing was produced.
- [**iOS archive script**](docs/builds-and-release.md#archive-ios) (`archive-ios`) — `./scripts/archive-ios.sh <Debug|Beta|Release>` builds a team-unsigned Xcode archive named by product, configuration and version, ready for whoever signs and uploads it.
- [**Build everything at once**](docs/builds-and-release.md#build-all) (`build-all`) — `./scripts/build-all.sh` builds every Android variant and every iOS archive into one folder, keeping the log of any variant that fails.
- [**Self-describing artifact names**](docs/builds-and-release.md#artifact-naming) (`artifact-naming`) — APKs and AABs are named `<project>-<variant>-v<code>-n<name>` (a timestamp for debug), so a build handed to someone says what it is without opening it.
- [**Shared debug keystore**](docs/builds-and-release.md#debug-keystore) (`debug-keystore`) — `debug.keystore` is committed, so every machine signs debug builds with the same key and a debug build installs over one made elsewhere.
- [**Maestro end-to-end flow**](docs/builds-and-release.md#maestro) (`maestro`) — `./scripts/maestro.sh` runs the smoke flow in `.maestro/` through the sample list, an item, its detail and the settings screens against the debug build.

### iOS shell

In detail: [docs/ios-shell.md](docs/ios-shell.md).

- [**Generated iOS identity**](docs/ios-shell.md#identity-xcconfig) — Gradle writes the app id, product name and version into the git-ignored `Identity.xcconfig`, and every Xcode scheme refreshes it before each build.
- [**Layered xcconfig files**](docs/ios-shell.md#xcconfig-layering) — `Config.xcconfig` holds the shared settings and one small file per configuration adds its bundle-id suffix, display name and build variant, so Debug, Beta and Release install side by side.
- [**Build variant key**](docs/ios-shell.md#build-variant-key) — each configuration names itself once as `APP_BUILD_VARIANT`, carried by `Info.plist`, and the Kotlin side reads it to know whether this is a debug, beta or release build.
- [**Kotlin framework build phase**](docs/ios-shell.md#kotlin-framework-phase) — an Xcode build phase runs `embedAndSignAppleFrameworkForXcode` so the shared Kotlin code is compiled and embedded on every build; user-script sandboxing is off so the phases can reach the Gradle outputs.
- [**UIKit app shell**](docs/ios-shell.md#uikit-shell) — a UIKit `AppDelegate` starts the Kotlin graph on every launch, background ones included, and a `SceneDelegate` builds the window with Compose only when a scene connects, so the shell controls the status bar and home indicator.
- [**Info.plist decisions**](docs/ios-shell.md#info-plist-keys) — 120 Hz on phones, no export-compliance prompt, the app's languages, the launch screen and the display name are set once in `Info.plist`.
- [**Stale identity check**](docs/ios-shell.md#identity-verify-phase) (`identity-verify-phase`) — the first Xcode build phase fails the build when `Identity.xcconfig` disagrees with the version catalog, which catches a build that bypassed the scheme or a pre-action that failed.
- [**Personal dev-team override**](docs/ios-shell.md#dev-team-override) (`dev-team-override`) — a developer runs Debug on their own iPhone with a free personal team through a git-ignored `DevTeam.xcconfig`, without touching the shared team setting.
- [**Outbox background wake**](docs/ios-shell.md#outbox-background-wake) (`outbox-background-wake`) — iOS wakes the app in the background to drain the outbox: the task handler registered at launch, its identifier and the background mode in `Info.plist`.

<!-- features:end -->

## Quick start

```bash
./scripts/setup.sh               # checks the tools, creates local.properties
./gradlew :app:assembleDebug     # Android
open iosApp/iosApp.xcodeproj     # iOS: scheme "iosApp Debug", any simulator
```

Requirements: Android Studio with the Android SDK, Xcode 16+, any JDK to start Gradle — the build
downloads JetBrains JDK 21 itself (`gradle/gradle-daemon-jvm.properties`).

<!-- feature:dev-menu:begin -->
A debug build runs on the in-process **mock backend** by default, so the app works with no server. The
**DEV** badge in the bottom corner (debug builds only) opens the dev menu: pick a backend, switch the
mock off, restart.
<!-- feature:dev-menu:end -->

## Project structure

```
app/                  the app shell: entry points (Android + iOS), DI graph, navigation registry,
                      Room database, Firebase glue
iosApp/               the Xcode project: AppDelegate, SceneDelegate, ComposeHostingController
feature/sample/       the reference feature — copy its shape for every new feature <!-- feature:sample-feature:line -->
feature/settings/     theme and language settings, app version <!-- feature:settings-feature:line -->
core/
  coroutines/         AppDispatchers, ApplicationScope
  util/               UiText, ImmutableList, ApiErrorKind, @NoDetekt
  logger/             TagLogger / ConsoleLoggable over kmptoolkit-logging
  platform/           expect/actual primitives: connectivity, build info
  session/            SessionManager, SessionCleaner, SessionEpoch
  network/            Ktor client, ApiResult, token storage + refresh
  settings/           ThemeMode, AppLanguage, AppSettingsRepository
  designsystem/       theme tokens bridged into MaterialTheme, components, shared strings
  database/           Room defaults (bundled SQLite) and database paths
  outbox/             kmptoolkit-uploader on Room: the transactional outbox
  analytics/          AnalyticsLogger, CrashReporter
  push/               PushTokenProvider, PushEventBus, the iOS push bridge
  testing/            TestTags
  test-utils/         test kit: dispatchers, leak guards, mock HTTP (see its README)
build-logic/          convention plugins — see build-logic/README.md
detekt-rules/         the project's own detekt rules — see detekt-rules/README.md <!-- feature:custom-detekt-rules:line -->
build-checks/         repo-wide source guards run by the test gate — see build-checks/README.md <!-- feature:build-checks:line -->
baselineprofile/      Baseline Profile generator for the release APK <!-- feature:baseline-profile:line -->
scripts/              project scripts: see the header of each
```

Dependencies point one way: `app` → `feature:*` → `core:*`. A feature never depends on another
feature: when it needs to open another feature's screen it asks a route port that the
app implements. A core module never depends on a feature.

Module build files state what the module is through convention plugins and list its dependencies —
nothing else. Targets, SDK levels and the Compose compiler setup live in `build-logic`.

## Architecture

### A feature

```
feature/<name>/src/commonMain/kotlin/<package>/feature/<name>/
  data/
    remote/       <Name>Api (Ktor, returns ApiResult), wire DTOs, the mock responder
    local/        Room entities and DAOs
    outbox/       outbox handlers for work owed to the backend
    <Name>RepositoryImpl, mappers, SessionCleaner
  domain/
    model/        domain models
    usecase/      one operation per class, invoked like a function
    <Name>Repository (interface)
  presentation/<screen>/
    <Screen>Component   state + logic (Decompose component)
    <Screen>State       one immutable data class
    <Screen>Screen      the stateless <Screen>Content(state, actions) + previews
  di/<Name>Module.kt
  <Name>Routes.kt, <Name>Screens.kt
```

**Screens.** A screen is a Decompose component: `ScreenConfig` (serializable, carries ids only) →
component (state in a `StateFlow`, actions as methods, work on its own `coroutineScope()` which dies
with the screen) → `Render()` collecting the state and calling the stateless `Content`. Previews and
UI tests drive the `Content` directly with a state and an actions object — no Koin, no component.

**Use cases.** Components call use cases, use cases call repositories. One operation per class.

**Repositories are offline-first.** The database is the source of truth the screens observe; the network
refreshes it. A change the user makes is written locally and, in the same transaction, queued in the
outbox for the backend.

### Navigation

[DecomposeNavigator](https://github.com/jamal-wia/DecomposeNavigator) over Decompose `ChildStack`.
Every screen is registered once in `app/.../navigation/AppNavigation.kt`;
the root stack has a fixed id so it survives process death.
A component navigates through a `LiveNavigator` published from its `Render()`:
`navigator.navigate { it.push(DetailScreenConfig(id)) }`. Android keeps the root through
`retainedComponent`, so a rotation keeps every screen's state; state that must survive process death
uses `persistedSlice`.

### Dependency injection (Koin)

One module per feature, collected in `app/.../di/AppModules.kt`; platform bindings in
`PlatformModule.android.kt` / `.ios.kt`.

<!-- feature:rule-koin-support:begin -->
Definitions follow rules enforced by detekt:

<!-- feature:rule-koin-single-reason:begin -->
- `factory` by default. A `single` needs, as the first line of the comment above it,
  `// single: <STATE|RESOURCE|STARTUP|EXPENSIVE|LIBRARY> — <reason>`; `STATE` names the member.
<!-- feature:rule-koin-single-reason:end -->
<!-- feature:rule-koin-no-inline-get:begin -->
- Dependencies resolve into typed locals at the top of a definition, never inline `get()`.
<!-- feature:rule-koin-no-inline-get:end -->
<!-- feature:rule-koin-bind-over-type-argument:begin -->
- `single { Impl() } bind Api::class`, not `single<Api> { Impl() }`.
<!-- feature:rule-koin-bind-over-type-argument:end -->
<!-- feature:rule-koin-no-function-arguments:begin -->
- A class takes the objects it calls, not lambdas.
<!-- feature:rule-koin-no-function-arguments:end -->

<!-- feature:rule-koin-support:end -->
Components get their dependencies with `by inject()` (`KoinComponent`).

### Shared state

Concurrency is done with the coroutine API (`Mutex`, a confined dispatcher, `StateFlow`), not with `@Volatile`, atomics,
locks or `synchronized`.
<!-- feature:guard-low-level-sync:begin -->
A production use that nothing in the coroutine API replaces needs, as the first line of the
comment directly above it, `// sync: <CALLBACK|NON_SUSPENDING|PRIMITIVE|ONCE> — <proof>` (the proof names the member in
backticks and says which threads race on it). Enforced by `:build-checks` (see `build-checks/README.md`), from an empty
baseline.
<!-- feature:guard-low-level-sync:end -->

### Networking

- `ApiResult` = `Success` / `Failure(status, ApiError)` / `NetworkError(cause, malformedResponse)`;
  every call goes through `wrap { }` and never throws (except cancellation). `errorKind()` turns a
  failure into a user-facing `ApiErrorKind`, the design system into a localized message.
- The bearer token goes to the backend's own origin only (`BackendHost`).
- The device headers go there too. <!-- feature:device-headers:line -->
- A 401 refreshes once through `TokenRefreshCoordinator` (single-flight) and retries; a rejected
  refresh token ends the session through `SessionManager`. Adapt `HttpTokenRefreshApi` to the backend.
- Every request is pinned to the session it was sent under: a request of a user who signed out is never
  re-sent as the next user.
- Transport failures retry with back-off. <!-- feature:request-retry:line -->
- The mock backend: one `FeatureMockResponder` per feature, bound in its Koin module. <!-- feature:mock-backend:line -->

### Session

`SessionManager.forceLogout()` runs every `SessionCleaner` (each feature binds one for its per-user
data), then returns to the start screen. A session ends once, however many parties notice it.

### Outbox

`core:outbox` runs kmptoolkit-uploader on the app's Room database: work owed to the backend survives
process death, waits for its constraints (network, a session), retries with back-off, and is woken by
WorkManager / BGTaskScheduler. Write an `OutboxHandler`, bind it with `bind UploaderHandler::class`,
enqueue through `Uploader` — inside the same transaction as the local write.

### Logging, crashes, analytics

`TagLogger("Tag")` or the `ConsoleLoggable` mixin; everything in debug, `WARN`+ in release.
A crash is written to a file and reported at the next start. <!-- feature:crash-capture:line -->
With Firebase configured every `logE` becomes a Crashlytics non-fatal (`CrashReporterLogSink`). <!-- feature:crash-log-bridge:line -->
Features log events through `AnalyticsLogger`.

### Theme, language, resources

`AppTheme(darkTheme)` provides the tokens (`AppTheme.colors`, `typography`, `shapes`, `spacing`,
`sizes`) and mirrors them into `MaterialTheme`. The palette is in `theme/Palettes.kt`.
<!-- feature:contrast-test:begin -->
`ContrastTest` checks the palette against WCAG AA in both themes.
<!-- feature:contrast-test:end -->

Strings are Compose resources in each module (`composeResources/values*/strings.xml`), in English,
Russian and Arabic (RTL). Add a language: an `AppLanguage` entry plus `values-<code>/strings.xml`
everywhere.
`LocaleStringsParityTest` fails until every module has it. <!-- feature:locale-parity-test:line -->
<!-- feature:plural-fallback:begin -->
Plurals go through `appPluralStringResource`, which survives languages without CLDR plural rules.
<!-- feature:plural-fallback:end -->

## Adding a feature

<!-- feature:sample-feature:begin -->
1. Copy `feature/sample` to `feature/<name>`, rename the package and the resource package in
   `build.gradle.kts`.
2. `include(":feature:<name>")` in `settings.gradle.kts`, `implementation(projects.feature.<name>)` in
   `app/build.gradle.kts`.
3. Register the screens in `AppNavigation.kt`, add the Koin module to `appModules`, implement its routes
   in `AppRoutes`.
4. Room tables: entities in the feature, listed in `AppDatabase`, version bumped, a migration in
   `AppDatabaseMigrations`, the schema in `app/schemas/` committed. DAOs are bound in the app's
   `databaseModule`.
5. Test tags in `core/testing/TestTags.kt`, strings in every language.
<!-- feature:sample-feature:end -->

## Builds

| Build type | Android | iOS configuration | Notes |
|---|---|---|---|
| debug | `.debug` id | Debug | developer build |
| beta | `.beta` id | Beta | release code path, installs next to the store build |
| release | store id | Release | R8 |
| releaseDebuggable | store id | — | release code path, debuggable, local debugging only | <!-- feature:release-debuggable:line -->

### What a build type is: one table

What a build type IS (as opposed to how it is packaged) is written once per platform and read from there.
Android: the `buildTypeTraits` table in `app/build.gradle.kts`, one row per build type, which `onVariants` turns
into the `IS_DEV_BUILD` and `VARIANT_WIRE_NAME` constants of `BuildConfig`. iOS: the `APP_BUILD_VARIANT` key
(`debug` | `beta` | `release`) of each `iosApp/Configuration/Config.<Configuration>.xcconfig`, carried by
`Info.plist`. Kotlin reads both through `buildFlags` (`com.example.template.buildinfo`) and nowhere else;
`BuildConfig.DEBUG` and the binary's debug flag are not read by feature code.
(`BuildFlagsSourceGuardTest` enforces it.) <!-- feature:build-type-guards:line -->

| Build type | `isDev` (developer build) | `wireName` (`X-App-Variant`) | Signing | Debuggable | R8 |
|---|---|---|---|---|---|
| debug | yes | `debug` | debug key | yes | no |
| beta | no | `release` | release key | no | yes |
| release | no | `release` | release key | no | yes |
| releaseDebuggable | no | `release` | release key | yes | no | <!-- feature:release-debuggable:line -->

`isDev` and `wireName` are the traits (the table); the other columns are declared in the `buildTypes` block.
The tests pin what it produced. <!-- feature:build-type-guards:line -->
The `nonMinified*` / `benchmark*` copies the baseline-profile plugin adds take the row of the type they were copied from. <!-- feature:baseline-profile:line -->
A build type without a row **fails the Gradle configuration**, naming the type.
iOS Beta says `release` to the backend, like the Android beta, so the backend cannot tell a beta from the store
build; changing that is a decision for the project owner. An iOS build with a missing or unknown
`APP_BUILD_VARIANT` refuses to start.

<!-- feature:build-type-guards:begin -->
The values per variant are pinned by tests in `app/src/test/kotlin/com/example/template/buildinfo/`: the behaviour
matrix (`BuildMatrix`) against the Gradle table and the xcconfig files, what the build recorded for every build
type including the generated copies (`writeVariantBuildValues`), and the iOS key. Adding a build type means adding
its row, its column in `BuildMatrix` and its name in those tests, on purpose.
<!-- feature:build-type-guards:end -->

The app's id, product name and version live only in `gradle/libs.versions.toml` (`app-id`,
`app-productName`, `app-versionCode`, `app-versionName`). Android reads them directly; scripts through
`scripts/app-identity.sh`. Xcode reads `iosApp/Configuration/Identity.xcconfig`, a generated, gitignored
copy: every scheme of `iosApp` runs `:app:generateIosIdentityXcconfig` as a pre-action, so the copy is
written before each build — a change takes effect on the very next Xcode build, and a fresh checkout needs
no setup. The first build phase of the app target compares the copy with the catalog and fails the build
when they differ, which covers a build started without a scheme and a pre-action that failed. The `.debug` / `.beta` suffixes belong to the build type and stay in `app/build.gradle.kts` and
`iosApp/Configuration/Config.<Configuration>.xcconfig`.

The Kotlin, Java and Swift versions are in the same catalog (`kotlin`, `java`, `swift`); how they reach each build is
in [docs/build-and-machine.md](docs/build-and-machine.md#toolchain-versions).

<!-- feature:artifact-naming:begin -->
Outputs are named `<project>-debug-<timestamp>.apk` and `<project>-<variant>-v<code>-n<name>.apk/.aab`.

<!-- feature:artifact-naming:end -->
<!-- feature:build-android:begin -->
- `./scripts/build-android.sh release` — APK + AAB into `android-builds/`.
<!-- feature:build-android:end -->
<!-- feature:archive-ios:begin -->
- `./scripts/archive-ios.sh Release` — team-unsigned `.xcarchive` into `ios-archives/`.
<!-- feature:archive-ios:end -->
<!-- feature:build-all:begin -->
- `./scripts/build-all.sh` — everything into `builds-<timestamp>-v<code>-n<name>/`.
<!-- feature:build-all:end -->

**Release signing:** the `signing.*` keys in `local.properties` (see `local.properties.example`).
Without them everything builds up to the signing step. The debug key is `debug.keystore`, committed, so
every machine signs debug builds alike.
A git worktree has no `local.properties` (it is gitignored), so `settings.gradle.kts` merges the main checkout's
file (base) with the worktree's own file (on top, key by key) and the build reads that merge; the release keystore
named by `signing.storeFile` is looked up in the worktree first, then in the main checkout. The Android SDK path
(`sdk.dir`) is taken from the main checkout too when nothing else names an SDK. A plain clone is its own main
checkout, so nothing changes there.
A stray space at the end of `sdk.dir` (what `echo sdk.dir=... > local.properties` writes on Windows) is refused with a
message that says so, instead of surfacing later as a missing NDK.

<!-- feature:debug-keystore:begin -->
The debug key is `debug.keystore`, committed, so every machine signs debug builds alike.

<!-- feature:debug-keystore:end -->
A git worktree has no `local.properties` (it is gitignored), so `settings.gradle.kts` merges the main checkout's
file (base) with the worktree's own file (on top, key by key) and the build reads that merge.
The release keystore named by `signing.storeFile` is looked up in the worktree first, then in the main checkout.
The Android SDK path (`sdk.dir`) is taken from the main checkout too when nothing else names an SDK. A plain
clone is its own main checkout, so nothing changes there.

<!-- feature:archive-ios:begin -->
**iOS hand-off:** `archive-ios.sh` builds the archive with `CODE_SIGNING_ALLOWED=NO` (no team, no identity
needed). A failed build removes its partial archive.
<!-- feature:build-all:begin -->
`build-all.sh` skips the iOS archives on a host that is not a Mac.
<!-- feature:build-all:end -->

The archive then gets an **ad-hoc** signature that carries `iosApp/iosApp/iosApp.entitlements`. Plain
`CODE_SIGNING_ALLOWED=NO` leaves the archive with no entitlements, and the export decides which App ID
capabilities to request (Push Notifications) from the entitlements it finds signed into the archive. All
configurations share that one file (`aps-environment` = `development`); the export re-signs with the
publishing team's distribution profile, which is where `production` comes from.

Whoever publishes signs and exports the archive (Organizer, or `xcodebuild -exportArchive` with an
`ExportOptions.plist` and `-allowProvisioningUpdates`) and uploads the `.ipa` with Transporter.
Upload it as it is, do not re-sign it: `codesign --force` without `--entitlements` drops every entitlement.

To check an archive before handing it over:

```bash
codesign -d --entitlements - ios-archives/<name>.xcarchive/Products/Applications/*.app
```

must list `aps-environment`. The export and upload themselves have not been tried from this repository; after
an export, the same command on the `.app` inside the `.ipa` should list `aps-environment` = `production`.
<!-- feature:archive-ios:end -->

<!-- feature:dev-team-override:begin -->
### Running on your own iPhone without the organisation's team

Create `iosApp/Configuration/DevTeam.xcconfig` (gitignored) with `TEAM_ID=<your personal team id>`. It
applies to Debug only.

A free personal team cannot sign push notifications: remove `aps-environment`
from `iosApp/iosApp/iosApp.entitlements` locally.

<!-- feature:dev-team-override:end -->
### Firebase (optional)

Off until configured; the app builds and runs without it.

- **Android:** put `app/google-services.json` (with clients for the id and its `.debug` / `.beta`
  suffixes). The google-services and Crashlytics plugins apply themselves when the file is there.
- **iOS:** put each configuration's `GoogleService-Info.plist` into `iosApp/Firebase/<Configuration>/`.
  A build phase copies it in; `AppDelegate` configures Firebase when it finds it, and installs the Swift
  analytics / Crashlytics bridges.

Without Firebase, push on iOS falls back to raw APNs tokens (`X-Push-Token-Type: APNS`).

### Push notifications

Android receives pushes through Firebase Cloud Messaging, iOS through APNs (and FCM when Firebase is configured).
Every push, in the foreground or tapped from the system tray, goes to one `PushEventBus` (`core/push`); the
app root collects it once and hands each message to `PushRouter` (`app/.../push/PushRouter.kt`) — the place that
routes a push to a screen. The device's push token travels with every backend request as `X-Push-Token`.
Android 13+ asks for the notification permission once, at the first launch.


On Windows use `gradlew.bat` in place of `./gradlew`, from cmd.exe or PowerShell; the scripts in `scripts/` need Git Bash.
<!-- feature:windows-host:begin -->
On a host that is not macOS the iOS and Apple tasks are disabled, so `allTests` and `check` run their Android and JVM
parts only, and the Kotlin module names carry no `:`, so the Compose compiler reports can be written on Windows.
<!-- feature:windows-host:end -->
<!-- feature:gradle-queue:begin -->
`gradlew` and `gradlew.bat` share one build queue (`gradle/GradleQueue.java`, run as a single-file Java program):
a second Gradle build of this project on the same machine waits for the first instead of running beside it, from any
checkout or worktree; a lock left by a dead process is reclaimed. The lock is named after the Gradle project, read
from `app-productName` at run time, so a renamed project gets its own queue with no edit. After `gradle wrapper`
(a Gradle version bump) regenerates the stock scripts, re-apply the hand-over lines at the end of BOTH `gradlew`
and `gradlew.bat`; `GradleQueue.java` stays.
<!-- feature:gradle-queue:end -->

## Testing

```bash
./gradlew testDebugUnitTest                 # every module's unit and Robolectric tests
./gradlew :app:allTests                     # the app module, Android + iOS simulator
./gradlew compileTestKotlinIosSimulatorArm64  # do the common tests compile for Kotlin/Native
```

- Unit tests in `commonTest`, from the requirements, with fakes (no mocking library): `FakeUploader`,
  `InMemoryKeyValueStorage`, `mockClient { }` from `core:test-utils`.
- A component test that runs real coroutines on Main uses `MainDispatcherGuard`, which fails the
  leaking test instead of a random later one. What else the kit holds, and the rules for tests that touch
  coroutines, threads or time: `core/test-utils/README.md` and `core/test-utils/README_FLAKY_TESTS.md`.
<!-- feature:build-checks:begin -->
- `:build-checks` scans the sources of every module as text, inside the same gate (`:app:testDebugUnitTest`,
  `:app:allTests`, `check`), and fails the build when a convention is broken. See `build-checks/README.md`.
<!-- feature:guard-flaky-tests:begin -->
  - No `Thread.sleep`, real `Dispatchers` or unowned `CoroutineScope(` in tests without an in-place
    `// flaky-guard-allow(<rule>): <reason>`.
<!-- feature:guard-flaky-tests:end -->
<!-- feature:guard-main-dispatcher:begin -->
  - No direct `Dispatchers.setMain` outside `MainDispatcherGuard`.
<!-- feature:guard-main-dispatcher:end -->
<!-- feature:guard-low-level-sync:begin -->
  - No low-level sync in production code without a `// sync:` proof.
<!-- feature:guard-low-level-sync:end -->
<!-- feature:guard-robolectric-leak:begin -->
  - Every Robolectric test class runs under the coroutine leak rule.
<!-- feature:guard-robolectric-leak:end -->
<!-- feature:build-checks:end -->
- Compose UI tests: Robolectric, in the module's `src/test`, elements found by `TestTags`.
  (`SampleListContentTest` is the example.) <!-- feature:sample-feature:line -->
- `KoinGraphTest` resolves the whole production graph. <!-- feature:koin-graph-test:line -->
- `RoomOutboxStoreContractTest` runs kmptoolkit-uploader's contract suite on the Room store. <!-- feature:outbox-contract-test:line -->
- `LocaleStringsParityTest` checks every translation. <!-- feature:locale-parity-test:line -->
- `ContrastTest` checks the palette. <!-- feature:contrast-test:line -->
- End to end: `./scripts/maestro.sh` (passes the app id to the flows). <!-- feature:maestro:line -->
- Manual testing over adb: `scripts/ui.sh`.
<!-- feature:screenshots:begin -->
- Pictures of the UI without a device or an emulator: `./gradlew screenshot -Psource=<function | snippet file | :module | previews>`
  renders Compose code into PNG files — see `tools/screenshot/README.md`.
<!-- feature:screenshots:end -->
<!-- feature:native-test-names:begin -->
- In a `commonTest` backtick name, no `,()[]{}<>`: Kotlin/Native rejects them, and only the iOS test
  compile shows it. `detektTestNames` checks it, and every module's `check` and `allTests` run it.
<!-- feature:native-test-names:end -->
<!-- feature:test-worker-recycling:begin -->
- The app's test workers are replaced after 200 test classes (`forkEvery`, `-PtestForkEvery`), so how much a worker
  accumulates does not depend on how many forks the machine runs: "passes alone, fails in the full run" is often a
  worker filled by the classes before the one that fails.
<!-- feature:test-worker-recycling:end -->
<!-- feature:hang-guard:begin -->
- A test that never ends cannot hold a build: every JVM/Android `Test` task has a watchdog
  (`gradle/test-hang-guard.gradle.kts`). A test running past `-PtestHangLimitSeconds` (default 300) gets a thread
  dump under `<module>/build/test-hang/`, its worker is killed and the build fails naming the test; a test over
  `-PtestSlowLimitSeconds` (default 60) is reported as SLOW. `-PtestHangCheckSeconds` (default 5) is how often it looks.
- A test worker that runs out of memory is named as that, not as a hung test: the same watchdog reads every worker's
  garbage-collection log (`<module>/build/test-memory/<task>/`). A worker that spends half of 30 s collecting and gets
  back under 5% of its heap per collection is ended as `TEST WORKER OUT OF MEMORY`, with a class histogram and the
  test classes after which the memory stayed in use; one that ends above 75% of its heap is a `TEST MEMORY` warning.
<!-- feature:hang-guard:end -->

## Code quality

```bash
./gradlew detekt                                        # everything
./gradlew detektDiff -PdetektFiles=path/A.kt,path/B.kt  # just the files about to be committed <!-- feature:detekt-diff:line -->
./gradlew detektDiff -PdetektFilesFile=changed.txt      # the same, one path per line in a file (long lists; UTF-8 or UTF-16 with BOM) <!-- feature:detekt-diff:line -->
./gradlew check                                         # detekt + detektTestNames
./gradlew :app:lintDebug
```

On Windows use `gradlew.bat` in place of `./gradlew`, from cmd.exe or PowerShell; the scripts in `scripts/` need Git Bash. `gradlew.bat` has no build queue, so run one Windows build at a time.

`detekt.yml` is commented rule by rule; the project's own rules are described in `detekt-rules/README.md`.
`@NoDetekt` exempts a reviewed exception. A new finding is fixed, not added to the baseline.

**Compose stability:** the Compose compiler writes reports to `build/compose_compiler/` of every Compose
module — read them after a release build. Types the compiler cannot infer as stable but that are
immutable go to `compose-stability.conf`; UI models are `@Immutable` and use `ImmutableList`.

<!-- feature:baseline-profile:begin -->
**Baseline profile:** `./gradlew :app:generateReleaseBaselineProfile` on a device or emulator (API 28+),
then commit the generated `baseline-prof.txt`.
<!-- feature:baseline-profile:end -->

## Common build issues

| Symptom | Fix |
|---|---|
| `SDK location not found` | `./scripts/setup.sh`, or `sdk.dir=` in `local.properties`; in a git worktree that names no SDK itself (no `sdk.dir` naming an existing directory in its own `local.properties`, and no existing directory in `ANDROID_HOME`, `ANDROID_SDK_ROOT` or `-Dandroid.home`), the main checkout's `sdk.dir` is used |
| `sdk.dir in ... ends with whitespace` | a stray space from `echo sdk.dir=... > local.properties` on Windows: write it as `(echo sdk.dir=C:/...)> local.properties`, or edit the file |
| Xcode: `cannot find 'X' in scope` for a Kotlin class | the module must be `api(...)` in `app/build.gradle.kts` AND in the framework's `export(...)` |
| Robolectric test: resource not found | the module needs `id("convention.robolectric")` (the build says so when `src/test/` exists) |
| A Kotlin daemon OOM on the iOS release link | keep `-Xmx8192M` in `gradle.properties` |
