# App frame

The `app` module is the shell that turns the layers and features into a running application on both platforms. It owns
process start-up, the dependency graph, the screen registry and root navigation, the build types and the release
configuration, and the tests that guard them. Nothing in it is business logic: it only wires the other modules
together.

<a id="app-startup"></a>
## Idempotent app start-up

*Always included.*

**Problem.** Several entry points want the process up: on Android `MainApplication`, on iOS the app delegate (every
launch, background launches for the outbox's background task included) and the first scene. Starting Koin or the outbox
engine twice breaks both.

**How it works.** `AppStartup.start(config, platformModule, platformDeclaration)` in
`app/src/commonMain/kotlin/com/example/template/di/AppStartup.kt` claims a private `AtomicBoolean` with
`compareAndSet(false, true)`. The loser returns at once, before any Koin work. The flag is claimed before the work,
not after, so a start that throws is never run again over a half-built graph; the exception reaches the first caller
and the crash handler records it. The winner then:

1. calls `startKoin` with the platform declaration and `appModules(config, platformModule)` (skipped if Koin is already
   running);
2. installs the crash reporter's log sink and logs the previous run's crash, when those mechanisms are present;
3. calls `UploaderEngine.start()`, which drains whatever a previous process left in the outbox and registers the engine
   for the platform wake.

`resolveAppConfig(plainStorage)` builds the immutable `AppConfig` (base URL, debug flag, mock flag) before Koin
exists, from `buildFlags.isDev` and, in a project with the dev menu, the stored overrides.

**Entry points.**

- Android: `MainApplication.onCreate` installs the crash handler (before Koin, so a crash in DI setup is recorded),
  resolves the config through a throwaway `createKeyValueStorage`, calls `AppStartup.start` with `androidContext`, then
  resolves `SystemBarsController` eagerly so it sees the activity-resumed callback of the first activity, and creates
  the default notification channel.
- iOS: `IosAppStartup.start()` (`app/src/iosMain/.../IosAppStartup.kt`) returns at once when Koin already exists,
  otherwise installs the crash handler, resolves the config, calls `AppStartup.start` and binds `IosPushBridge` to the
  `PushEventBus`. `MainViewController()` calls it too. From Swift: `IosAppStartup.shared.start()`.

**Gotchas.** The crash handler must be installed by the caller before `AppStartup.start`. Keep any new
process-wide work inside `AppStartup.start`, never in an entry point, or it runs once per entry point.

<a id="dependency-graph"></a>
## Koin dependency graph

*Always included.*

**What it is.** One Koin module per layer, collected by `appModules(config, platformModule)` in
`app/src/commonMain/kotlin/com/example/template/di/AppModules.kt`: platform module first, then the app, session,
network, settings, analytics, push, database and outbox modules, followed by each feature's module. A new feature adds
its module to that list.

**Platform half.** `expect val platformModule` (`di/PlatformModule.kt`) has an `actual` per platform
(`PlatformModule.android.kt`, `PlatformModule.ios.kt`): key-value stores (plain and Keystore/Keychain-backed secure),
connectivity, the Room database, the outbox wake scheduler, activity access and system bars, and the analytics, crash
and push-token implementations. On Android the Firebase implementations are bound only when `isFirebaseConfigured`;
otherwise the no-op ones are.

**Rules for definitions.** Every definition is written under the project's detekt rules (module `detekt-rules`,
rule set `project`):

- `factory` is the default. A `single` needs, as the first line of the comment above it,
  `// single: <STATE|RESOURCE|STARTUP|EXPENSIVE|LIBRARY> — <reason>` (an em dash); `STATE` also names the member that
  holds the state in backticks. A `single:` tag above a `factory` is reported too.
- `single { Impl() } bind Api::class`, not `single<Api> { Impl() }`.
- Dependencies are resolved into typed locals at the top of a definition (`val dao: Dao = get()`), never inline.
- A class takes the objects it calls, not lambdas.

```kotlin
// single: STATE — Keeps `themeModeState` and `languageState`, which the root and the settings screen must share.
single {
    val storage: KeyValueStorage = get()
    AppSettingsRepository(storage = storage)
}
```

**Gotchas.** Cycles between definitions are broken with `inject()` (a `Lazy`), as `TokenRefreshCoordinator` does for
`SessionManager`. Every `SessionCleaner` is registered with `bind SessionCleaner::class`; `SessionManager` collects
them with `getAll()`.

<a id="navigation"></a>
## Screen registry and root stack

*Always included.*

