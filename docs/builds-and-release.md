# Builds and release

This group covers how a project is created from the template, how it is built into files someone else can install
or publish, and the pieces that depend on the machine or the team: signing keys, optional Firebase, push, and
manual testing over adb. The same three build kinds (debug, beta, release) exist on Android and iOS and are named
alike in scripts, files and artifacts.

<a id="project-generator"></a>
## Project generator

*Always included.*

`scripts/init.sh` makes a new project from the template. It exists only in the template: the copy leaves out
`scripts/init.sh` and `scripts/features/`, so a created project does not contain it.

How it works:

- It checks the arguments first. `--package` must be at least two lowercase dotted segments of letters and digits
  (`com.company.app`), `--project` letters, digits and `_` starting with a letter. A bad value stops it before
  anything is created, as does a destination that already exists or an unknown feature name.
- It copies the template with `rsync`, leaving out build outputs, IDE state, `local.properties`, `debug.keystore`,
  output folders of the build scripts, `xcuserdata`, `Identity.xcconfig`, `DevTeam.xcconfig`, and the Firebase config
  files.
- It applies the feature choice, then rewrites text files: `com.example.template` becomes the new package,
  `KMP Template` the display name, `KMPTemplate` the project name. It moves every `com/example/template` source
  directory to the new package path and renames Room schema directories that carry the old package.
- It removes the README section between the template-only markers.
- It generates a new `debug.keystore` (only if the project still uses one), writes `local.properties` with the
  Android SDK (copied from the template's `local.properties`, else `ANDROID_HOME`, else
  `~/Library/Android/sdk`), and runs `git init -b main` with one commit.

Usage:

```bash
./scripts/init.sh --name "My App" --package com.company.myapp [--project MyApp] [--dest ../MyApp] \
                  [--features a,b,c | --without a,b,c]
./scripts/init.sh --list-features
```

`--project` defaults to `--name` without spaces and punctuation; `--dest` defaults to `../<project>`. With neither
`--features` nor `--without` the project gets every optional feature; `--features none` gives the bare frame.

