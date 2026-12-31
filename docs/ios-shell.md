# iOS shell

The iOS app is a thin Xcode project in `iosApp/` around the shared Kotlin code. This group covers how the project gets
its identity from Gradle, how its build configurations are layered, how the Kotlin framework is built into it, and how
the UIKit shell starts the Kotlin graph and hosts the Compose UI.

<a id="identity-xcconfig"></a>
## Generated iOS identity

*Always included.*

The app id, product name, version code and version name are written once, in `gradle/libs.versions.toml`. Xcode needs
the same values, so Gradle copies them into a file Xcode can read.

How it works:

- The Gradle task `:app:generateIosIdentityXcconfig` (in `app/build.gradle.kts`) writes
  `iosApp/Configuration/Identity.xcconfig` with `APP_ID`, `APP_PRODUCT_NAME`, `APP_VERSION_CODE` and
  `APP_VERSION_NAME`. The file starts with a "do not edit" header.
- The file is git-ignored. It is generated, not tracked, so a fresh checkout gets it on its first build.
- Every shared Xcode scheme (`iosApp Debug`, `iosApp Beta`, `iosApp Release`) has a build pre-action that runs
  `./gradlew :app:generateIosIdentityXcconfig -q` from the repository root, so the file is current before each build
  and a change in the catalog reaches the very next Xcode build.
- Every Kotlin/Native compile task whose name contains "Ios" also depends on the task, so a Gradle-driven iOS build
  never leaves the file behind the catalog.
- The task declares the file content as an input, so it rewrites the file only when a value changes.

How to use it: change the values in `gradle/libs.versions.toml` and build through a scheme. To regenerate by hand run
`./gradlew :app:generateIosIdentityXcconfig`.