**What it is.** `app/src/commonMain/kotlin/com/example/template/navigation/AppNavigation.kt` holds three things:

- `ScreenConfigRegistryHolder`: the one `ScreenConfigRegistry` in which every screen of the app is registered. A new
  feature adds its `xxxScreens()` call here (`screen(::SomeComponent)` per screen).
- `StartScreenConfig`: the first screen of a cold start and the one a sign-out returns to.
- `RootLineNavigationConfig`: the root `LineNavigation` stack, starting at `StartScreenConfig`, with the fixed
  `id = 1L`.

**Why the id is fixed.** The saved stack is keyed by it. The default id is random, so it would change on every cold
start and the restored stack would be silently dropped after process death. Rotation and other recreations are covered
by `retainedComponent` in `MainActivity` (which declares no `configChanges`); on iOS `MainViewController` creates the
root once per scene.

**Route ports.** A feature never imports another feature's screens. It declares an interface of the screens it needs
(for example `SampleRoutes.settings(): ScreenConfig`), takes it with `by inject()`, and the app implements the interface
in `AppRoutes` (a Koin `factory` in `appModule`). Features therefore stay independent and build in parallel.

**Gotchas.** Every `ScreenConfig` is `@Serializable` and is written into the saved navigation state, which is why
release shrinking keeps the serializer members (see "Release shrinking and lint rules").

<a id="force-logout"></a>
## Sign-out returns to the start screen

*Always included.*

**What it is.** Ending a session by force (the sign-out button, a rejected refresh token, the dev menu) calls
`SessionManager.forceLogout()`: it runs every `SessionCleaner`, then calls a navigation handler on the main thread. The
handler is registered by the app root.

**How it works.** `ForceLogoutHandler` in `app/src/commonMain/kotlin/com/example/template/App.kt` registers, inside a
`DisposableEffect`, a handler that calls `replaceAll(StartScreenConfig)` on the root `LineNavigationComponentController`
and clears it on dispose. The handler is owned by an identity, not by the root:

- `App(root, nativeComponentKey)` receives a fresh `nativeComponentKey` per `MainActivity` instance.
- `setForceLogoutHandler(owner, handler)` replaces any previous handler (the latest caller wins).
- `clearForceLogoutHandler(owner)` clears only if `owner` still owns the handler.

The root outlives an Activity recreation, so keyed by the root alone, the old Activity's late teardown could wipe the
new Activity's handler. With a per-instance owner the stale clear is ignored. On iOS no key is passed and a
`remember`ed object is the owner.

**Related behaviour (in `SessionManager`).** A session ends once: repeated calls after a completed logout are no-ops
until the token store reports a new session. A logout that reached no handler does not count as ended, so the next call
still gets the user out. Each cleaner is bounded by a timeout, so one stuck cleaner cannot block sign-out.

<a id="build-types"></a>
## Build types and build flags

*Always included.*

**What it is.** What a build type is (as opposed to how it is packaged) is written once per platform:

- Android: the `buildTypeTraits` table in `app/build.gradle.kts`, one row per build type with two traits: `isDev` (the
  developer build: custom backend address, verbose log; only `debug`) and `wireName` (the variant the backend sees in
  `X-App-Variant`: `debug` for a developer build, `release` for every other, beta included). `androidComponents.onVariants`
  turns the row into the `IS_DEV_BUILD` and `VARIANT_WIRE_NAME` constants of `BuildConfig`.
- iOS: the `APP_BUILD_VARIANT` key (`debug`, `beta` or `release`) set per configuration in
  `iosApp/Configuration/Config.<Configuration>.xcconfig` and carried by `Info.plist`.

Packaging stays in the `buildTypes` block: id suffix, signing, minification, debuggability.

| Build type | Android | iOS configuration | `isDev` | `wireName` | R8 |
|---|---|---|---|---|---|
| debug | `.debug` id | Debug | yes | `debug` | no |
| beta | `.beta` id | Beta | no | `release` | yes |
| release | store id | Release | no | `release` | yes |

**Reading the answer.** Code reads `buildFlags` (`com.example.template.buildinfo.BuildFlags`, an `expect val`) and
nowhere else. The Android `actual` copies the generated constants; the iOS `actual` reads `APP_BUILD_VARIANT` from the
bundle and looks it up in `iosBuildFlagsFor`. Both also check the result against the logger's own debug flag
(`AppLogging.logsAsDebugBuild`) and fail the start with a message if the two disagree, which catches a build type added
without the logger following.

**What fails, and how.**

