# Network, session, data

This group covers everything between the app and the backend, and everything the app keeps on the device: the HTTP
client and its rules for tokens, the session and its single sign-out path, the Room database and the outbox queue
that lives in it, and the small shared pieces (dispatchers, logging, analytics seams, settings) that every layer is
written against. Code lives mostly in `core/network`, `core/session`, `core/outbox`, `core/database`, `core/platform`,
`core/coroutines`, `core/logger`, `core/analytics` and `core/settings`.

<a id="http-client"></a>
## HTTP client

*Always included.*

One Ktor client talks to the backend for the whole app. It is built by `buildHttpClient` in
`core/network/src/commonMain/kotlin/com/example/template/core/network/HttpClientFactory.kt`.

How it works:
- The engine is chosen per platform through `expect fun httpClientEngine`: OkHttp on Android
  (`HttpClientEngine.android.kt`), Darwin (`NSURLSession`) on iOS (`HttpClientEngine.ios.kt`).
- JSON goes through `AppJson` (`AppJson.kt`): `ignoreUnknownKeys = true` so a field the server adds does not break an
  installed app, `explicitNulls = false` so an absent optional is not sent as `null`, `encodeDefaults = true`.
- `HttpTimeout`: request 15 s, connect 5 s, socket 15 s.
- `Logging` writes request lines and statuses through the `Http` tag logger in debug builds (`AppConfig.isDebugBuild`)
  and nothing in release. Bodies are never logged (sign-in and refresh answers carry tokens, and a multipart upload
  would be buffered whole), and the `Authorization` header value is sanitized.
- `defaultRequest` sets the base URL from `AppConfig.baseUrl` and `Accept: application/json`.
- `expectSuccess = false`: the client never throws on a 4xx/5xx. Classification happens in `wrap` (see Typed API
  results).
- `configureAppClient` is a separate `internal` function, so a test applies the same configuration to a `MockEngine`.
- A second client, `buildRefreshHttpClient`, has JSON only and deliberately no `Auth` plugin, so a token refresh can
  never recurse into itself.

How to use it: inject `HttpClient` from Koin in a feature's API class and call `wrap { client.get("path") }`. The
default base URL comes from `BackendEnvironment` in `app/src/commonMain/kotlin/com/example/template/devmenu/`:
`https://api.example.com` for release, `https://staging.api.example.com` for debug builds. Change those two values to
your backend.

Limits: the base URL is fixed for the process; see Start-up configuration snapshot.

<a id="typed-results"></a>
## Typed API results

*Always included.*

A call returns a value instead of throwing, so feature code branches on the cause without parsing exceptions.

How it works (`ApiResult.kt`, `ApiError.kt`, `ApiErrorKind.kt` in `core/network`):
- `ApiResult<T>` is sealed: `Success(value)`, `Failure(status, error)` (the server answered 4xx/5xx; `error` is the
  decoded envelope or `null`), `NetworkError(cause, malformedResponse)`.