Gotchas: Xcode ignores a failed pre-action. The stale identity check
([Stale identity check](#identity-verify-phase)) is what turns that silent failure into a build error.

<a id="xcconfig-layering"></a>
## Layered xcconfig files

*Always included.*

The Xcode project's three configurations take their settings from files in `iosApp/Configuration/` instead of from the
project file.

- `Config.xcconfig` holds what is shared: it includes `Identity.xcconfig` (an optional include, so a fresh checkout
  works before the first build), then sets `PRODUCT_NAME=$(APP_PRODUCT_NAME)`,
  `CURRENT_PROJECT_VERSION=$(APP_VERSION_CODE)`, `MARKETING_VERSION=$(APP_VERSION_NAME)` and an empty `TEAM_ID=`
  for the organisation's Apple team. It also includes the generated `Toolchain.xcconfig`, which sets the
  [Swift version](build-and-machine.md#toolchain-versions).
- `Config.Debug.xcconfig`, `Config.Beta.xcconfig` and `Config.Release.xcconfig` each include `Config.xcconfig` and add
  the per-configuration part:

| Configuration | `PRODUCT_BUNDLE_IDENTIFIER` | `DISPLAY_NAME` | `APP_BUILD_VARIANT` |
|---------------|-----------------------------|----------------|---------------------|
| Debug         | `$(APP_ID).debug`           | KMP Template Debug | `debug`         |
| Beta          | `$(APP_ID).beta`            | KMP Template Beta  | `beta`          |
| Release       | `$(APP_ID)`                 | KMP Template       | `release`       |

The suffixes match Android's `applicationIdSuffix` scheme, so Debug, Beta and Release install side by side on one
device. Beta also sets `KOTLIN_FRAMEWORK_BUILD_TYPE=release`: the Kotlin plugin infers the framework build type for
Debug and Release only, and Beta is the release code path.

How to use it: rename the display names in the three per-configuration files; set the organisation's team in
`TEAM_ID=` in `Config.xcconfig`. Do not set an app id or version here, they come from `Identity.xcconfig`.

<a id="build-variant-key"></a>
## Build variant key

*Always included.*

Each configuration names itself once, with `APP_BUILD_VARIANT` (`debug`, `beta` or `release`) in its
`Config.<Configuration>.xcconfig`. `iosApp/iosApp/Info.plist` carries it as `$(APP_BUILD_VARIANT)`.

How it works:

- `app/src/iosMain/kotlin/com/example/template/buildinfo/BuildFlags.ios.kt` reads the key from the main bundle's
  Info.plist. It does not look at the bundle id, whose suffix a developer's own team can change.
- `iosBuildFlagsFor` (`app/src/commonMain/kotlin/com/example/template/buildinfo/IosBuildFlagsTable.kt`) is the iOS
  table: `debug` is a developer build with wire name `debug`; `beta` and `release` are not, and send `release`.
- The key is deliberately not defaulted in `Config.xcconfig`.
- The dev menu, the verbose log and the variant the backend sees all follow this key.

What fails: a missing key stops the app at start with "APP_BUILD_VARIANT is missing from Info.plist;
Config.<Configuration>.xcconfig must set it." An unknown value stops it with "APP_BUILD_VARIANT is '<value>',
expected debug, beta or release." A check also compares the variant with the logger: if the variant says developer
build but the linked Kotlin framework is not a debug framework (or the other way round), the app stops with
"APP_BUILD_VARIANT '<key>' disagrees with the Kotlin framework". That means the xcconfig and the framework build
type drifted apart.

The unit test `IosBuildVariantKeyTest` pins the key in the xcconfig files.

To add a configuration: add a `Config.<Name>.xcconfig` that sets the key and a new row in `iosBuildFlagsFor`.

<a id="kotlin-framework-phase"></a>
## Kotlin framework build phase

*Always included.*

The iOS app has no code of its own beyond the shell; the shared code is the Kotlin framework `ComposeApp`. The build
phase "Compile Kotlin Framework" builds and embeds it on every Xcode build.

- The script runs `./gradlew :app:embedAndSignAppleFrameworkForXcode` from the repository root (`$SRCROOT/..`).
- If the environment variable `OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED` is `YES`, the script prints a message and skips the
  Gradle call.
- The phase runs second, after the identity check when that is present, and before "Sources".
- `ENABLE_USER_SCRIPT_SANDBOXING = NO` is set in all three build configurations of the project. With the sandbox on,
  the script phases cannot reach the Gradle outputs and the build fails.
- `KOTLIN_FRAMEWORK_BUILD_TYPE` (set per configuration in the xcconfig files) tells the Kotlin plugin whether to build
  the debug or the release framework.

Gotcha: the first build is slow because it compiles all of the Kotlin code through Gradle; later builds are
incremental.

<a id="uikit-shell"></a>
## UIKit app shell

*Always included.*

The entry point is UIKit, not the SwiftUI `App`. Under SwiftUI the window's root is a hosting controller the app does
not own, and UIKit asks only the root about the status bar and the home indicator.

Files in `iosApp/iosApp/`:

- `AppDelegate.swift` (`@main`): in `didFinishLaunching` it configures Firebase when a `GoogleService-Info.plist` is in
  the bundle, calls `IosAppStartup.shared.start()`, sets up notifications and registers for remote notifications. It
  hands the one window scene to `SceneDelegate`, and forwards push tokens and payloads to the Kotlin push bridge.
- `IosAppStartup.start()` (`app/src/iosMain/kotlin/com/example/template/IosAppStartup.kt`) starts Koin and the
  process-wide pieces. It runs on every launch, including a background launch where no scene connects. It is
  idempotent: `MainViewController` calls it too, and the second call returns at once.
- `SceneDelegate.swift`: builds the `UIWindow` with `ComposeHostingController` as its root only when a scene connects,
  so a background launch does not build the Compose tree. Nothing a background launch needs may start here.
- `ComposeHostingController.swift`: the window's root view controller. It embeds the Compose view from
  `MainViewController()` full screen and answers the status bar style, status bar hidden and home indicator questions
  from `IosSystemBarsBridge`, so Kotlin controls them. It attaches itself as the bridge's host in `viewDidLoad`.

Gotchas: put anything a background launch needs in `AppDelegate`, never in `SceneDelegate`. `ComposeHostingController`
is meant to stay the window's root for the life of the process; a host that is replaced must be released by whoever
replaces it.

<a id="info-plist-keys"></a>
## Info.plist decisions

*Always included.*

`iosApp/iosApp/Info.plist` is where the app's static settings live. The ones that are decisions:

- `CADisableMinimumFrameDurationOnPhone` is `true`: phones may run the display at 120 Hz.
- `ITSAppUsesNonExemptEncryption` is `false`: the export-compliance question is not asked on each upload.
- `CFBundleLocalizations` lists `en`, `ru` and `ar`: the languages the system offers for the app.
- `UILaunchScreen` uses the `LaunchBackground` colour and the `LaunchLogo` image (from `Assets.xcassets`) and respects
  the safe area insets.
- `CFBundleDisplayName` is `$(DISPLAY_NAME)`, set per configuration in the xcconfig files.
- `APP_BUILD_VARIANT` is `$(APP_BUILD_VARIANT)` (see [Build variant key](#build-variant-key)).
- `UIBackgroundModes` lists `remote-notification` for silent pushes.

To change one, edit the file; add a language here when you add its translations.

<!-- feature:identity-verify-phase:begin -->
<a id="identity-verify-phase"></a>
## Stale identity check

*Optional — `identity-verify-phase`.*

A shell build phase named "Verify Identity.xcconfig" is the first phase of the app target. It makes sure the identity
Xcode builds with is the one in `gradle/libs.versions.toml`.

Why it exists: the pre-action that generates `Identity.xcconfig` runs only when the build goes through a scheme, and
Xcode ignores a pre-action that failed. Without the check such a build ships stale values without a word.

How it works: the script reads `app-id`, `app-productName`, `app-versionCode` and `app-versionName` from the catalog
with `sed`, and compares each with `APP_ID`, `APP_PRODUCT_NAME`, `APP_VERSION_CODE` and `APP_VERSION_NAME` from the
build settings. The phase is always run (`alwaysOutOfDate`). Failures stop the build with an `error:` line:

- `cannot read <key> from gradle/libs.versions.toml; its format changed, so the identity check cannot run`
- `<SETTING> is empty: Identity.xcconfig is missing.`
- `<SETTING> is <value> but gradle/libs.versions.toml says <key> = <expected>.`

The last two end with the fix: build through the scheme, or run `./gradlew :app:generateIosIdentityXcconfig`.

Gotcha: the check parses the catalog with a regular expression, so a catalog format that changes the `key = "value"`
shape of those four lines makes it fail on purpose.

Without it: a build started outside a scheme, or after a failed pre-action, can ship a stale app id or version.

<!-- feature:identity-verify-phase:end -->

<!-- feature:dev-team-override:begin -->
<a id="dev-team-override"></a>
## Personal dev-team override

*Optional — `dev-team-override`.*

`Config.xcconfig` sets an empty `TEAM_ID=` for the organisation's Apple team. A developer without access to that team
can still run Debug on their own iPhone with a free personal team, without editing a shared file.

How to use it: create `iosApp/Configuration/DevTeam.xcconfig` with one line:

```text
TEAM_ID=<personal team id>
```

How it works: `Config.Debug.xcconfig` ends its include list with `#include? "DevTeam.xcconfig"`, an optional include, so
nothing breaks when the file is absent. The file is git-ignored, so it is never committed. Only Debug includes it:
Beta and Release always sign with the organisation's team.

Gotcha: a free personal team cannot sign push notifications. Remove `aps-environment` from
`iosApp/iosApp/iosApp.entitlements` locally, and do not commit that change.

Without it: a developer without the organisation's team has to edit `TEAM_ID` in the shared file to run on a device.

<!-- feature:dev-team-override:end -->

<!-- feature:outbox-background-wake:begin -->
<a id="outbox-background-wake"></a>
## Outbox background wake

*Optional — `outbox-background-wake`.*

iOS can wake the app in the background to drain the outbox. The wake is opportunistic: iOS decides when, if ever, so
the drain at launch stays the primary path.

How it works, in three places that must agree:

- `OutboxIosWiring` (`core/outbox/src/iosMain/kotlin/com/example/template/core/outbox/OutboxIosWiring.kt`) is the one
  process-wide instance of the wake scheduler, a `BGProcessingTask`. Swift reaches it without Koin, and Koin binds the
  same instance as the engine's wake scheduler.
- `AppDelegate.registerOutboxWake()` registers a `BGTaskScheduler` handler for the scheduler's `taskIdentifier`. It is
  called from `didFinishLaunching`, because the handler must be registered before that returns. The handler sets an
  expiration handler that marks the task failed, and calls `handleWake`, completing the task with whether the outbox
  drained.
- `Info.plist` lists the identifier under `BGTaskSchedulerPermittedIdentifiers` as
  `$(PRODUCT_BUNDLE_IDENTIFIER).uploader.drain` (the library derives it as `<bundle id>.uploader.drain`), and lists
  `processing` under `UIBackgroundModes`.

Gotchas: the identifier is derived from the bundle id, so Debug, Beta and Release each get their own. A task whose
identifier is missing from the plist is rejected by iOS. A background launch starts Koin through
`IosAppStartup.start()` in `AppDelegate`, and no scene is built.

Without it: the outbox drains only while the app runs; there is no background wake on iOS.

<!-- feature:outbox-background-wake:end -->