- An Android build type with no row: the Gradle configuration fails with
  `Build type '<name>' has no row in buildTypeTraits (app/build.gradle.kts). Add one: ...`.
- An iOS build with a missing or unknown `APP_BUILD_VARIANT`: the app refuses to start
  (`APP_BUILD_VARIANT is '<x>', expected debug, beta or release. ...`). There is no default variant on purpose.

**Adding a build type.** Add its `buildTypes` entry, add its row to `buildTypeTraits`, and (for iOS) a configuration with
its own xcconfig and key.

**Gotchas.** iOS Beta builds the release framework, so nothing about it can be derived from the framework's debug flag;
this is why iOS has its own table. Beta sends `release` on the wire on both platforms, so the backend cannot tell a
tester's build from the store's; changing that is a decision for the owner.

<a id="backend-environments"></a>
## Backend environments

*Always included.*

**What it is.** The `BackendEnvironment` enum (`app/src/commonMain/kotlin/com/example/template/devmenu/BackendEnvironment.kt`,
package `com.example.template.network`) holds the backend URLs: `PRODUCTION` (`https://api.example.com`) and `STAGING`
(`https://staging.api.example.com`). Replace them with your backend's.

**How it works.** `BackendEnvironment.defaultFor(isDebugBuild)` returns `STAGING` for a developer build and `PRODUCTION`
for every other. `resolveAppConfig` puts that URL into `AppConfig.baseUrl`, which `HttpClientFactory` and
`HttpTokenRefreshApi` read. `AppConfig` is an immutable snapshot built once before Koin starts and never changes in
place.

**Gotchas.** The HTTP client rejects a base URL that is not absolute when it is built, and the bearer token goes only to
the backend's own origin (`BackendHost`). The enum's file sits under `devmenu/`, but its package is `com.example.template.network`.

<a id="release-shrinking"></a>
## Release shrinking and lint rules

*Always included.*

**What it is.** Decisions a release build cannot be produced without.

**R8.** The `release` build type (and `beta`, which `initWith`s it) sets `isMinifyEnabled = true` with
`proguard-android-optimize.txt` plus `app/proguard-rules.pro`. Compose, Decompose, Ktor, Koin, Room and the toolkit
libraries ship consumer rules; `proguard-rules.pro` only adds the kotlinx.serialization keep rules (the library's
canonical ones): the `Companion` fields, the `serializer()` members and the `INSTANCE` of serializable objects. Every
Decompose `ScreenConfig` is `@Serializable` and is serialized into the navigation stack, so stripping its generated
serializer would break navigation restoration. A new `@Serializable` type needs no extra rule.

**Resource shrinking stays off.** Compose Multiplatform packs UI resources as assets, which the resource shrinker would
drop.

**Lint.** `app/lint.xml` records each ignored check with its reason, next to the entry:

- `NotShrinkingResources`: resource shrinking is off on purpose.
- `AllowBackup` and `DataExtractionRules`: backups are off on purpose (see "Backups switched off").

When you ignore another check, add it there with a comment saying why; do not add silent suppressions.

**Gotchas.** The release signing config reads `signing.*` keys from `local.properties` (see
`local.properties.example`). Without them everything up to signing works (compile, R8, resources); only the signing step
of `assembleRelease` / `bundleRelease` fails.

<a id="backups-off"></a>
## Backups switched off

*Always included.*

The manifest (`app/src/androidMain/AndroidManifest.xml`) sets `android:allowBackup="false"`. The auth session lives in
Keystore-backed secure storage and must never be restored onto another device. Everything else is re-fetched.
Because the lint checks `AllowBackup` and `DataExtractionRules` would flag the choice, they are ignored in
`app/lint.xml` with this reason.

<a id="edge-to-edge"></a>
## Edge-to-edge and system bars

*Always included.*

**What it is.** The app draws behind the system bars; the bars are transparent and their icons follow the theme.

**Android.**

- `MainActivity.onCreate` calls `enableEdgeToEdge` with transparent navigation-bar scrims
  (`SystemBarStyle.auto(lightScrim = TRANSPARENT, darkScrim = TRANSPARENT)`) and, on API 29+, sets
  `isNavigationBarContrastEnforced = false`. The no-argument `enableEdgeToEdge()` leaves a translucent band behind a
  three-button navigation bar.
- The `Theme.App.Main` style sets a transparent navigation bar colour and turns the contrast enforcement off, because
  dialog windows (a `ModalBottomSheet`) never pass through `enableEdgeToEdge`.