Limits: it refuses to commit if a `.git` already exists in the destination (a copied worktree `.git` file would
otherwise land the commit in the template's repository). The template itself is not changed.

<a id="secrets-and-generated-ignores"></a>
## Secrets and generated files ignored

*Always included.*

`.gitignore` keeps secrets and build output out of git while the Xcode project stays tracked.

Ignored: `*.jks` and `*.keystore` (so the release key never gets committed), `local.properties`, `*.apk`, `*.aab`,
`**/build/`, `.gradle`, `.kotlin`, `.idea`, `xcuserdata`, `app/google-services.json`,
`iosApp/Firebase/*/GoogleService-Info.plist`, `iosApp/Configuration/Identity.xcconfig` (generated from
`gradle/libs.versions.toml` before every Xcode build), `iosApp/Configuration/Toolchain.xcconfig` (the
[Swift version](build-and-machine.md#toolchain-versions)), and `/app/release/` and `/app/beta/` (where Android Studio
puts a signed build, with its `mapping.txt`).

Tracked on purpose: `*.xcodeproj/project.pbxproj`, `xcshareddata/` (the shared schemes), the workspace contents
file. Everything else inside an `.xcodeproj` is ignored. `!src/**/build/` keeps source folders that happen to be
named `build`.

Each optional mechanism adds its own lines to this file (output folders of the build scripts, the debug keystore
exception, Maestro output), so a project created without a mechanism gets a `.gitignore` without those lines.

<a id="beta-channel"></a>
## Beta build channel

*Always included.*

A QA channel that is the release code path under its own ids, so a beta installs next to the store build.

Android, in `app/build.gradle.kts`:

- `beta` is created with `initWith(release)`, adds `applicationIdSuffix = ".beta"`, falls back to `release` for
  library variants, and signs with the release signing config.
- The `buildTypeTraits` table is the one place a build type is classified: `isDev` (only `debug`) and `wireName`, the
  value sent in `X-App-Variant` (`debug` for debug, `release` for every other type, beta included). A build type that
  is missing from the table fails Gradle configuration, not the app at launch.
- Tests read the table rows as text and pin what the `buildTypes` block really produced (signing, debuggability,
  minification, id suffix).

iOS, in `iosApp/Configuration/`: `Config.xcconfig` holds the shared settings; `Config.Debug.xcconfig`,
`Config.Beta.xcconfig` and `Config.Release.xcconfig` set the bundle id (`$(APP_ID).debug`, `.beta`, none), the display
name and `APP_BUILD_VARIANT` (`debug`, `beta`, `release`). Beta sets `KOTLIN_FRAMEWORK_BUILD_TYPE=release`, because the
Kotlin plugin infers the framework build type for Debug and Release only. `APP_BUILD_VARIANT` is not defaulted: the app
refuses to start with a missing or unknown value. The Xcode project has a scheme per configuration (`iosApp Debug`,
`iosApp Beta`, `iosApp Release`), and every scheme runs `:app:generateIosIdentityXcconfig` before building.

The app id, product name and version are written only in `gradle/libs.versions.toml`; both platforms read them from
there.

<a id="release-signing"></a>
## Release signing from local.properties

*Always included.*

The `release`, `beta` and `releaseDebuggable` builds are signed with a keystore described in the git-ignored
`local.properties`. `local.properties.example` is the documented template; copy it and fill it in.

```properties
signing.storeFile=release.jks   # relative to the repository root
signing.storePassword=
signing.keyAlias=
signing.keyPassword=
```

How it works: `app/build.gradle.kts` creates a `release` signing config from these keys (`storeFile` defaults to
`release.jks`, the others to an empty string). Without the keys everything up to signing works (compile, R8,
resources); only the signing step of `assembleRelease` / `bundleRelease` fails.

Worktrees: a git worktree has no `local.properties`, so `settings.gradle.kts` merges the main checkout's file with the
worktree's own, key by key. The keystore is looked up in the worktree first, then in the main checkout. A plain clone
is its own main checkout, so nothing changes.

Limits: keep the keystore and its passwords out of git; `*.jks` and `local.properties` are already ignored.

<a id="adb-ui-helper"></a>
## adb UI helper

*Always included.*

`./scripts/ui.sh` repeats the adb sequences of manual and exploratory testing: dump the screen, find an element, tap
it, type text, take a screenshot.

Commands:

```text
./scripts/ui.sh dump                  fresh uiautomator dump to /tmp/ui_dump.xml
./scripts/ui.sh shot [name]           screenshot to scripts/shots/<name-or-timestamp>.png
./scripts/ui.sh find <text-or-id>     bounds and center of an element
./scripts/ui.sh tap_id <resource-id>  find by resource-id and tap its center
./scripts/ui.sh tap_text <substring>  find by text and tap its center
./scripts/ui.sh tap_xy <x> <y>        raw tap in device pixels
./scripts/ui.sh type <text>           input text (spaces handled)
./scripts/ui.sh clear_field           clear the focused field
./scripts/ui.sh back                  KEYCODE_BACK
./scripts/ui.sh restart_app           force-stop and relaunch the app
```

How it works: coordinates come from the uiautomator bounds, so they are real device pixels. `find` matches a
resource-id exactly first, then a text substring. Finding by id works because the app root applies
`Modifier.testTagsAsResourceId()`, so every `TestTags` constant is a resource-id. A `Dialog` is its own window; its
content needs the modifier again.

Configuration: the target package is `UI_PKG`, by default the debug build (`<app-id>.debug`, read from
`gradle/libs.versions.toml` through `scripts/app-identity.sh`). It needs `adb` and `python3`; on Git Bash for Windows
it turns off path conversion and uses the native path for the dump.

<a id="firebase"></a>
## Optional Firebase

*Always included.*

Analytics and Crashlytics on both platforms switch on when the project's Firebase config file is present and stay off
otherwise. A project with no Firebase account builds and runs unchanged.

Android:

- `app/build.gradle.kts` applies the google-services and Crashlytics plugins only if `app/google-services.json`
  exists, because the google-services plugin fails the build without the file.
- `isFirebaseConfigured(context)` in `app/src/androidMain/kotlin/com/example/template/firebase/FirebaseServices.kt`
  checks that a `FirebaseApp` exists. `PlatformModule.android.kt` binds `FirebaseAnalyticsLogger`,
  `FirebaseCrashReporter` and `FirebasePushTokenProvider` when it does, and the no-op implementations otherwise.
- The JSON needs clients for the application id and for its `.debug` and `.beta` suffixes.

iOS:

- `iosApp/Firebase/Debug/`, `iosApp/Firebase/Beta/` and `iosApp/Firebase/Release/` each take that configuration's
  `GoogleService-Info.plist` (git-ignored). Each folder has a README saying so.
- `AppDelegate.swift` checks whether the plist is in the bundle; only then it calls `FirebaseApp.configure()` and
  installs the analytics and Crashlytics bridges into `IosFirebaseBridge`. Without the plist Firebase stays off, with
  no analytics, no Crashlytics, and push through raw APNs tokens.

Usage: add the file and rebuild; nothing else changes. Both file paths are git-ignored; commit them in your project
only if the team wants them in git.

<a id="push"></a>
## Push notifications

*Always included.*

Pushes from FCM (Android) and APNs (iOS) reach one event bus and one router, a tapped notification opens the app with
its payload, and the device's push token is sent with requests.

How it works:

- `PushMessage(data, wasTapped)` and `PushEventBus` live in `core/push`. The bus is a `Channel` (capacity 16, drops the
  oldest), not a shared flow, because a push tapped on a cold start arrives before any screen exists. There is exactly
  one collector, the app root, which hands each message to `PushRouter`
  (`app/src/commonMain/kotlin/com/example/template/push/PushRouter.kt`). The template's router only logs; route on the
  payload's data keys, never on the visible text.
- Android: `AppFirebaseMessagingService` emits a push received while the app runs. A notification push received in the
  background is shown by the system and reaches the app through the content intent when tapped
  (`MainActivity.deliverNotificationTap`).
- iOS: `AppDelegate` calls the Swift-facing `IosPushBridge` (`setToken(value:isFcm:)` and `deliver(data:wasTapped:)`).
  The bridge is bound to the bus at start-up; a push delivered before that is dropped.
- Token: `PushTokenProvider.currentToken()` returns a `PushToken` of type `FCM` or `APNS` (FCM on Android, and on iOS
  when Firebase Messaging is configured; raw APNs otherwise). `AppDeviceHeadersProvider` sends it as the
  `X-Push-Token` and `X-Push-Token-Type` headers on every request, so a rotated token needs no extra code.
  `NoPushTokenProvider` returns `null` when push is not configured, and the headers carry no token.

Limits: Android push needs the Firebase config file (see Optional Firebase). iOS needs the Push Notifications
capability; `archive-ios.sh` signs the archive ad hoc with `iosApp/iosApp/iosApp.entitlements` so the publishing team's
export requests it.

<!-- feature:setup-script:begin -->
<a id="setup-script"></a>
## First-time setup check

*Optional — `setup-script`.*

`./scripts/setup.sh` prepares a fresh checkout. It is safe to run again: it changes nothing that already exists.

What it checks:

- Required (a miss counts as a problem and gives a non-zero exit code): `java` (any JDK to start Gradle; the build
  downloads its own JDK 21) and `git`.
- Optional (reported as `skip`, exit code unchanged): Xcode command line tools (iOS only), `python3`, `adb`.
- The Android SDK: `ANDROID_HOME`, else `$LOCALAPPDATA/Android/Sdk` under Git Bash on Windows, else
  `~/Library/Android/sdk`. If `local.properties` is missing and the SDK exists, it writes `sdk.dir=...` there (in
  Windows form with forward slashes under Git Bash, because Gradle reads a backslash as an escape). If an SDK is
  missing it tells you to install Android Studio or set `ANDROID_HOME`.

It ends with `Ready: ./gradlew :app:assembleDebug` or the number of items to fix. Release signing keys are added by
hand; see `local.properties.example`.

Without it: a project has no one-command check of tools and no generated `local.properties`; Android Studio writes
`sdk.dir` on first sync.

<!-- feature:setup-script:end -->

<!-- feature:build-android:begin -->
<a id="build-android"></a>
## Android build script

*Optional — `build-android`.*

`./scripts/build-android.sh <debug|beta|release> [output-directory]` builds one variant and copies the result to a
folder (default `android-builds/` at the repository root, git-ignored).

How it works:

- It runs the qualified Gradle tasks `:app:assemble<Variant>` and, for beta and release, `:app:bundle<Variant>`.
  Qualifying with `:app:` matters: an unqualified `assembleDebug` would run in every module that has one.
- It first deletes the old `.apk` / `.aab` from Gradle's output folders, so whatever it finds afterwards is this
  build's output, not a leftover.
- After the build it looks for the file. If none exists it exits with `ERROR: the build reported success but produced
  no .apk in ...` (or `.aab`), and prints `APK: <path>` / `AAB: <path>` on success.
- An unknown variant stops it with `ERROR: unknown variant ...`.

```bash
./scripts/build-android.sh beta
./scripts/build-android.sh release ~/Desktop/to-qa
```

Limits: beta and release need the signing keys (see Release signing from local.properties). It works on bash 3.2 as
shipped with macOS.

Without it: you run the Gradle tasks and collect the files from `app/build/outputs` yourself.

<!-- feature:build-android:end -->

<!-- feature:archive-ios:begin -->
<a id="archive-ios"></a>
## iOS archive script

*Optional — `archive-ios`.*

`./scripts/archive-ios.sh <Debug|Beta|Release> [output-directory]` builds an Xcode archive with no team signature,
for whoever signs and uploads it. The default folder is `ios-archives/` at the repository root (git-ignored).

How it works:

- It runs `xcodebuild archive` for the scheme `iosApp <Configuration>` with `CODE_SIGNING_ALLOWED=NO`,
  destination `generic/platform=iOS`. No team or identity is needed.
- The name comes from `gradle/libs.versions.toml` through `scripts/app-identity.sh`:
  `<product>-debug-<yyyy-MM-dd-HH-mm>.xcarchive` for Debug and
  `<product>-<configuration>-v<versionCode>-n<versionName>.xcarchive` for Beta and Release.
- If the archive has no `Products` folder, it removes the partial result and exits with `ERROR: archive was not
  produced`, so a failed run leaves nothing a hand-off could pick up.
- It then signs the app ad hoc (`codesign --force --sign -`) with `iosApp/iosApp/iosApp.entitlements`. Without
  that, the archive has no entitlements, the publishing team's export would not request Push Notifications, and the
  signed app would get no push. All configurations share one entitlements file (`aps-environment` set to
  `development`); the export re-signs with the distribution profile and switches it to `production`.

Hand-off: whoever publishes signs and exports the archive (Organizer, or `xcodebuild -exportArchive` with an
`ExportOptions.plist`) and uploads the `.ipa` with Transporter. Upload it as it is: `codesign --force` without
`--entitlements` drops every entitlement.

Limits: needs a Mac with Xcode.

Without it: you archive from Xcode with your own signing setup.

<!-- feature:archive-ios:end -->

<!-- feature:build-all:begin -->
<a id="build-all"></a>
## Build everything at once

*Optional — `build-all`.* Needs `build-android` and `archive-ios`.

`./scripts/build-all.sh` builds every distributable into one folder at the repository root,
`builds-<yyyy-MM-dd-HH-mm>-v<versionCode>-n<versionName>/` (git-ignored as `builds-*`).

How it works:

- It calls `build-android.sh` for `debug`, `beta` and `release` (APKs, plus an AAB for beta and release), then
  `archive-ios.sh` for `Debug`, `Beta` and `Release`.
- On a host that is not a Mac (`uname -s` is not `Darwin`) the iOS archives are skipped with a message.
- A variant that fails does not stop the run. Its full log is saved as `<label>-FAILED.txt` in the output folder
  (labels such as `android-beta` or `ios-release`); a successful step prints its produced file name.
- At the end it lists the folder.

Without it: you run the Android and iOS scripts one by one.

<!-- feature:build-all:end -->

<!-- feature:artifact-naming:begin -->
<a id="artifact-naming"></a>
## Self-describing artifact names

*Optional — `artifact-naming`.*

A build handed to someone says what it is without opening it.

- APK: `<project>-<variant>-v<versionCode>-n<versionName>.apk`; for debug, `<project>-debug-<yyyy-MM-dd-HH-mm>.apk`
  because debug is rebuilt many times a day.
- AAB: the same pattern, `.aab`; debug is `<project>-debug.aab`.

How it works, in `app/build.gradle.kts`: an `androidComponents.onVariants` block sets `outputFileName` of every
output. A second block, in `afterEvaluate`, sets `finalBundleFile` of each `FinalizeBundleTask`, because that is what
every consumer of the bundle reads, so the file is named rather than renamed on disk afterwards. The project name is
`rootProject.name`; code and name come from `gradle/libs.versions.toml`.

Gotcha: the variant API of AGP 9 exposes `outputFileName` as a property. Casting to the old `BaseVariantOutputImpl`
returns `null` and the rename silently stops.

Without it: files keep AGP's default names such as `app-release.apk`, and the build scripts still find them by
extension.

<!-- feature:artifact-naming:end -->

<!-- feature:debug-keystore:begin -->
<a id="debug-keystore"></a>
## Shared debug keystore

*Optional — `debug-keystore`.*

`debug.keystore` at the repository root is committed, and the `debug` signing config in `app/build.gradle.kts` uses
it. Every machine then signs debug builds with the same key, so a debug build installs over one made elsewhere, and
anything registered against the debug SHA-1 keeps matching.

`.gitignore` ignores `*.keystore` and re-includes `debug.keystore` with an exception line.

When a project is created, `scripts/init.sh` generates a fresh `debug.keystore` (PKCS12, alias `androiddebugkey`,
password `android`, valid about 30 years) rather than copying the template's. The debug SHA-1 is what Firebase and
Google sign-in register, so two projects must not share one.

Limits: the password is the well-known `android`; the key is for debug builds only, never release.

Without it: Android uses each developer's own `~/.android/debug.keystore`, so debug builds from two machines cannot
install over each other.

<!-- feature:debug-keystore:end -->

<!-- feature:maestro:begin -->
<a id="maestro"></a>
## Maestro end-to-end flow

*Optional — `maestro`.* Needs `sample-feature`, `settings-feature` and `mock-backend`.

`./scripts/maestro.sh [flow-or-folder...]` runs the Maestro smoke flow in `.maestro/` against the debug build; with no
argument it runs `.maestro/flows`.

How it works:

- The script reads the app id from `gradle/libs.versions.toml` and runs
  `maestro test -e APP_ID=<app-id>.debug ...`. No flow names the id: `.maestro/flows/smoke.yaml` starts with
  `appId: ${APP_ID}`.
- `.maestro/config.yaml` includes `flows/*`.
- The smoke flow launches the app, waits up to 15 seconds for the sample list, opens the first item, checks the
  detail title, goes back, opens settings, checks the settings screen, switches the theme to dark and goes back.
- Elements are found by Compose test tags exposed as resource ids (`sample_list_list`, `sample_detail_title`,
  `settings_root` and so on).

Usage: start the debug build with the mock backend on (dev menu) so the flow needs no server, then run
`./scripts/maestro.sh`.

Limits: needs the `maestro` CLI installed and a running device or emulator. Run artefacts go to `.maestro/output/`,
which is git-ignored.

Without it: there is no scripted end-to-end check; `./scripts/ui.sh` still allows manual exploration.

<!-- feature:maestro:end -->