- `wrap<T> { ... }` runs the call. A 2xx is decoded as `T` (`Unit` skips the body). A non-2xx becomes `Failure`, with the
  body read as `{"error": {"code": "...", "message": "..."}}` (`ApiErrorEnvelope`); a body that is not an envelope (a
  proxy's HTML page, an empty body) gives `error = null`. Any other `Throwable` becomes `NetworkError`.
- `CancellationException` is always rethrown, never wrapped. It is the only thing `wrap` lets through.
- `wrapNullable<T>` is `wrap` for an endpoint that answers a body (200) or nothing (204 gives `Success(null)`).
- A 2xx whose body cannot be decoded sets `malformedResponse = true` (a contract drift: not "no connection", and a retry
  will not fix it). `mapSuccess { }` does the same when the mapping function throws, so no raw parse exception escapes
  the API layer.
- `ApiResult<*>.errorKind()` maps a failure to the user-facing `ApiErrorKind`: `MALFORMED_RESPONSE`, `NO_CONNECTION`,
  `UNAUTHORIZED` (401), `FORBIDDEN` (403), `NOT_FOUND` (404), `SERVER` (5xx), `CLIENT` (other 4xx); `null` for a
  success. The enum itself is in `core/util`.

How to use it: `when (val r = api.load()) { is ApiResult.Success -> ...; is ApiResult.Failure -> ...; is
ApiResult.NetworkError -> ... }`, and show text chosen from `r.errorKind()`. The envelope shape is decoded in one place
(`ApiError.kt`); adjust it there if your backend differs. `ApiError.message` is not localized and is for logs only.

<a id="app-config"></a>
## Start-up configuration snapshot

*Always included.*

`AppConfig` (`core/network/.../AppConfig.kt`) is an immutable data class: `baseUrl` (the backend origin without a
trailing path), `isDebugBuild`, and `isMockEnabled` when the mock backend is present. The platform entry point
(`MainApplication` on Android, `IosAppStartup` on iOS) builds it once with `resolveAppConfig`
(`app/src/commonMain/kotlin/com/example/template/di/AppStartup.kt`) before Koin starts, and Koin builds the HTTP client
and the rest of the graph from it.

Nothing changes it in place. A changed setting takes effect in a new process: the dev menu stores the new values and
restarts the app through `AppRestarter` (`core/platform`).

Gotcha: because the base URL is read once, the origin guard and the client are built once too; there is no runtime
switch of backend.

<a id="token-refresh"></a>
## Bearer token with one refresh

*Always included.*

The access token is attached to every backend request, and an expired one is renewed once without the feature knowing.

How it works (`HttpClientFactory.kt`, `auth/TokenRefreshCoordinator.kt`, `auth/TokenRefreshApi.kt`):
- Ktor's `Auth` plugin with a `bearer` provider. `loadTokens` reads `TokenStorage.session` on every request;
  `cacheTokens = false`, because Ktor's cache would keep the first token for the client's whole life and the next
  user's first requests would carry the previous user's token. The token is sent proactively to the backend origin.
- A 401 from the backend calls `refreshTokens`, which asks `TokenRefreshCoordinator.refresh` and then re-sends the
  request once.
- `TokenRefreshCoordinator` is single-flight: one `Mutex` serializes callers. A second caller finds that storage
  already holds a different access token than the one it saw rejected and reuses it without a round trip.
- Outcomes (`RefreshResult`): `Refreshed` saves the new pair to `TokenStorage`; `Rejected` (HTTP 401 or 403 from the
  refresh call) clears storage and ends the session through `SessionManager.forceLogout()`; `Failed` (no network, 5xx,
  429) keeps the session and the next request tries again, so a backend blip does not sign the user out.
- Rotated tokens are discarded, with a warning, if the session ended or was replaced while the refresh was on the wire.
- `SessionManager` is a `Lazy` in the coordinator, because the manager collects every `SessionCleaner` and some of them
  need the HTTP client.

How to use it: `HttpTokenRefreshApi` posts `{"refreshToken": "..."}` to `{baseUrl}/auth/refresh` and expects
`{"accessToken": "...", "refreshToken": "..."}`. Adapt the path and the two DTOs to your backend; the decision rules
stay.

<a id="backend-origin-guard"></a>
## Backend origin guard

*Always included.*

The bearer token (and the device headers, when present) go only to the backend's own origin, and a 401 from any other
host does not start a refresh. A presigned storage link or a CDN URL the server hands out never sees the token.

How it works (`auth/BackendHost.kt`):
- `BackendHost(baseUrl)` stores host, effective port and security level of the base URL. `matches(url)` compares all
  three. The host is compared case-insensitively.
- The port is compared (`10.0.2.2:8080` and an object store on `10.0.2.2:9000` are different origins), using the
  effective port (`https` = 443). The scheme's security level is compared too, so the token is never offered in clear
  text to an origin configured as TLS-only. `ws`/`wss` map like `http`/`https`.
- Scoping is by origin, never by path.
- Construction fails with `IllegalArgumentException: baseUrl must be an absolute URL with a scheme and host (got: '...')`
  for a relative, blank or host-less value. Ktor's parser would otherwise quietly turn `""` or `backend.example.com`
  into `localhost`, match nothing and strip the token from every request with no error. The check runs on the raw
  string before parsing.
- `BackendHost.isAbsoluteBackendUrl(baseUrl)` lets a caller validate free text without catching the exception; a
  trailing or leading blank is ignored.
- The guard is built in `configureAppClient`, at client construction, so a bad URL fails at start-up.

<a id="session-pinning"></a>
## Requests pinned to their session

*Always included.*

Each request carries the session it was sent under and is never re-sent under another user. Ktor's `Auth` re-send and
the retry plugin do not know that the person who made the request may have signed out; the client is a singleton and
long-lived callers (an uploader, a socket loop) do not die with a screen.

How it works (`auth/SessionBinding.kt`):
- `SessionBinding(userId, sid)` identifies a session. A new sign-in is a new session even for the same person; `sid`
  is compared when both sides have one, otherwise `userId` alone.
- `RequestSessionGuard.installStamp` puts the binding on the request as an attribute in `onRequest`, once per call.
  Ktor copies request attributes into every re-send (retry, `Auth` re-send, redirect hop), so the pin stays the original
  session. It is installed before `Auth`, so the pin is taken before the token is attached.
- `sessionToReauthorize` decides if a 401 may be answered by refreshing: only when the request was sent with a session
  and that session is still the current one.
- `installWireGuard` is the innermost `Send` hook. It calls `mayGoOnWire` and throws `SessionChangedException` (an
  `IOException`, so `ApiResult` reports a `NetworkError`) if the session the request was sent under has ended.
- A request sent with no session may be repeated anonymously, but one that has grown an `Authorization` header since is
  refused. A request without a pin never goes.

Gotcha: the install order in `configureAppClient` matters (stamp, then `Auth`, then the wire guard last); keep it when
editing the client.

<a id="token-storage"></a>
## Secure session storage

*Always included.*

The signed-in session lives in the platform's secure store: Keystore-encrypted SharedPreferences on Android, Keychain
on iOS, through the key-value storage library bound under `SecureStorageQualifier` (`storage/StorageBindings.kt`).

How it works (`storage/TokenStorage.kt`):
- `AuthSession(userId, accessToken, refreshToken, sessionId = null)` is stored as JSON under `auth.session`. Give every
  field you add a default, so a session saved by an older build still decodes.
- `KeyValueTokenStorage` exposes `session: StateFlow<AuthSession?>`, `save`, `clear`.
- `restore()` covers a store that is not readable yet (an iOS Keychain before the first unlock after a reboot, reached
  by a background launch). It re-reads after pauses of 0, 250, 500, 1000 and 2000 ms (`DEFAULT_RESTORE_DELAYS`, about
  four seconds). If the store stays unavailable, the session stays `null` and the entry is kept for the next launch.
  The start screen calls it before reading `session`.
- An undecryptable entry (a Keystore key destroyed by a device-lock change) is removed, and
  `takeDiscardedSession()` returns `true` exactly once, so the launch decision can run the same cleanup as a sign-out
  for state the previous user left behind.
- A failed write erases the stale entry, so a retired refresh token or a previous user's session cannot return on the
  next launch; the process keeps the in-memory session. A failed remove is retried as an overwrite with an empty value
  that reads back as signed out.
- Logs name the error type only, never keys or tokens.
- `save` tells `SessionEpoch` that a session started (see Session manager).

Gotchas: pass the secure store, never the plain one. Changing `AppStorageConfig.name` (`"app"`) abandons everything the
stores hold.

<a id="session"></a>
## Session manager

*Always included.*

Sign-out for every feature runs through `SessionManager.forceLogout()`
(`core/session/src/commonMain/kotlin/com/example/template/core/session/SessionManager.kt`). The sign-out button and the
token-refresh coordinator (after a rejected refresh token) both call it.

How it works:
- Every layer that holds per-account state registers a `SessionCleaner` in its Koin module (`bind SessionCleaner::class`);
  `SessionManager` gets them all with `getAll<SessionCleaner>()`. Examples in the template: `OutboxSessionCleaner`,
  `AnalyticsSessionCleaner`.
- The cleaner contract (`SessionCleaner.kt`): order is not guaranteed; `clean()` must be idempotent; it must not make
  network calls, so logout completes with no network.
- `forceLogout` runs all cleaners concurrently (`supervisorScope` plus `async`). Each is bounded by 5 s
  (`CLEANER_TIMEOUT_MS`) and isolated: a timeout or an exception is logged and never blocks the others or the logout.
- Then the navigation handler runs on the main dispatcher. The app shell registers it with
  `setForceLogoutHandler(owner, handler)` (`App.kt` sends the user to the start screen). `clearForceLogoutHandler(owner)`
  clears it only if that owner still holds it, so a late teardown of an old Activity cannot wipe the new handler.
- The whole body runs in `NonCancellable`, so a caller destroyed mid-logout cannot leave the guard stuck.
- A session ends once: several parties may notice the same dead session. With a `SessionEpoch` (counted by
  `KeyValueTokenStorage.save`), calls after a completed logout are no-ops until a new session starts. A logout that found
  no navigation handler does not count as ended. Without a `SessionEpoch` every call runs, which is harmless because
  cleaners are idempotent.

How to use it: bind a cleaner next to your feature's data, `factory { MyCleaner(...) } bind SessionCleaner::class`, and
call `sessionManager.forceLogout()` from sign-out code.

<a id="room-database"></a>
## Room database

*Always included.*

The app has one Room database, `AppDatabase`
(`app/src/commonMain/kotlin/com/example/template/database/AppDatabase.kt`). It lives in the app module because it lists
every feature's entities; the entities and DAOs stay in their features.

How it works:
- `exportSchema = true`; the KSP argument `room.schemaLocation` in `app/build.gradle.kts` writes the schema JSON per
  version to `app/schemas/`. Commit it, so a migration can be written and tested against the exact previous schema.
- `AppDatabaseMigrations` (`AppDatabaseMigrations.kt`) is the migration list, empty at version 1.
- `core/database/.../RoomDefaults.kt` gives `withAppDefaults(ioDispatcher)`: the bundled SQLite driver (the same SQLite
  version on both platforms) and queries on the injected `AppDispatchers.io`. The file name is `app.db`
  (`APP_DATABASE_FILE_NAME`); changing it abandons the old data.
- Per-platform path: `databaseFilePath(context)` in the app's database directory on Android, `databaseFilePath()` in the
  Documents directory on iOS.
- The Gradle plugin `convention.room` (`build-logic/.../RoomConventionPlugin.kt`) adds Room's compiler to every KSP
  configuration and fails the build with `KSP configurations without the Room compiler: [...]` if one is missing,
  because that only shows at run time on iOS as a missing generated `RoomDatabaseConstructor`.

How to add a table: the entity and DAO in the feature, the entity in `@Database(entities = ...)`, a `version` bump, a
migration in `AppDatabaseMigrations`, and the new schema JSON committed.

Gotcha: the outbox table must stay in this database (see Transactional outbox).

<a id="outbox"></a>
## Transactional outbox

*Always included.*

Work owed to the backend (a report, a favorite, a token revocation) is queued in the app database in the same
transaction as the local write, so the two commit or roll back together. The queue survives process death, waits for the
network, retries with back-off and parks poison items. It is built on the uploader library; `core/outbox` is the app's
adapter.

How it works:
- `OutboxEntity` / `OutboxDao` / `RoomOutboxStore` (`core/outbox/.../data/`) map the library's store port onto the
  `outbox` table. Unique index on (`type`, `unique_key`) deduplicates; FIFO order is `rowid`; `ordering_key` makes a strict
  channel; `attempts` and `next_run_at_epoch_millis` persist the retry state; `tag` is an app-defined bulk-delete key.
  A row whose state no longer decodes is parked instead of crashing the drain.
- `RoomTransactionRunner` runs a block in a Room writer transaction, so the domain write and the enqueue are atomic.
- `OutboxHandler<P>` is the base for a handler: implement `payloadSerializer`, `type`, `execute` and the library's
  retry policy; bind it with `bind UploaderHandler::class`. Payloads are stored with `OutboxJson`: keys are Kotlin
  property names, so renaming a property strands queued rows; add new fields with defaults.
- `createOutboxEngine` builds the engine and registers it in `UploaderEngineRegistry`, where the platform wake finds it
  outside Koin. `AppStartup.start` calls `UploaderEngine.start()`, which drains whatever a previous process left.
- Constraints: `NetworkConstraintProvider` (key `network`) is satisfied while `ConnectivityObserver.isOnline` is true and
  starts optimistic; the queue drains again when the connection returns.
- Wake: Android uses a persisted, network-gated WorkManager job (`outbox.wake`, `OutboxWake.android.kt`); iOS uses a
  `BGProcessingTask` (`OutboxIosWiring`), opportunistic, so the launch drain stays the primary path. The task identifier
  `<bundle id>.uploader.drain` must be listed under `BGTaskSchedulerPermittedIdentifiers` in `iosApp/Info.plist`.
- `OutboxSessionCleaner` deletes rows tagged `OutboxTags.SESSION` (`"session"`) on sign-out and cancels a running
  upload for them. Untagged rows survive, for work owed after sign-out such as revoking a push token.

How to use it: define a payload and an `OutboxHandler`, bind it, and enqueue through the uploader inside
`RoomTransactionRunner.inTransaction { ... }` next to your DAO write. Tag user-owned work with `OutboxTags.SESSION`.

Why base: with the sample feature left out, the outbox table is the only table, and Room refuses a database with no
table.

<a id="connectivity"></a>
## Connectivity observer

*Always included.*

`ConnectivityObserver.isOnline` (`core/platform`) is a `StateFlow<Boolean>` saying whether the device can reach the
network. It starts at `true`, so an offline banner does not flash on cold start and the outbox does not stall on a wrong
`false`; the first platform callback overrides it.

- Android: `AndroidConnectivityObserver` registers a `ConnectivityManager.NetworkCallback` for networks with the
  internet and validated capabilities, tracks the set of such networks, and reports `false` only when the set becomes
  empty. Wi-Fi and cellular handovers need no polling.
- iOS: `IosConnectivityObserver` uses `NWPathMonitor` on a background-QoS queue and reports whether the path status is
  satisfied. `stop()` exists for tests.

The outbox's `NetworkConstraintProvider` reads it. Only the boolean is exposed; there is no connection type.

<a id="coroutines"></a>
## Injected dispatchers and app scope

*Always included.*

Code takes dispatchers and the process-lifetime scope as injected types instead of naming `Dispatchers.*`, so tests can
replace them. Files: `core/coroutines/.../AppDispatchers.kt`, `ApplicationScope.kt`.

- `AppDispatchers` has `io`, `main`, `default`. `DefaultAppDispatchers` maps them to the real dispatchers. Detekt's
  `InjectDispatcher` rule reports direct use. Tests use `TestAppDispatchers` from `core/test-utils`.
- `ApplicationScope` is a `CoroutineScope` of its own type with a `SupervisorJob` on the default dispatcher. It is for
  app-lifetime singletons (the connectivity flag shared with `stateIn`, the outbox engine). Because it is a distinct
  type, a constructor says "process lifetime" in its signature and Koin cannot hand it a screen's scope by mistake.
  Nothing cancels it; screen work belongs on the component's own scope.

<a id="logging"></a>
## Logging

*Always included.*

A tag logger that costs nothing in release and works before the DI graph starts (`core/logger`).

- `TagLogger("Auth")` has `d`, `i`, `w`, `e`, each taking a message lambda that runs only if the level passes the
  threshold. `ConsoleLoggable` is a mixin (`logD`, `logI`, `logW`, `logE`, `logTimedD`) whose tag is the class name.
- `AppLogging` (`AppLogging.kt`) is a process-wide object, not a Koin binding, so logging works during DI setup and in
  a crash at start. The threshold is verbose in debug binaries and `WARN` and above in release
  (`minLevelFor`). Debug is `BuildConfig.DEBUG` on Android and `Platform.isDebugBinary` on iOS.
- Sinks: the platform console (logcat, Xcode console), plus whatever `AppLogging.install(sink)` adds at start-up.
  Events logged before an `install` are not replayed.
- Rule from `TagLogger`: never log e-mails, phone numbers, names, tokens or message bodies; log ids and structure.

<a id="analytics-seams"></a>
## Analytics and crash reporter seams

*Always included.*

Features log events and non-fatal errors through two small interfaces, so no feature names a vendor (`core/analytics`).

- `AnalyticsLogger`: `logEvent(name, params)`, `setUserId`, `setUserProperty`. `NoOpAnalyticsLogger` is the default.
- `CrashReporter`: `recordNonFatal(throwable, message)`, `log(message)` (a breadcrumb), `setUserId`. `NoOpCrashReporter`
  is the default.
- The app binds a vendor implementation when one is configured and the no-op otherwise.
- `AnalyticsSessionCleaner` is a `SessionCleaner` that calls `setUserId(null)` on both, so sign-out detaches the
  analytics and crash reports from the user.

Names and parameters follow the vendor's limits, and personal data never goes into either.

<a id="settings-store"></a>
## Persisted app settings

*Always included.*

The theme mode and the language are stored in the plain key-value store, published as flows and applied to the platform
(`core/settings`).

- `AppSettingsRepository` exposes `themeMode` and `language` as `StateFlow`, with `setThemeMode` and `setLanguage`.
  Values are stored under `settings.theme_mode` and `settings.language` and survive process death. Setting the same value
  again does not publish or write again; `setLanguage` still re-applies to the platform every time, because the
  process-wide default locale may have been moved by the OS.
- Constructing the repository applies the stored language at once through the language holder, before any screen exists,
  so the first frame is in the right language.
- `ThemeMode`: `System`, `Light`, `Dark`; an unknown or missing key reads as `System`.
- `AppLanguage` is the catalog of supported languages: `System`, `English`, `Russian`, `Arabic`, each with a persisted
  `key` (never change an existing one), BCP-47 `code`, a self-name for the picker, `isLtr` and `hasCldrPluralRules`.
  `hasCldrPluralRules` has no default on purpose: a wrong `true` crashes in that language, so whoever adds a language
  must look it up. Adding a language is an entry here plus a `values-<code>/strings.xml` in every module with Compose
  resources.
- `AppLanguage.resolved()` resolves `System` against the supported list: the device language if offered, English
  otherwise. It is resolved on every call, so a device language change needs no restart.

The design system reads this catalog.

<!-- feature:device-headers:begin -->
<a id="device-headers"></a>
## Device and app headers

*Optional — `device-headers`.*

Every backend request carries metadata about the app and the device, and only the backend's own origin receives it.

How it works:
- `DeviceHeadersProvider` (`core/network/.../DeviceHeadersProvider.kt`) has one suspending `headers(): Map<String,
  String?>`. A null or blank value is not sent.
- `installDeviceHeaders(provider, backendBaseUrl)` installs a plugin with a `Send` hook. On each hop (Ktor copies headers
  onto a redirect's follow-up request) it first removes the provider's header names, then puts them back only if that hop
  matches `BackendHost`. A presigned storage link therefore never gets the device id.
- `AppDeviceHeadersProvider` (`app/.../network/`) is the app's implementation: `X-App-Version`, `X-App-Build`,
  `X-App-Variant`, `X-Platform`, `X-Os-Version`, `X-Device-Model`, `X-Device-Id` (the persistent id from the storage
  library's `DeviceIdProvider`, kept in the plain store under `device.id`), `X-Push-Token`, `X-Push-Token-Type`, and
  `Accept-Language` (resolved app language) when app settings are present.
- Platform values come from `core/platform`: `PLATFORM_NAME` (`android` / `ios`), `DEVICE_OS_VERSION`, `DEVICE_MODEL`
  (Android: manufacturer plus model, without repeating the manufacturer; iOS: the machine id such as `iPhone15,2`).
- The refresh client carries the same headers.

How to use it: rename the headers in `AppDeviceHeadersProvider` to your backend's contract. `DeviceHeadersTest` checks the
origin rule.

Without it: requests carry no app or device metadata.

<!-- feature:device-headers:end -->

<!-- feature:mock-backend:begin -->
<a id="mock-backend"></a>
## Mock backend

*Optional — `mock-backend`.* Needs `dev-menu`.

A debug build can answer every request in process, so the app runs end to end with no server.

How it works:
- `AppConfig.isMockEnabled` selects the engine in `buildHttpClient` and `buildRefreshHttpClient`: a Ktor `MockEngine`
  instead of OkHttp or Darwin. The rest of the client (JSON, Auth, session guards) is unchanged.
- `buildMockEngine(responders)` (`core/network/.../mock/MockEngineFactory.kt`) hands each request to the first
  `FeatureMockResponder` whose `matches(request)` is true. An unmatched request answers 404 and is logged as a warning
  by the `MockBackend` tag, so a missing mock is visible.
- `FeatureMockResponder` (`mock/FeatureMockResponder.kt`) is the per-feature slice. Helpers: `respondJson` (a JSON string
  or an encodable value through `AppJson`), `respondEmpty` (204 by default), `respondError(status, code, message)` in the
  backend's error envelope.
- Each feature binds its own responder in Koin: `factory { SampleMockResponder() } bind FeatureMockResponder::class`.
  `SampleMockResponder` (`feature/sample/.../data/remote/`) serves 20 fixed items on GET and accepts anything else.
- The switch is the dev menu: the mock flag is stored there and read by `resolveAppConfig` for debug builds, then the app
  restarts.

How to use it: implement `FeatureMockResponder` for your feature's paths and bind it.

Without it: the client always uses the real engine, and no responders exist.

<!-- feature:mock-backend:end -->

<!-- feature:url-opener:begin -->
<a id="url-opener"></a>
## Open links in the browser

*Optional — `url-opener`.*

`UrlOpener` (`core/platform/.../UrlOpener.kt`) has one method, `openUrl(absoluteUrl)`, and hands the URL to the platform:
the browser or whichever app owns the link (a PDF viewer, the mail app for `mailto:`). Shared code depends on the
interface only.

- Android: `AndroidUrlOpener` starts `Intent.ACTION_VIEW` with `FLAG_ACTIVITY_NEW_TASK`; a failure is caught and logged
  at error level.
- iOS: `IosUrlOpener` parses the string as `NSURL`, and calls `UIApplication.openURL` only if `canOpenURL` is true;
  otherwise it logs a warning and does nothing.

Gotchas: pass an absolute URL. Nothing is returned, so the caller cannot know whether the link opened.

Without it: shared code has no way to open a link.

<!-- feature:url-opener:end -->

<!-- feature:signed-in-constraint:begin -->
<a id="signed-in-constraint"></a>
## Queue work until signed in

*Optional — `signed-in-constraint`.*

An outbox constraint that holds queued work back until a user is signed in and releases it when a session starts. The
uploader library has no session concept; this provider is how it learns about one.

How it works (`core/outbox/.../SignedInConstraintProvider.kt`):
- `SignedInConstraintProvider(tokenStorage, scope)` has the key `signed_in`. Its `satisfied` flow is
  `tokenStorage.session != null`, shared eagerly on the `ApplicationScope`, initialized from the current session.
- A handler lists the key in `constraintKeys` to be gated. The queue drains again on the flip from `false` to `true`.
- Work that owes the backend something after sign-out (revoking a push token) must not use this key, and must not use the
  `session` tag either, which the sign-out cleaner deletes.

`SignedInConstraintProviderTest` covers it.

Without it: queued work is not gated on sign-in, and no handler can wait for a session.

<!-- feature:signed-in-constraint:end -->

<!-- feature:request-retry:begin -->
<a id="request-retry"></a>
## Retry on network failure

*Optional — `request-retry`.*

The HTTP client repeats a request that failed in transport, with exponential back-off and a cap, while its session is
still current.

How it works (`HttpClientFactory.kt`):
- Ktor's `HttpRequestRetry` is installed with `retryTransportFailures`: `maxRetries = NETWORK_MAX_RETRIES` (3, so a
  request is attempted up to 4 times) and `exponentialDelay()`.
- The exception rule retries only an `IOException` (the request never reached the server or no answer came back), on both
  platforms. Cancellation is not an `IOException` and is never retried.
- With the session guard, a retry is made only while `RequestSessionGuard.mayGoOnWire` says the session the request was
  sent under is still current. The wire guard checks again after the back-off pause, when the user may have signed out.
- `SessionChangedException` is an `IOException`, but the retry check refuses it.

Gotcha: Ktor's retry configuration starts with a response rule that also retries 5xx answers, and only the exception rule
is replaced here, so a 5xx is retried too, with the same budget. A non-idempotent call (a POST) can therefore be repeated;
make such calls idempotent on the server, for example with the outbox item id as an idempotency key.

`NetworkRetryTest` covers it.

Without it: a transport failure is returned at once as `ApiResult.NetworkError`.

<!-- feature:request-retry:end -->

<!-- feature:crash-log-bridge:begin -->
<a id="crash-log-bridge"></a>
## Errors in the log reach the crash reporter

*Optional — `crash-log-bridge`.*

Every error logged through the logger becomes a non-fatal crash report, and every warning a breadcrumb, so features never
call the crash reporter themselves.

How it works:
- `CrashReporterLogSink(reporter)` (`core/analytics/.../CrashReporterLogSink.kt`) is a log sink. `ERROR` calls
  `recordNonFatal(throwable, "[tag] message")`; `WARN` calls `log("[tag] message")`; lower levels are ignored.
- The tag goes into the message, not the other way round: reports are grouped by the throwable's stack, and the tag says
  where it was logged from.
- `AppStartup.start` installs it once with `AppLogging.install(...)`, after Koin is up.
- Because of the release threshold (`WARN` and up), breadcrumbs and non-fatals are what a release build sends.

`CrashReporterLogSinkTest` covers it.

Without it: errors reach only the console, and a project must call the crash reporter itself.

<!-- feature:crash-log-bridge:end -->

<!-- feature:crash-capture:begin -->
<a id="crash-capture"></a>
## Crash written to a file

*Optional — `crash-capture`.*

An uncaught exception is saved to a file before the process dies and logged as an error at the next start, on both
platforms. It covers crashes the vendor SDK cannot see, such as one during DI setup.

How it works (`core/logger/.../crash/`):
- `installCrashHandler()` is an `expect` function: `Thread.setDefaultUncaughtExceptionHandler` on Android (it then calls
  the previous handler, so the system crash dialog still appears), `setUnhandledExceptionHook` on iOS.
- The hook calls `handleUncaughtCrash`, which writes one `CrashLogRecord` (tag `CRASH`, message, stack trace, level,
  timestamp) through `CrashFileWriter.instance`. Writing is synchronous with no coroutines or Koin, and errors while
  writing are swallowed.
- Android writes JSON lines to `crash_log.jsonl` in `filesDir` (`AndroidCrashFileWriter`); iOS writes the same file name in
  the Documents directory (`IosCrashFileWriter`).
- `logPreviousCrashIfAny()` reads and deletes the file, then logs each record at ERROR with the `Crash` tag. With the
  crash log bridge present, it reaches the crash reporter as a non-fatal. `AppStartup.start` calls it.

Setup order, in `MainApplication.onCreate` and `IosAppStartup`: set `CrashFileWriter.instance`, call
`installCrashHandler()`, and only then start Koin.

Without it: a crash that the vendor SDK does not record leaves no trace.

<!-- feature:crash-capture:end -->