- The `SystemBarsController` (toolkit module `kmptoolkit-systembars`) is created in the Android platform module with an
  `ActivityAccess` that tracks `MainActivity` only, so an activity launched on top never receives this app's bars.

**Icons follow the theme.** `SystemBarIcons` in `App.kt` writes `statusBarIcons` and `navigationBarIcons` of the base
configuration in a `SideEffect`: light icons over a dark theme, dark over a light one. Only the base configuration's
icon axes are written, so a screen that hides the bars through an override keeps them hidden.

**iOS.** `IosSystemBarsBridge` (`app/src/iosMain/.../systembars/IosSystemBarsBridge.kt`) is the only thing about system
bars that crosses into Swift. `MainViewController()` installs the controller into it before the host exists;
`ComposeHostingController` (Swift, the window's root view controller) calls `attachHost` in `viewDidLoad` and overrides
`preferredStatusBarStyle`, `prefersStatusBarHidden` and `prefersHomeIndicatorAutoHidden` to read the bridge's
properties. Every member is a `Boolean`, a `Long` or a `UIViewController`, so no toolkit type has to be exported into the
ObjC header. The library asks UIKit to re-read the values on every configuration change; there is no callback for Swift
to implement.

**Gotchas.** Resolve the `SystemBarsController` at start-up (`MainApplication` does): it learns which activity is on
screen from the activity-resumed callback, and the first composition runs after `MainActivity` has already resumed.

<a id="test-task-defaults"></a>
## Unit test task defaults

*Always included.*

`app/build.gradle.kts` configures every `Test` task of the app:

- `maxHeapSize = "3072m"`: Robolectric with Compose needs more than the Android Gradle plugin's default heap.
- `--add-opens=java.base/jdk.internal.access=ALL-UNNAMED`: Robolectric's SDK 36+ sandbox reaches into
  `jdk.internal.access`, which the JDK allows only with this flag.
- `maxParallelForks` is the number of processors minus one (at least 1). Override on a memory-constrained runner with
  `-PtestForks=N`.
- Failed-test logging only (`events("failed")`) with full exception format, stack traces and causes.
- `isIncludeAndroidResources = true` in `testOptions.unitTests`, so Robolectric can load resources.

The manifest also declares `androidx.activity.ComponentActivity`: `createComposeRule()` launches one, and Robolectric
starts only declared activities.

```bash
./gradlew :app:testDebugUnitTest -PtestForks=2
```

Library modules get the Robolectric dependencies and the resource flag from the `convention.robolectric` plugin
(`build-logic/`).

<a id="ios-framework"></a>
## iOS framework export

*Always included.*

The `iosArm64` and `iosSimulatorArm64` targets of `app` each build one static framework, `ComposeApp`
(`app/build.gradle.kts`):

- `isStatic = true`;
- `binaryOption("bundleId", "$appId.ComposeApp")`, derived from the app id in `gradle/libs.versions.toml` and stated
  explicitly because Kotlin/Native otherwise warns and falls back to the bare base name;
- `export(...)` of `core:analytics`, `core:push`, `core:outbox` and the uploader library.

Swift names classes of these modules directly. Kotlin/Native writes a module's API into the ObjC header only when the
module is an `api` dependency of `app` and is also exported here, so the two lists must change together. Anything Swift
does not name stays internal (which is why `IosSystemBarsBridge` exposes plain types).

The same file generates what Xcode needs from the one app identity: `:app:generateIosIdentityXcconfig` writes
`iosApp/Configuration/Identity.xcconfig` (app id, product name, version code and name) and runs as a pre-action of every
iOS scheme and before every Kotlin/Native compile, so it is never behind `gradle/libs.versions.toml`. The file is
generated and not tracked.

**Gotchas.** A module that Swift starts using must be added to both `api(...)` and `export(...)`, or the Swift build
fails to find the type.

<!-- feature:dev-menu:begin -->
<a id="dev-menu"></a>
## Debug dev menu

*Optional — `dev-menu`.*

**What it is.** A small DEV badge at the bottom-left corner of a debug build. Tapping it opens a dialog to switch the
backend (a radio per `BackendEnvironment`: production, staging, local, or a custom base URL), toggle the mock backend
when the project has one, and press "Apply and restart" or "Reset". Release builds draw nothing and every entry point is
a no-op. The texts are English on purpose: a developer tool, not translated.

**How it works.** Files under `app/src/commonMain/kotlin/com/example/template/devmenu/`:

- `DevMenuHost` wraps the app content (in `App.kt`) and draws the badge and the dialog when `controller.isAvailable`
  (`AppConfig.isDebugBuild`).
- `DevMenuController` holds the open flag (a Koin `single`, so the badge and the dialog read one flag).
  `applyAndRestart` validates the URL with `BackendHost.isAbsoluteBackendUrl`, saves, calls
  `SessionManager.forceLogout()` and then `AppRestarter.restart()`; `resetAndRestart` clears the overrides first. The
  user is signed out because a session of one backend is meaningless, or valid on a different server, after the switch.
- `DevMenuConfigStore` persists the overrides under the keys `devmenu.base_url` (and `devmenu.mock_enabled` with the mock
  backend). `effectiveBaseUrl` returns the stored value only in a developer build and only when it is a usable absolute
  URL; an unusable value is ignored, not removed, because a persisted bad value would crash every launch.
- `resolveAppConfig` reads the overrides through a throwaway plain store before Koin starts, so the first frame already
  runs on them. `AppConfig` stays an immutable snapshot; that is why a change needs a restart.
- `AppRestarter` (`core/platform`) is the port. `AndroidAppRestarter` starts the launcher activity in a fresh task and
  calls `exitProcess(0)`. `IosAppRestarter` only calls `exit(0)` because iOS does not let an app relaunch itself; start
  it again from Xcode or the home screen.
- `BackendEnvironment.LOCAL` is `http://10.0.2.2:8080`, the host loopback as the Android emulator sees it. On iOS use the
  host's LAN address in the custom field.
- `app/src/androidMain/res/xml/network_security_config.xml` permits cleartext only to `10.0.2.2` and `localhost`, so the
  local backend works while everything else stays HTTPS only.

**Test.** `app/src/commonTest/kotlin/com/example/template/DevMenuConfigStoreTest.kt`.

**Gotchas.** The storage writes synchronously (`commit()`), which matters because the process is killed right after a
write.

**Without it.** A project created without it has no backend switching at run time: the backend is the build's default
(`STAGING` for debug, `PRODUCTION` otherwise), cleartext traffic is not permitted at all, and there is no DEV badge.

<!-- feature:dev-menu:end -->

<!-- feature:sample-feature:begin -->
<a id="sample-feature"></a>
## Sample feature

*Optional — `sample-feature`.*

**What it is.** `feature/sample/` is a complete, small reference slice to copy the shape of every new feature from: a
list and a detail screen that show items, toggle a favorite and work offline.

**What it contains (under `feature/sample/src/commonMain/kotlin/com/example/template/feature/sample/`).**

- `presentation/list`, `presentation/detail`: Decompose components with their state, actions and Compose screens.
- `domain`: the `SampleRepository` interface, the `SampleItem` model and use cases (`ObserveSampleItemsUseCase`,
  `ObserveSampleItemUseCase`, `RefreshSampleItemsUseCase`, `ToggleFavoriteUseCase`).
- `data`: `SampleRepositoryImpl`, the Room table (`SampleItemEntity`, `SampleItemDao`, with `app/schemas/...1.json`
  committing its schema), the Ktor `SampleApi` with its DTOs, mappers, and a mock responder for the mock backend.
- `data/outbox/SampleFavoriteHandler`: delivers a favorite change through the outbox, so it survives process death, waits
  for the network, retries with back-off, orders per item id, and drops a 4xx (the server will never accept it).
- `data/SampleSessionCleaner`: wipes the cached list on sign-out.
- `di/SampleModule.kt` (`sampleModule`, `factory` everywhere), `SampleScreens.kt` (`sampleScreens()`) and `SampleRoutes`
  (the route port to other features).
- Tests under `src/commonTest` and `src/test`.

**How the app wires it.** `appModules` lists `sampleModule`; `databaseModule` exposes `sampleItemDao()`;
`ScreenConfigRegistryHolder` calls `sampleScreens()`; `StartScreenConfig` is `SampleListScreenConfig`; `AppRoutes`
implements `SampleRoutes`.

**How to use it.** Copy the slice into a new `feature/<name>` module and follow the steps in `README.md` (module, DI,
screens, database, test tags, strings in every language). Delete `feature/sample/` once real features exist.

**Without it.** The app starts on an empty placeholder `HomeScreenConfig` / `HomeComponent` that shows the word "Home"
(declared in `AppNavigation.kt`); replace it with the first real screen.

<!-- feature:sample-feature:end -->

<!-- feature:app-settings:begin -->
<a id="app-settings"></a>
## Theme and language switching

*Optional — `app-settings`.*

**What it is.** The app follows the device theme and language, or a choice the user saved, applied to every string, the
locale, the layout direction and the theme.

**How it works.**

- `AppSettingsRepository` (`core/settings`, a Koin `single` in `settingsModule`) persists `settings.theme_mode` and
  `settings.language` in the plain key-value store and publishes them as `StateFlow`s. An unknown or missing stored key
  falls back to `System`. Constructing it applies the stored language at once, before any screen exists.
- `ThemeMode`: `System`, `Light`, `Dark`. `AppLanguage`: `System`, `English`, `Russian`, `Arabic`, each with a persisted
  key (never change an existing one), a language code, its own name shown untranslated, its reading direction and
  whether CLDR has plural rules for it.
- `App.kt` collects both flows; `System` theme follows `isSystemInDarkTheme()`. `AppLocale` wraps everything, theme
  included, because the language decides the layout direction and the locale every string resolves under.
- Android only: `MainActivity.attachBaseContext` locks the app language into the Activity's resources before anything
  inflates, and `MainApplication` serves its own resources through `LocalizedApplicationResources`, because Android
  rebuilds the process locale from the Application's resources on configuration changes that do not recreate the
  Activity, which would quietly put the process back on the device language.
- The language also reaches the backend headers through `AppDeviceHeadersProvider`, when device headers are present.

**Adding a language.** Add an entry to `AppLanguage` (look up `hasCldrPluralRules`; a wrong `true` crashes that
language's plural strings) and a `values-<code>/strings.xml` in every module with Compose resources.

**Without it.** A project created without it always follows the device theme and language; there are no stored settings.

<!-- feature:app-settings:end -->

<!-- feature:settings-feature:begin -->
<a id="settings-feature"></a>
## Settings screen

*Optional — `settings-feature`.* Needs `sample-feature` and `app-settings`.

**What it is.** `feature/settings/` is a screen where the user picks the theme and the language and sees the app
version. It is opened from the sample list through the `SampleRoutes` port.

**How it works.**

- `SettingsComponent` and `SettingsScreen` (`presentation/`): the screen reads the current choices and the `AppVersion`
  (name and code, generated from `gradle/libs.versions.toml`).
- `SettingsUseCases.kt`: `ObserveAppSettingsUseCase` combines theme and language into `AppSettings`;
  `SetThemeModeUseCase` and `SetAppLanguageUseCase` write through `AppSettingsRepository`.
- `SettingsModule.kt` binds them; `settingsScreens()` registers the screen; `AppRoutes.settings()` returns
  `SettingsScreenConfig`; the sample list calls `routes.settings()` from its settings button.
- Strings exist in every language of the app.

**Without it.** A project created without it has no settings screen (theme and language can still follow the device or a
stored value).

<!-- feature:settings-feature:end -->

<!-- feature:baseline-profile:begin -->
<a id="baseline-profile"></a>
## Baseline profile

*Optional — `baseline-profile`.*

**What it is.** A baseline profile lists the code Android should compile ahead of time at install instead of
interpreting it on the first launches. The `baselineprofile/` module records it.

**How it works.** `baselineprofile/` is an `androidTest` module targeting `:app`. `BaselineProfileGenerator` (a
`BaselineProfileRule`) records a cold start: press home, start the activity, wait for idle, with
`includeInStartupProfile = true`. The target app id comes from the `targetAppId` runner argument the Android Gradle
plugin passes, so it is not written in the test. `app` applies the `androidx.baselineprofile` plugin and declares
`baselineProfile(projects.baselineprofile)`.

**How to use it.** On a device or emulator (API 28+):

```bash
./gradlew :app:generateReleaseBaselineProfile
```

The plugin builds a non-minified release of `:app`, runs the generator and writes `baseline-prof.txt` under
`app/src/release/generated/baselineProfiles/`; commit that file. Extend the generator with the app's hot paths (open a
list, scroll it) once they exist. `enableEmulatorDisplay = false` is set for steadier numbers.

**Gotchas.** The plugin adds `nonMinified<Type>` and `benchmark<Type>` copies of the non-debuggable build types. They
take the row of the type they were copied from in `buildTypeTraits` (matched by the `baselineProfileTypeName` regex);
a copy of a type with no row is unclassified and fails configuration like any other.

**Without it.** A project created without it ships no baseline profile, so the first launches after install are slower,
and the build type table does not know the copy names.

<!-- feature:baseline-profile:end -->

<!-- feature:release-debuggable:begin -->
<a id="release-debuggable"></a>
## Debuggable release build type

*Optional — `release-debuggable`.*

**What it is.** A `releaseDebuggable` build type for stepping through release behaviour on a device. It is declared in
`app/build.gradle.kts` as `initWith(release)` with `isMinifyEnabled = false` and `isDebuggable = true`, and
`matchingFallbacks += "release"`.

**How it behaves.** It is the release code path: signed with the release key, the store application id (no suffix, so
it replaces a release install instead of sitting beside it), `wireName` `release`, and `isDev = false`. It is therefore
not a developer build: no dev menu, no mock backend, no verbose log. Its row in `buildTypeTraits` says so.

| Signing | Debuggable | R8 | `isDev` | `wireName` |
|---|---|---|---|---|
| release key | yes | no | no | `release` |

**Gotchas.** For local debugging only; never distribute it. It has no iOS counterpart.

**Without it.** A project created without it has only `debug`, `beta` and `release`.

<!-- feature:release-debuggable:end -->

<!-- feature:build-type-guards:begin -->
<a id="build-type-guards"></a>
## Build type guard tests

*Optional — `build-type-guards`.*

**What it is.** Tests that pin the build classification so that it cannot drift without a visible, deliberate edit.
They live in `app/src/test/kotlin/com/example/template/buildinfo/`.

**How it works.**

- `BuildMatrix` is a literal behaviour matrix: for each Android build type and iOS configuration, `isDev`, `wireName`,
  signing, debuggable, minified and id suffix. A change to a cell shows in review as an edit to this file.
- `writeVariantBuildValues` (a task of `app/build.gradle.kts`, with no variant dependencies, so signing keys are not
  needed) records per build type the values `onVariants` generated and what the `buildTypes` block really produced
  (signing, debuggable, minified, id suffix) into `build/generated/variantBuildValues/values.properties`. Every `Test`
  task depends on it. `GeneratedBuildValues` reads it.
- `BuildBehaviourBaselineTest` checks the matrix against the Gradle table (read as text by `GradleBuildTypeTable`), the
  recorded values and the xcconfig files, and that the declared build types are exactly the matrix's Android columns.
- `GeneratedBuildValuesPerVariantTest` checks the recorded values for every build type, so a release-only mistake shows
  without a release build; `BuildFlagsPerVariantTest` checks `buildFlags` and `BuildConfig` for the variant the test task
  runs (`debug`).
- `IosBuildVariantKeyTest` pins the iOS failure mode: an unknown or empty key is refused, never defaulted.
- `BuildFlagsSourceGuardTest` scans the sources and fails if anything but the allowed files reads
  `BuildConfig.DEBUG` / `BUILD_TYPE`, the binary's debug flag, the generated constants or the iOS variant key.

**Gotchas.** The table rows must stay one per line in the documented shape, because the tests read them as text.

```bash
./gradlew :app:testDebugUnitTest --tests "com.example.template.buildinfo.*"
```

**Without it.** A project created without it has the classification, but nothing stops a second one from appearing in
code or a build type from drifting from the iOS configurations.

<!-- feature:build-type-guards:end -->

<!-- feature:koin-graph-test:begin -->
<a id="koin-graph-test"></a>
## Dependency graph test

*Optional — `koin-graph-test`.*

**What it is.** `app/src/test/kotlin/com/example/template/KoinGraphTest.kt` starts the whole production graph under
Robolectric, `appModules` with the real `platformModule`, and resolves its entry points. A missing binding, a binding
registered under the wrong type or a cycle fails the build instead of the launch.

**How it works.**

- It uses `TestApplication` (`@Config(application = TestApplication::class)`), a plain `Application`: the real
  `MainApplication` would start the graph with a Keystore and a bundled SQLite driver the JVM does not have.
- Only the database is replaced, by an in-memory Room database, because the bundled-SQLite one cannot run on the JVM.
- `every entry point of the graph resolves` asks for the HTTP client, token storage, `SessionManager`, `Uploader`, the
  push bus, `SystemBarsController`, `UploaderEngine`, analytics and crash reporters, the push token provider and router,
  plus the entry points of each present feature.
- `sign-out reaches the cleaners of every layer` checks that the outbox, analytics and each feature's `SessionCleaner`
  are registered, so a layer cannot forget to clear its data on sign-out.

**How to use it.** When a feature adds an entry point or a `SessionCleaner`, add it to the two tests.

```bash
./gradlew :app:testDebugUnitTest --tests "com.example.template.KoinGraphTest"
```

**Without it.** A project created without it finds a missing binding when the app launches.

<!-- feature:koin-graph-test:end -->

<!-- feature:outbox-contract-test:begin -->
<a id="outbox-contract-test"></a>
## Outbox store contract test

*Optional — `outbox-contract-test`.* Needs `koin-graph-test`.

**What it is.** `app/src/test/kotlin/com/example/template/RoomOutboxStoreContractTest.kt` runs `RoomOutboxStore` against
the uploader library's own contract suite (`UploaderStoreContract`): dedup per type, FIFO order, leases, parking and tag
wipes, on the real `outbox` table of `AppDatabase` (an in-memory Room database under Robolectric).

**How it works.** A fresh in-memory database and store per check (`freshStore`), `UploaderStoreContract(::freshStore)
.verifyAll()`, and an assertion that at least one check ran. It reuses `TestApplication` from the dependency graph test,
which is why it needs it. The test dependency is `kmptoolkit-uploader-testing`.

**Why.** A migration or DAO change that breaks the queue's semantics fails here, not in production as lost or duplicated
uploads.

**Without it.** A project created without it has no check that its outbox table behaves as the uploader expects.

<!-- feature:outbox-contract-test:end -->

<!-- feature:locale-parity-test:begin -->
<a id="locale-parity-test"></a>
## Translation parity test

*Optional — `locale-parity-test`.*

**What it is.** `app/src/test/kotlin/com/example/template/LocaleStringsParityTest.kt` walks the repository for every
`composeResources` directory and, in each module that has `values/strings.xml`, requires every `values-<code>/strings.xml`
to carry exactly the same set of `<string>` and `<plurals>` names.

**Why.** A key missing from one language silently falls back to the default on screen; a key that exists only in a
translation is dead.

**How it fails.** `assertEquals(expected, actual, "<path> differs from values/")` names the language file that differs.
The test also fails if no `composeResources` directory is found. It does not check the Android `res/values-*` files of
`app`.

**How to use it.** Adding a language means adding `values-<code>/strings.xml` in every module with Compose resources and
an entry in `AppLanguage`; this test goes green only when all of them have the same keys.

**Without it.** A project created without it can ship a translation with missing strings.

<!-- feature:locale-parity-test:end -->

<!-- feature:image-loading:begin -->
<a id="image-loading"></a>
## Image loading

*Optional — `image-loading`.*

**What it is.** Coil is the app's image loader. It fetches through its own HTTP client, which carries no `Auth` plugin
and no device headers, so a third-party image host (a CDN, a presigned storage link) never sees the token or the device
headers.

**How it works.**

- `networkModule` registers `single(ImageHttpClient) { httpClientEngine {} }`, a plain client
  (`ImageHttpClient` is an `internal` Koin qualifier in `AppModules.kt`).
- `ImageLoading()` in `App.kt` calls `setSingletonImageLoaderFactory` with an `ImageLoader` that uses
  `KtorNetworkFetcherFactory` over that client and `crossfade(true)`.
- It is a separate client from the one with `Auth`; do not inject the main `HttpClient` into the loader.

**How to use it.** Load images with Coil's Compose API (`AsyncImage`) anywhere in the UI; the singleton loader is
installed by the root.

**Without it.** A project created without it has no image loader dependency and no second HTTP client.

<!-- feature:image-loading:end -->

<!-- feature:splash-screen:begin -->
<a id="splash-screen"></a>
## Splash screen handover

*Optional — `splash-screen`.*

**What it is.** The Android system splash shows the launcher icon on the window background and hands over to the app
theme on the first frame.

**How it works.**

- The manifest sets the application theme to `Theme.App.Splash`
  (`app/src/androidMain/res/values/themes.xml`), a child of `Theme.SplashScreen` from `androidx.core:core-splashscreen`
  with `windowSplashScreenBackground` = `@color/window_background`, `windowSplashScreenAnimatedIcon` =
  `@drawable/ic_launcher_foreground` and `postSplashScreenTheme` = `Theme.App.Main`.
- `MainActivity.onCreate` calls `installSplashScreen()` before `enableEdgeToEdge` and `super.onCreate`.
- `Theme.App.Main` is the window under the Compose tree, with its background matched to the app background so no
  transition flashes the platform default surface. Keep `window_background` in sync with `AppColors.background` of the
  design system palettes.

**Without it.** A project created without it sets `Theme.App.Main` as the application theme and uses the platform's
default launch window.

<!-- feature:splash-screen:end -->
