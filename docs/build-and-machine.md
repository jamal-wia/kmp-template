# Build and machine

This group covers how the template is built and on which machines. It fixes the tools (Gradle, the JDK), writes every
version and the app identity once, shares the build setup between modules through convention plugins, and keeps
builds working on a fresh machine, a git worktree, Windows and Linux. It also holds a few guards that keep a build
from stalling or running out of memory.

<a id="gradle-wrapper"></a>
## Pinned Gradle wrapper

*Always included.*

Every machine builds with the same Gradle version, and every build starts through the wrapper scripts.

- `gradle/wrapper/gradle-wrapper.properties` pins `distributionUrl` to the official
  `services.gradle.org/distributions/gradle-9.6.1-bin.zip` address.
- `validateDistributionUrl=true` makes the wrapper refuse a distribution URL that is not an official Gradle address.
  `networkTimeout=10000` limits a stalled download to ten seconds.
- The distribution is unpacked under `GRADLE_USER_HOME/wrapper/dists`.
- Use `./gradlew <task>` on macOS and Linux and `gradlew.bat <task>` on Windows. Do not run a locally installed
  `gradle`.

To change the Gradle version, edit `distributionUrl`. Regenerating the wrapper with `gradle wrapper` overwrites
`gradlew` and `gradlew.bat` with the stock scripts; if the project has the one-build-at-a-time queue, re-apply its
hand-over lines afterwards (see below).

<a id="version-catalog"></a>
## One version catalog

*Always included.*

Every library, plugin and version is written once, in `gradle/libs.versions.toml`. Build files read them through
generated accessors (`libs.versions.…`, `libs.…`, `libs.plugins.…`).

- The `build-logic` composite build reads the same file (`build-logic/settings.gradle.kts` declares the catalog
  `libs` from `../gradle/libs.versions.toml`), so a convention plugin never pins a version of its own.
- Inside convention plugins, `build-logic/src/main/kotlin/convention/Catalog.kt` reads the catalog. A missing alias
  fails with its name, for example `Version 'android-compileSdk' missing from gradle/libs.versions.toml`.
- All KMPToolkit artifacts (`kmptoolkit-*` libraries) use the one version key `kmptoolkit`. They are direct
  coordinates on a shared `version.ref` and not a BOM: the shared reference already keeps them together, and a BOM would
  have to be applied per target source set (KT-58759) before iOS resolves through it. Upgrading all of them is a
  one-line change of `kmptoolkit`.
- Gradle plugins are also listed as libraries (`android-gradlePlugin`, `kotlin-gradlePlugin`, ...) so `build-logic`
  can compile against them.

<a id="toolchain-versions"></a>
## Language versions in the catalog

*Always included.*

The language versions stand next to each other in the `[versions]` block of `gradle/libs.versions.toml`. Change them
there and nowhere else.

| Key | What it sets | Who reads it |
|---|---|---|
| `kotlin` | the Kotlin version | the Kotlin Gradle plugins and the Kotlin libraries, through `version.ref` |
| `java` | the Java bytecode level of every JVM and Android module | the build files of the modules and `convention.kmp.library` (`jvmTarget`, `sourceCompatibility`, `targetCompatibility`), and `build-logic` for itself |
| `swift` | the Swift language mode of the iOS app | Xcode, from a generated `iosApp/Configuration/Toolchain.xcconfig` |

`java` is not the JDK the build runs on: that is [the pinned build JDK](#jdk-pin). A new module that applies
`convention.kmp.library` gets the level with no line of its own; a module that does not reads
`libs.versions.java.get()`.

### How the Swift version reaches Xcode

Xcode cannot read the catalog, so Gradle copies the value into `iosApp/Configuration/Toolchain.xcconfig`
(`SWIFT_VERSION=…`), which `Config.xcconfig` includes. The file is generated and gitignored; the Xcode project sets no
`SWIFT_VERSION` of its own.

- Every `iosApp` scheme runs `:app:generateIosToolchainXcconfig` as a pre-action, before Xcode reads its settings, so a
  change in the catalog and a fresh checkout both work on the first build.
- A Gradle sync in the IDE (`prepareKotlinIdeaImport`) and the unit tests, which read the xcconfig files, write it too.
- `:app:verifyIosToolchainXcconfig` runs before `embedAndSignAppleFrameworkForXcode`. It fails the build when the copy
  did not match (a build that bypassed the scheme, or a failed pre-action), after writing the right value, so the next
  build passes. It also fails when the Xcode project sets `SWIFT_VERSION`, which would override the file.

To write it by hand run `./gradlew :app:generateIosToolchainXcconfig`.

<a id="app-identity"></a>
## App identity in one place

*Always included.*

The app id, product name, version code and version name are written once, in the `[versions]` block of
`gradle/libs.versions.toml`:

```toml
app-id = "com.example.template"
app-productName = "KMPTemplate"
app-versionCode = "1"
app-versionName = "1.0.0"
```

- `app-id` is the store id; debug and beta builds append `.debug` and `.beta` on both platforms.
- `app-productName` is a technical name, never shown to a user: the Gradle project name, the iOS product and module
  name, and the start of APK, AAB and archive file names. Use letters, digits and `_`.
- The Gradle project name: `settings.gradle.kts` reads `app-productName` from the file itself (catalog accessors do not
  exist yet in a settings script) and fails with `gradle/libs.versions.toml has no app-productName` if it is missing.
- Android: `app/build.gradle.kts` takes `applicationId`, `versionCode` and `versionName` from the catalog and generates
  the constants `APP_VERSION_CODE` and `APP_VERSION_NAME` (task `generateAppVersion`). The task declares the version
  as inputs, so a bump is never served from an up-to-date result.
- iOS: the task `:app:generateIosIdentityXcconfig` writes `iosApp/Configuration/Identity.xcconfig` from the catalog.
  Every iOS scheme runs it as a pre-action, so a catalog change reaches the next Xcode build. The file is generated and
  gitignored.
- Scripts: `scripts/app-identity.sh` reads the four keys into `APP_ID`, `APP_PRODUCT_NAME`, `APP_VERSION_CODE` and
  `APP_VERSION_NAME`, and exits with `ERROR: <catalog> has no <key>` when one is missing. Source it from other scripts.

To rename the app or release a new version, change the catalog only.

<a id="convention-plugins"></a>
## Convention plugins

*Always included.*

Targets, SDK levels, the JVM level, the Compose compiler, Room and Robolectric are set up once in the `build-logic`
composite build (included from `pluginManagement` in `settings.gradle.kts`, not `buildSrc`, so a change to one plugin
invalidates only the modules that apply it). A module's `plugins` block says what the module is.

| Plugin id | What it does |
|---|---|
| `convention.kmp.library` | Kotlin Multiplatform + `com.android.library`, targets `androidTarget`, `iosArm64`, `iosSimulatorArm64`, SDK levels and [Java level](#toolchain-versions) from the catalog, `kotlin-test` in `commonTest`; fails a module that has `src/test/` without `convention.robolectric` |
| `convention.compose` | Compose Multiplatform and Compose compiler plugins, compiler reports in `build/compose_compiler`, source information |
| `convention.feature` | `convention.kmp.library` + `convention.compose` + serialization + dependencies every screen uses |
| `convention.room` | Room's KSP compiler on every KSP configuration of the module, including ones created later; fails the build if a configuration has none or the KSP plugin never arrives |
| `convention.robolectric` | `isIncludeAndroidResources = true` and Robolectric test dependencies; fails if the Android library plugin never arrives |

```kotlin
plugins {
    id("convention.kmp.library")
    id("convention.robolectric")
}
android { namespace = "com.example.template.core.util" }
```

Modules refer to each other with type-safe accessors (`TYPESAFE_PROJECT_ACCESSORS` is enabled in
`settings.gradle.kts`), for example `implementation(projects.core.util)`.

Rules and gotchas:
- No versions in `build-logic`; everything comes from the catalog.
- `namespace` stays in each module's build file: it cannot be derived from the Gradle path, and a wrong guess shows up
  later as a resource-merging failure.
- Plugins are `Plugin<Project>` classes, not precompiled `*.gradle.kts` scripts. A precompiled script plugin generates
  its accessors in a synthetic project that reads no Gradle properties, so the AGP 9 flags cannot reach it.
- Dependencies on AGP and Kotlin plugins in `build-logic/build.gradle.kts` are `compileOnly`, so two copies do not end up
  on one classpath. The root `build.gradle.kts` declares the same plugins with `apply false`.
- `build-logic/README.md` lists the plugins and rules.

<a id="gradle-heap"></a>
## Sized Gradle and Kotlin heaps

*Always included.*

`gradle.properties` sets `org.gradle.jvmargs=-Xmx8192M` for the Gradle daemon and `kotlin.daemon.jvmargs=-Xmx3072M`
for the Kotlin daemon. The Kotlin/Native release compile that produces the iOS archive runs inside the Gradle daemon;
at 4 GB it runs out of memory or livelocks in full garbage collection once the module graph grows, and on Gradle's
default heap this module graph does not build. If a machine has less memory, lower the values only knowing that the
iOS release compile is the part that fails first.

<a id="jdk-pin"></a>
## Pinned build JDK

*Always included.*

The Gradle daemon always runs on the same JetBrains JDK 21, so a terminal build and an IDE build share one daemon.

- `gradle/gradle-daemon-jvm.properties` (generated by Gradle's `updateDaemonJvm`) sets `toolchainVendor=JETBRAINS`,
  `toolchainVersion=21` and a download URL per operating system and CPU.
- `org.gradle.java.installations.auto-detect=false` in `gradle.properties` stops Gradle from using any locally
  installed JDK that merely matches "JetBrains 21"; without it terminal and IDE builds can pick two different daemons.
  Auto-download stays on, so a fresh machine fetches the JDK (through the resolver described in
  [JDK download resolver](#toolchain-resolver)).
- Robolectric tests for the current Android SDK need Java 21; the pin supplies it on a machine whose default JDK is
  older.

To change the JDK, edit the two toolchain lines and regenerate the file with `./gradlew updateDaemonJvm`.

<a id="android-build-flags"></a>
## Android Gradle flags

*Always included.*

The deliberate Android Gradle Plugin properties live in `gradle.properties` under `#Android`, among them
`android.nonTransitiveRClass=true`, `android.useAndroidX=true` and `android.uniquePackageNames=false`.

The two flags that matter most:

```properties
android.builtInKotlin=false
android.newDsl=false
```

AGP 9 refuses `com.android.library` next to `kotlin.multiplatform` without them. The replacement is the
`com.android.kotlin.multiplatform.library` plugin; the lines (and the file below) go away when the modules migrate to
it.

A composite build does not inherit the root `gradle.properties`, so `build-logic/gradle.properties` repeats
`android.builtInKotlin=false`, `android.newDsl=false` and `android.useAndroidX=true`. Change both files together.
Without the flags the library modules do not configure.

<a id="gitignore"></a>
## Git ignore rules

*Always included.*

`.gitignore` keeps build output (`**/build/`, `.gradle`, `.kotlin`, `*.apk`, `*.aab`), IDE state (`.idea`, `*.iml`,
`xcuserdata`, most of `*.xcodeproj`), keystores (`*.jks`, `*.keystore`), `local.properties`, Firebase config files and
the generated `iosApp/Configuration/Identity.xcconfig` and `Toolchain.xcconfig` out of git. Files that must be shared stay tracked: the
`project.pbxproj`, the shared Xcode workspace data, and `src/**/build/` directories.

Features add their own lines inside marked blocks (for example the committed `debug.keystore`, `/android-builds/`,
`/ios-archives/`, `/.maestro/output/`). Firebase configs (`app/google-services.json`,
`iosApp/Firebase/*/GoogleService-Info.plist`) are per project and per environment: commit them in your project if the
team wants them in git.

<a id="toolchain-resolver"></a>
## JDK download resolver

*Always included.*

`settings.gradle.kts` applies the plugin `org.gradle.toolchains.foojay-resolver-convention` (version 1.0.0). With it
Gradle can fetch a missing JDK from the foojay catalog, both for a Java toolchain request and for the daemon pin in
[Pinned build JDK](#jdk-pin), instead of failing on a fresh machine. Without a resolver a missing toolchain is an
error.

<a id="worktree-support"></a>
## Git worktree builds

*Always included.*

A git worktree holds tracked files only, and `local.properties` is gitignored, so a worktree made by hand has none.
`settings.gradle.kts` makes such a worktree build anyway:

- It finds the main checkout from the worktree's `.git` file (`gitdir:` pointer, then `commondir`; a plain clone or a
  submodule is its own main checkout, so nothing changes there).
- Android SDK: AGP reads `sdk.dir` from the checkout's own `local.properties`, then `ANDROID_HOME` or `ANDROID_SDK_ROOT`,
  then the JVM property `android.home`. When none names an existing directory, the main checkout's `sdk.dir` is set as
  `android.home`. A real SDK chosen by the developer is never overridden. A relative `sdk.dir` is resolved against the
  main checkout.
- Properties: the main checkout's `local.properties` is the base and the worktree's own file is laid over it key by
  key. Build scripts read the merge from `gradle.extra["localProperties"]` and never print a value.
- Keystore: the release keystore is looked up in the checkout first, then in the main checkout
  (`gradle.extra["mainCheckoutDir"]`), as `app/build.gradle.kts` does for `signing.storeFile` (default `release.jks`).

Gotcha: `android.home` is a JVM system property set while the build is configured. Whether a later build in the same
daemon still sees it is not verified (the comments say so); it is set only when no SDK is named, so a developer's SDK
is never affected.

<a id="sdk-dir-check"></a>
## Stray-space check on the SDK path

*Always included.*

On Windows, `echo sdk.dir=C:/... > local.properties` writes one space before the `>`, and Java's `Properties` keeps
trailing whitespace. AGP then looks for a path that ends in a space and reports a missing NDK, far from the cause.

`settings.gradle.kts` checks the `sdk.dir` value that is about to be used (the checkout's own, or the main checkout's
in a worktree). If it ends in whitespace the build stops with a message that starts
`sdk.dir in <file> ends with whitespace`, names the cause, and shows the working form:

```bat
(echo sdk.dir=C:/Android/Sdk)> local.properties
```

The check is skipped when `ANDROID_HOME`, `ANDROID_SDK_ROOT` or `android.home` names a real directory, because AGP then
falls through to that SDK and the stray space is only its own warning. The file is read as UTF-8, as AGP reads it.

<!-- feature:build-cache-parallel:begin -->
<a id="build-cache-parallel"></a>
## Build cache and parallel builds

*Optional — `build-cache-parallel`.*

`gradle.properties` turns on three switches to shorten builds:

```properties
org.gradle.caching=true
org.gradle.parallel=true
org.gradle.tooling.parallel=true
```

- `org.gradle.caching` reuses task outputs from earlier builds of the same inputs.
- `org.gradle.parallel` runs independent projects at the same time.
- `org.gradle.tooling.parallel` makes the IDE sync parallel (Gradle 9.4 and newer).

Turn one off for a single run with `--no-build-cache` or `--no-parallel`.

Without it a project builds sequentially, with no build cache.

<!-- feature:build-cache-parallel:end -->

<!-- feature:configuration-cache-off:begin -->
<a id="configuration-cache-off"></a>
## Configuration cache pinned off

*Optional — `configuration-cache-off`.*

`gradle.properties` sets `org.gradle.configuration-cache=false` on purpose. Reuse of a cached configuration once
produced stale results while source-set wiring was being changed: a fix did not take effect until the build ran with
`--no-configuration-cache`. The cost is a slower configure phase, in exchange for a configuration that is always
current.

To try the cache, remove the line or run one build with `--configuration-cache`.

Without it the setting is left to Gradle's default, and stale source-set wiring can come back.

<!-- feature:configuration-cache-off:end -->

<!-- feature:gradle-queue:begin -->
<a id="gradle-queue"></a>
## One Gradle build at a time

*Optional — `gradle-queue`.*

Two Gradle builds at once on one machine exhaust memory (each daemon can reserve gigabytes of heap) and fight for cores,
so both stall. `gradlew` and `gradlew.bat` hand over to `gradle/GradleQueue.java`, one implementation shared by both
scripts, which makes every build of the same project wait for the one that is running.

How it works:
- The wrappers set `GRADLEW_APP_HOME` and run `java gradle/GradleQueue.java <java> <the arguments Gradle would get>`.
  The queue runs as a single source file, so it needs a JDK 17 or newer with `jdk.compiler` and no earlier build step.
- The lock is an atomically created directory holding a `pid` file, in `/tmp` on macOS and Linux and in
  `java.io.tmpdir` on Windows. `GRADLEW_QUEUE_LOCK_DIR` overrides the path (meant for tests); a path that is not a queue
  lock is refused.
- The lock is named after the Gradle root project name (`app-productName`, lower-cased, reduced to `a-z 0-9 _ . -`), not
  after the checkout. All checkouts and worktrees of one project share a queue; another project has its own queue and
  builds at the same time.
- Waiters poll every 2 seconds and print a notice every 30 seconds. A lock whose process is gone is reclaimed. A lock
  directory with no `pid` file is treated as a crash after 30 seconds.
- Gradle runs as a child of the queue with stdin closed (a client stopped by `SIGTTIN`, as happens when Xcode runs a
  pre-action script, would otherwise keep the lock for ever). On Ctrl-C the child gets 5 seconds to cancel itself before
  it is stopped. The lock is released when the Gradle client process ends.

Limits and gotchas:
- If the launcher is killed with `SIGKILL` (or `taskkill /F`), the Gradle client keeps running while the lock already
  looks stale, so the next build may start beside it.
- A process id reused by an unrelated process after a reboot keeps a stale lock alive until that process ends.
- The lock is released when the client ends, not when the daemon is idle: after Ctrl-C the daemon may still be
  cancelling while the next build starts, possibly with a second daemon.
- `gradle wrapper` regenerates `gradlew` and `gradlew.bat` and drops the hand-over; re-apply it after a Gradle upgrade.

Without it the wrappers start Gradle directly and parallel builds are not serialized.

<!-- feature:gradle-queue:end -->

<!-- feature:windows-host:begin -->
<a id="windows-host"></a>
## Builds on Windows and Linux

*Optional — `windows-host`.*

The root `build.gradle.kts` adapts the build to a host that is not macOS.

- Apple tasks off: on a non-macOS host every task whose name has the word part `Ios` or `Apple` (for example
  `iosSimulatorArm64Test` and the iOS compile and cinterop tasks) is disabled. A task that depends on them, such as
  `allTests` or `check`, runs only its Android and JVM part, with no flag to remember. The match is on a camel-case word
  part, so `forIosMain` matches and `Biosphere` does not. `generateIosIdentityXcconfig` stays enabled because it only
  writes a text file. macOS is unchanged. Tasks are disabled and not removed because Gradle has no public API to remove
  a task dependency.
- Module names: Kotlin's default module name contains `:` (`<root project>:<project>`), and it ends up in file names
  such as the Compose compiler reports. Windows refuses `:` in a file name (`Invalid file path`). For every JVM compile
  task, including Android, the colon is replaced by `_`, so reports stay on and have the same names on every OS.
  Kotlin/Native and metadata compiles keep their module name.

Without it a Windows or Linux build fails on iOS tasks and on the Compose report file names.

<!-- feature:windows-host:end -->

<!-- feature:git-attributes:begin -->
<a id="git-attributes"></a>
## Line endings and binary files

*Optional — `git-attributes`.*

`.gitattributes` fixes line endings and binary handling whatever the developer's git settings are:

```gitattributes
* text=auto
*.bat text eol=crlf
gradlew text eol=lf
*.sh text eol=lf
*.jar binary
*.png binary
*.keystore binary
```

- `gradlew` and `*.sh` stay LF, so a Windows checkout does not break them (`\r` after a shebang makes the script fail).
- `*.bat` stays CRLF, which `cmd.exe` expects.
- The wrapper jar, PNG images and keystores are never converted as text.

Without it a checkout on another operating system can corrupt scripts or binary files through line-ending conversion.

<!-- feature:git-attributes:end -->

<!-- feature:hang-guard:begin -->
<a id="hang-guard"></a>
## Test hang and memory watchdog

*Optional — `hang-guard`.*

Gradle's `Test` task has no per-test timeout, so a test that blocks (a latch nobody opens, a join on a coroutine that
never ends) holds its worker and the whole build for ever. `gradle/test-hang-guard.gradle.kts` adds a watchdog to every
`Test` task (JVM and Android unit tests; Kotlin/Native tests are another task kind and are not covered). The root
`build.gradle.kts` applies it to all projects.

How it works:
- A test that has run longer than the hang limit is a hang. The watchdog saves a thread dump of the worker that runs
  it under `<project>/build/test-hang/`, prints `HUNG TEST: <class>.<name> has been running for ...` with the dump
  location, and kills that worker process. Gradle then fails the task, so the build ends in about the limit and names
  the test. A process kill is used because a thread that swallows interrupts cannot be reached any other way.
- A worker that has run out of memory is not a hang, although it looks like one: a full heap does not fail a test, the
  worker spends its time collecting garbage, every test in it slows down, and the one that happens to be running
  crosses the hang limit although it left nothing behind. Every worker logs its collections to
  `<project>/build/test-memory/<task>/gc-<pid>.log`. A worker that over `-PtestMemoryWindowSeconds` (default 30) spent
  at least half of the time collecting and got back under 5% of its heap per collection is ended as
  `TEST WORKER OUT OF MEMORY`: `histogram-pid<pid>.txt` there shows what fills it, and the message lists the test
  classes after which the memory stayed in use (a class listed ran when the memory was taken; the first class to boot
  a Robolectric sandbox is charged with the sandbox). A worker that ends above `-PtestMemoryWarnPercent` (default 75)
  of its heap is a `TEST MEMORY` warning, and `summary.txt` lists every worker of the last run. The cure is to free
  what the named classes keep or to give a worker fewer classes (Gradle's `forkEvery` on the `Test` task), not a bigger
  heap, which only moves the failure to the next machine.
- The worker is found by its `-Dorg.gradle.internal.worker.tmpdir=` argument, which is the task's own directory, so
  workers of other projects in the same daemon are not touched. If no worker's dump mentions the test class, the second
  check kills every worker of that task. On Windows the command line is read through one PowerShell call, because the
  JVM does not provide it there.
- A test that finishes but takes longer than the slow limit is reported as `SLOW TEST: ...` and does not fail.

Knobs (Gradle properties, for example `-PtestHangLimitSeconds=900`):

| Property | Default |
|---|---|
| `testHangLimitSeconds` | 300 |
| `testSlowLimitSeconds` | 60 |
| `testHangCheckSeconds` | 5 |
| `testMemoryWindowSeconds` | 30 |
| `testMemoryWarnPercent` | 75 |

The default limit comes from measured test times: the 99th percentile test takes one second, and the longest legitimate
one took 48 seconds alone and 102 seconds in a full parallel run on a loaded machine. Raise the limit for a single run
if a slow test needs it.

`build-checks/src/test/kotlin/com/example/template/buildchecks/TestHangGuardTest.kt` checks the real script on a small
fixture build: a never-ending test fails the build and its dump shows it, an interrupt-proof test is ended too,
passing and slow tests behave as described, a worker whose heap is really filled is ended as out of memory with the
class named, one that ends close to its limit only warns, and one that freed its memory does not.

Without it a hung test blocks a build until someone notices, and a worker that ran out of memory shows up as a hang of
whatever test was running in it.

<!-- feature:hang-guard:end -->

<!-- feature:test-worker-recycling:begin -->
<a id="test-worker-recycling"></a>
## Fresh test workers

*Optional — `test-worker-recycling`.*

A test worker (the JVM that runs test classes) keeps part of what every class left behind until it exits: Robolectric
keeps a sandbox for each SDK level and set of shadows it was asked for, libraries keep statics, each test leaves a
little. By default a worker lives for the whole run, and how many classes it gets is the number of classes divided by
the number of forks, which depends on the machine's cores and on flags such as `--max-workers`. So the same suite
passes where it is split over many workers and runs out of memory where it runs in one, and the test that fails is
whichever was running when the heap filled up: it passes alone, and it is not the cause.

`app/build.gradle.kts` sets `forkEvery` on the app's `Test` tasks: a worker is replaced by a fresh one after 200 test
classes, on every machine. What one worker accumulates is then bounded by the same number everywhere, whatever the
number of forks. The price is the start of a new JVM (and of Robolectric in it) every 200 classes.

Knobs (Gradle properties):

| Property | Default |
|---|---|
| `testForkEvery` | 200 (`0`: a worker is never replaced, to study what stays in it) |
| `testForks` | the number of cores less one (how many workers run at once) |

Choosing the number: it must leave the worker well under its heap (`maxHeapSize` in the same block) at the end of its
classes. In a project with 2,200 test classes a worker reached about 190 MB after its first hundred classes and some
18 MB per hundred more; 200 classes ended between 190 and 330 MB. Lower it when the suite grows into the limit, rather
than raising the heap: a bigger heap moves the failure to the next machine.

Without it a worker lives for the whole run, and whether a large suite fits in its heap depends on the machine.

<!-- feature:test-worker-recycling:end -->

<!-- feature:compose-stability:begin -->
<a id="compose-stability"></a>
## Compose stability file

*Optional — `compose-stability`.*

The Compose compiler cannot tell that some library types are immutable, so composables that take them are not skipped
when nothing changed. `compose-stability.conf` at the repo root lists such types, one fully qualified name or
wildcard per line:

```text
kotlinx.datetime.*
kotlin.time.Instant
kotlin.time.Duration
```

`convention.compose` (`build-logic/src/main/kotlin/convention/ComposeConventionPlugin.kt`) adds the file to the
compiler's `stabilityConfigurationFiles`. Because it is configured in the plugin, it reaches every module that compiles
composables, not only the app. The file changes the compiled output: listed types count as stable.

To add a type, append its name to the file. To check the effect, build release and read the reports in
`build/compose_compiler` of the module (the debug build uses the interpreted runtime and is not representative). UI
models are `@Immutable` and use `ImmutableList`; the file is for immutable types you do not own.

Only list types that really are immutable: the compiler trusts the file and will skip composables whose input changed
in place.

Without it composables taking dates or durations from these libraries are treated as unstable and recompose more
often.

<!-- feature:compose-stability:end -->
