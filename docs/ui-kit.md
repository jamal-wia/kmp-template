# UI kit

The UI kit is the shared look and the shared small pieces of every screen. Most of it lives in the `core/designsystem`
module (tokens, theme, components, localised strings and icons); the context-free helpers live in `core/util`. A screen
reads its colours, type and spacing from `AppTheme`, builds itself from the `App*` components, and shows errors and
loading through the shared states, so all screens look and behave alike and a rebrand touches one palette file.

<a id="design-theme"></a>
## Design tokens and theme

*Always included.*

Colours, type, shapes, spacing and sizes are named tokens. A screen never writes a hex colour or a raw `dp` gap; it asks
for a role, and a rebrand changes values in one place.

How it works:
- Token classes live in `core/designsystem/src/commonMain/kotlin/com/example/template/core/designsystem/token/`:
  `AppColors` (named by role, never by hue: `textSecondary`, `outline`, `success`, `warning`, `skeleton`...),
  `AppTypography` (the Material scale plus `headlineMediumSemiBold`, `titleMediumSemiBold`, `titleLargeSemiBold`),
  `AppShapes`, `AppSpacing` (`xxs` 2 dp to `huge` 64 dp, `md` = 16 dp is the base padding) and `AppSizes` (icons, avatar,
  `minTouchTarget` 48 dp, `control` 52 dp, `formMaxWidth` 480 dp).
- The palette is in `theme/Palettes.kt`: `lightColors()` and `darkColors()`. `theme/AppThemeConfig.kt` bundles all tokens
  for one mode (`lightThemeConfig()`, `darkThemeConfig()`).
- `AppTheme(darkTheme) { ... }` provides the tokens through composition locals and also mirrors them into
  `MaterialTheme` (`toColorScheme`, `toMaterial`), so a stock Material 3 `Switch`, `ModalBottomSheet` or `DatePicker`
  follows the palette without wrapping. Every `surfaceContainer*` role is set explicitly, because Material's own defaults
  are lavender-tinted greys that leak into sheets, menus and cards. `LocalContentColor` defaults to `onBackground`, so a
  bare `Text` is not black on a dark background.
- The app root (`app/src/commonMain/kotlin/com/example/template/App.kt`) wraps the whole UI in `AppTheme`. The caller
  decides `darkTheme`; the theme does not read settings itself.

How to use it:
```kotlin
Text(
    text = title,
    style = AppTheme.typography.titleMedium,
    color = AppTheme.colors.textSecondary,
    modifier = Modifier.padding(AppTheme.spacing.md),
)
```
To rebrand, edit `Palettes.kt` (the brand colours are two private values at the top). To change a spacing, shape or size,
edit the matching `default*()` function.

Limits and gotchas:
- Each token local throws `AppColors not provided. Wrap your UI in AppTheme {}` (and the same for the others) when read
  outside `AppTheme`.
- Read the tokens with `AppTheme.colors` and friends, which are `@ReadOnlyComposable`; do not cache them across themes.

<a id="preview-theme"></a>
## Preview theme

*Always included.*

`AppPreviewTheme(darkTheme)` is the theme for `@Preview` functions and UI tests. It wraps `AppTheme` and a `Surface` in
the background colour, and starts no Koin and reads no settings, so a preview renders on its own.

How it works:
- `core/designsystem/src/commonMain/kotlin/com/example/template/core/designsystem/theme/AppPreviewTheme.kt`.
- Preview the stateless `*Content` composable of a screen, never the component-driven screen itself, which needs Koin.
- `core/designsystem/build.gradle.kts` adds `compose.uiTooling` as a `debugImplementation` dependency and
  `compose.uiToolingPreview` to common code, so debug builds carry the tooling that renders previews.
- The sample and settings screens have previews, and their UI tests, written against it (for example
  `feature/sample/src/test/kotlin/com/example/template/feature/sample/SampleListContentTest.kt`).

How to use it:
```kotlin
@Preview
@Composable
private fun ProfilePreview() {
    AppPreviewTheme { ProfileContent(state = previewState, onAction = {}) }
}
```

<a id="shared-resources"></a>
## Shared strings and icons

*Always included.*

The design system publishes localised strings and icons for every UI module, so "Retry", "Loading" and the error texts
are written and translated once.

How it works:
- Strings are in `core/designsystem/src/commonMain/composeResources/values/strings.xml` (English), with translations in
  `values-ru` (Russian) and `values-ar` (Arabic). Keys: `common_retry`, `common_ok`, `common_cancel`, `common_back`,
  `common_loading`, `common_empty`, and the `error_*` messages (`error_no_connection`, `error_malformed_response`,
  `error_unauthorized`, `error_forbidden`, `error_not_found`, `error_client`, `error_server`). Some optional components
  add their own keys to the same file.
- Icons are drawables in `composeResources/drawable/` (`ic_arrow_back.xml`, `ic_settings.xml`).
- `build.gradle.kts` sets `publicResClass = true` and `packageOfResClass = "com.example.template.core.designsystem.resources"`,
  so other modules import `Res` from that package.

How to use it:
```kotlin
import com.example.template.core.designsystem.resources.Res
import com.example.template.core.designsystem.resources.common_retry
import org.jetbrains.compose.resources.stringResource

Text(stringResource(Res.string.common_retry))
```
Add a string to all three language files together; a key missing from a language falls back to the default file.

<a id="app-buttons"></a>
## Buttons with a loading state

*Always included.*

A button that starts a request must not start it twice on a double tap. `AppPrimaryButton` solves that and gives the
app one button look.

How it works (`component/button/AppButtons.kt`):
- `AppPrimaryButton(text, onClick, enabled, isLoading)`: while `isLoading` is true the label is replaced by a spinner and
  the button is disabled, so clicks are ignored.
- `AppSecondaryButton`: outlined, same size, same `isLoading` handling.
- `AppTextButton`: no container, a low-emphasis action; no loading state.
- Heights are minimums (`AppTheme.sizes.control`, `minTouchTarget`), so a long label at a large font scale wraps
  instead of clipping. Labels are centred.

How to use it:
```kotlin
AppPrimaryButton(text = stringResource(Res.string.save), onClick = onSave, isLoading = state.isSaving)
```

<a id="app-text-field"></a>
## Text field

*Always included.*

`AppTextField` is a labelled outlined field. The caller owns the value: the field holds no state of its own.

How it works (`component/textfield/AppTextField.kt`):
- Parameters: `value`, `onValueChange`, `label`, `error`, `enabled`, `singleLine` (true by default), `keyboardOptions`,
  `keyboardActions`, `visualTransformation`, `trailingContent`.
- A non-null `error` is shown under the field and turns the field red; `null` means valid.
- It always fills the available width and uses the `medium` shape.

How to use it:
```kotlin
AppTextField(value = url, onValueChange = onUrlChange, label = "Backend address", error = urlError)
```

<a id="app-top-bar"></a>
## Top bar

*Always included.*

`AppTopBar(title, onBack, actions)` is the header of a screen.

How it works (`component/topbar/AppTopBar.kt`):
- A centred, single-line title that ends with an ellipsis if too long.
- A back arrow appears only when `onBack` is given. The arrow is mirrored in right-to-left layouts so it always points
  the reading direction's way back, and carries the localised `common_back` description.
- The back button is tagged `TestTags.Common.BACK_BUTTON` (from `core/testing`), so UI tests find it on every screen.
- `actions` is a `RowScope` slot at the end of the bar.

How to use it:
```kotlin
AppTopBar(title = stringResource(Res.string.settings_title), onBack = component::onBack)
```

<a id="screen-states"></a>
## Loading, error and empty states

*Always included.*

Every screen shows loading, failure and emptiness the same way, localised and tagged for tests
(`component/state/ScreenStates.kt`).

- `AppLoadingState()`: a whole-screen spinner with the localised `common_loading` content description, tagged
  `TestTags.Common.LOADING`.
- `AppErrorState(message, onRetry)`: a whole-screen message with a Retry button, for a screen that has nothing else to
  show. Tags: `ERROR_STATE` and `RETRY_BUTTON`.
- `AppEmptyState(message)`: the message defaults to `common_empty` ("Nothing here yet"); tag `EMPTY_STATE`.
- `AppInlineErrorFooter(message, onRetry)`: one red line with a Retry text button at the bottom of a list that already
  shows content (a failed refresh or next page); the content stays.

How to use it:
```kotlin
when (state) {
    is Loading -> AppLoadingState()
    is Error -> AppErrorState(message = state.message.asString(), onRetry = onRetry)
    is Empty -> AppEmptyState()
    is Content -> List(state.items)
}
```

<a id="api-error-text"></a>
## Localised API error text

*Always included.*

`ApiErrorKind.toUiText()` (`core/designsystem/.../util/ApiErrorText.kt`) maps what a failed call means to the user onto
one shared localised message, returned as a `UiText.Resource`.

How it works:
- `ApiErrorKind` (`core/util/.../ApiErrorKind.kt`) has `NO_CONNECTION`, `MALFORMED_RESPONSE`, `UNAUTHORIZED` (401),
  `FORBIDDEN` (403), `NOT_FOUND` (404), `CLIENT` (other 4xx) and `SERVER` (5xx). Each maps to the `error_*` string of the
  same name.
- A screen that needs a code-specific message reads `ApiResult.Failure.error` first and falls back to this mapping.

How to use it:
```kotlin
val message: UiText = failure.kind.toUiText()
```
The `when` is exhaustive, so a new `ApiErrorKind` does not compile until it has a text.

<a id="ui-text"></a>
## Context-free UI text

*Always included.*

A view model must not hold a `Context` or call `stringResource`. `UiText` (`core/util/.../UiText.kt`) is a small sealed
type that carries "which message" and is turned into a string at the last moment.

How it works:
- `UiText.Resource(resource)`: a string resource.
- `UiText.Raw(value)`: text that is already a string (for example a server message).
- `UiText.Formatted(resource, args)`: a sentence with values in it. The translation owns the wording and where the value
  sits, because word order differs between languages.
- `UiText.asString()` is `@Composable`; `suspend fun UiText.resolveString()` works outside composition, for
  notifications and workers.

How to use it:
```kotlin
// view model
state = state.copy(error = UiText.Resource(Res.string.error_server))
// composable
Text(state.error.asString())
```

<a id="immutable-collections"></a>
## Immutable collections

*Always included.*

Compose treats a plain `List` as unstable and may recompose a composable that takes one even when nothing changed.
`ImmutableList`, `ImmutableMap` and `ImmutableSet` (`core/util/.../ImmutableCollections.kt`) are `@Immutable` value
classes that wrap a read-only collection and delegate to it, so they cost no extra allocation and Compose can skip.

How it works:
- Builders: `immutableListOf`, `immutableMapOf`, `immutableSetOf`; empty constants `EmptyImmutableList` and friends;
  converters `toImmutable()` and `orEmptyImmutable()`.
- Copy-on-write helpers return a new collection: lists have `add`, `addAll`, `remove`, `removeAt`, `set`, `move`; maps
  have `put`, `remove`; sets have `add`, `remove`.

How to use it:
```kotlin
data class SampleListState(val items: ImmutableList<Item> = EmptyImmutableList)
state = state.copy(items = state.items.add(newItem))
```

Limits: the wrapper does not copy the source, so do not mutate a mutable list after wrapping it.

<a id="app-version"></a>
## App version value

*Always included.*

`AppVersion(name, code)` (`core/util/.../AppVersion.kt`) is the installed app's version as one injectable value.

How it works:
- The build generates `APP_VERSION_NAME` and `APP_VERSION_CODE` constants from `gradle/libs.versions.toml`
  (`app-versionName`, `app-versionCode`; see `app/build.gradle.kts`).
- The DI graph (`app/src/commonMain/kotlin/com/example/template/di/AppModules.kt`) binds
  `factory { AppVersion(name = APP_VERSION_NAME, code = APP_VERSION_CODE) }`.
- The network layer reads it for the device headers (`AppDeviceHeadersProvider`) and the settings screen shows it.

How to use it: inject `AppVersion` where it is needed; change the version only in `libs.versions.toml`.

<a id="no-detekt"></a>
## The @NoDetekt exemption

*Always included.*

`@NoDetekt` (`core/util/.../NoDetekt.kt`) marks a class, function, property or file as a reviewed exception to detekt.

How it works:
- The annotation has source retention. `detekt.yml` lists `'NoDetekt'` under `ignoreAnnotated` of the rules it
  configures. detekt honours `ignoreAnnotated` per rule only, so a rule that does not list it still reports.
- `detekt-rules/src/test/kotlin/com/example/template/detekt/ProjectRuleSetProviderTest.kt` checks that each project
  rule is `active: true` and honours `@NoDetekt`; a rule that does not fails with
  `<rule> does not honour @NoDetekt`.

How to use it:
```kotlin
@NoDetekt
fun reviewedException() { /* ... */ }
```
Use it for an exception somebody reviewed, never to silence a finding nobody looked at. When you add a rule to
`detekt.yml`, add `'NoDetekt'` to its `ignoreAnnotated` too.

<!-- feature:contrast-test:begin -->
<a id="contrast-test"></a>
## Palette contrast test

*Optional — `contrast-test`.*

A rebrand that makes text hard to read should fail the build, not an accessibility audit. `ContrastTest`
(`core/designsystem/src/commonTest/kotlin/com/example/template/core/designsystem/ContrastTest.kt`) computes WCAG 2.1
contrast for the light and the dark palette.

How it works:
- Text pairs must reach 4.5:1 (criterion 1.4.3): `onPrimary/primary`, `onPrimaryContainer/primaryContainer`,
  `onBackground/background`, `onSurface/surface`, `onSurfaceVariant/surfaceVariant`, `textPrimary/background`,
  `textSecondary/background`, `textSecondary/surface`, `onError/error`, `onErrorContainer/errorContainer`,
  `onSuccess/success`, `onWarning/warning`, `error/surface`.
- `outline` against `surface` must reach 3:1 (criterion 1.4.11).
- A failure reads like `light textSecondary/surface is 4.1:1, text needs 4.5:1`.

How to use it: run the tests of `core/designsystem` after editing `theme/Palettes.kt`. To check a new pair, add it to
`textPairs`.

Without it: a palette edit can drop below accessible contrast unnoticed.

<!-- feature:contrast-test:end -->

<!-- feature:font-scale:begin -->
<a id="font-scale"></a>
## Font scale

*Optional — `font-scale`.*

Lets the app offer its own text-size setting on top of the system one, and keeps fixed-size graphics correct at any size.

How it works:
- `AppTheme(darkTheme, fontScale = 1f)` multiplies the system font scale by `fontScale` through `LocalDensity`; 1 means
  off. The app root calls `AppTheme(darkTheme = isDark)` and does not pass a value, so wire your setting in there.
- `core/designsystem/.../component/text/FontScaledSize.kt` has two helpers:
  - `Dp.scaledLikeText(density)` reads a dp size as if it were sp, with the same scaling the system applies to text
    (including Android 14's non-linear scaling). Use it for a box that exists to hold text, such as a badge, so the box
    grows with its text instead of cutting it.
  - `TextStyle.withoutFontScale(density)` holds a style's size, line height and letter spacing at their default-scale
    values. Use it only for text inside a graphic of fixed size, such as the initials of an avatar; reading text must keep
    following the font size.

How to use it:
```kotlin
Text("AL", style = AppTheme.typography.titleMedium.withoutFontScale(LocalDensity.current))
Box(Modifier.size(24.dp.scaledLikeText(LocalDensity.current)))
```

Without it: `AppTheme` has no `fontScale` parameter and the two helpers are gone.

<!-- feature:font-scale:end -->

<!-- feature:user-avatar:begin -->
<a id="user-avatar"></a>
## User avatar

*Optional — `user-avatar`.* Needs `font-scale`.

`UserAvatar(name, imageUrl, size)` is a round avatar (`component/avatar/UserAvatar.kt`).

How it works:
- The initials are always drawn first, on a `primaryContainer` circle; the photo at `imageUrl` is drawn over them by
  Coil's `AsyncImage` when it loads. So while loading, offline or with no photo the user sees the initials, never an
  empty circle.
- `initialsOf(name)`: the first letter of the first two words, upper-cased; an empty or blank name gives `?`. Example:
  "Ada Lovelace" gives "AL". `InitialsTest.kt` covers it.
- The initials use `withoutFontScale`, because the circle does not grow with the font size.
- Default size is `AppTheme.sizes.avatar` (40 dp). Images load through the app's Coil singleton, which the app root
  configures; the module depends on `coil.compose`.

How to use it:
```kotlin
UserAvatar(name = user.name, imageUrl = user.photoUrl)
```

Without it: no avatar component and no Coil dependency in the design system.

<!-- feature:user-avatar:end -->

<!-- feature:count-badge:begin -->
<a id="count-badge"></a>
## Count badge

*Optional — `count-badge`.*

`AppCountBadge(count)` (`component/badge/AppCountBadge.kt`) is an unread counter built on Material's `Badge` in the error
colours.

- Nothing is drawn for a count of 0 or less.
- Above 99 it reads `99+`.
- The badge grows with its text.

How to use it:
```kotlin
BadgedBox(badge = { AppCountBadge(count = unread) }) { Icon(...) }
```

Without it: you write your own counter and its clamping.

<!-- feature:count-badge:end -->

<!-- feature:offline-banner:begin -->
<a id="offline-banner"></a>
## Offline banner

*Optional — `offline-banner`.*

`OfflineBanner(isOnline)` (`component/banner/OfflineBanner.kt`) is a full-width strip in the warning colours that slides
in while the device is offline and slides out when it is back.

How it works:
- It wraps its text in `AnimatedVisibility(visible = !isOnline)`.
- The text is the localised `offline_banner` string ("You are offline"); the strip is tagged
  `TestTags.Common.OFFLINE_BANNER`.
- Feed it `ConnectivityObserver.isOnline` (`core/platform`, with Android and iOS implementations).

How to use it:
```kotlin
val isOnline: Boolean by connectivity.isOnline.collectAsState()
Column { OfflineBanner(isOnline); Content() }
```

Without it: the app does not tell the user that it is offline.

<!-- feature:offline-banner:end -->

<!-- feature:app-dialogs:begin -->
<a id="app-dialogs"></a>
## Confirm and message dialogs

*Optional — `app-dialogs`.*

Questions and outcomes get one look and shared test tags (`component/dialog/AppDialogs.kt`).

- `AppConfirmDialog(message, confirmText, dismissText, onConfirm, onDismiss, title, confirmColor)`: a yes/no question
  before an action. Pass `confirmColor = AppTheme.colors.error` to mark a destructive action; the default is `primary`.
  The tags default to `TestTags.Common.CONFIRM_DIALOG_CONFIRM` and `CONFIRM_DIALOG_DISMISS`; a screen with two dialogs
  passes its own `confirmTestTag` and `dismissTestTag`.
- `AppMessageDialog(message, buttonText, onDismiss, title)`: one acknowledgement button, for an outcome the user must
  see before going on.
- Texts are passed in, so the caller supplies localised strings (for example `common_ok`, `common_cancel`).

How to use it:
```kotlin
AppConfirmDialog(
    message = stringResource(Res.string.sign_out_question),
    confirmText = stringResource(Res.string.sign_out),
    dismissText = stringResource(Res.string.common_cancel),
    onConfirm = onSignOut, onDismiss = onCancel,
    confirmColor = AppTheme.colors.error,
)
```

Without it: each screen builds its own `AlertDialog`.

<!-- feature:app-dialogs:end -->

<!-- feature:bottom-sheet:begin -->
<a id="bottom-sheet"></a>
## Bottom sheet

*Optional — `bottom-sheet`.*

`AppBottomSheet(onDismissRequest, sheetState, content)` (`component/sheet/AppBottomSheet.kt`) is a Material modal bottom
sheet in the app's surface colours.

- The default `sheetState` is `rememberModalBottomSheetState(skipPartiallyExpanded = true)`: the sheet opens fully
  expanded, because a half-open sheet on a short screen hides the action the user opened it for.
- A spacer with `navigationBarsPadding()` is added after the content, because the sheet draws behind the navigation
  bar and its last row must not.
- It uses `ExperimentalMaterial3Api`; the opt-in is inside the component.

How to use it:
```kotlin
if (showSheet) AppBottomSheet(onDismissRequest = { showSheet = false }) { SheetRows() }
```

Without it: you use `ModalBottomSheet` directly and handle the half-open state and the navigation bar yourself.

<!-- feature:bottom-sheet:end -->

<!-- feature:otp-field:begin -->
<a id="otp-field"></a>
## One-time code field

*Optional — `otp-field`.*

`AppOtpField(value, onValueChange, length = 6, isError)` (`component/otp/AppOtpField.kt`) shows a code as one cell per
digit.

How it works:
- One hidden `BasicTextField` sits underneath and the cells are drawn in its `decorationBox`, so paste, the keyboard's SMS
  suggestion and backspace all work.
- The keyboard is `NumberPassword`. Input is filtered to digits and cut to `length`, so the value never grows past it.
- The cell for the next digit has a `primary` border, the others `outline`; with `isError` every cell is outlined in
  `error`. A cell is 44 dp wide and `AppTheme.sizes.control` high.

How to use it:
```kotlin
AppOtpField(value = code, onValueChange = onCodeChange, isError = state.codeRejected)
```

Limits: the cell width is fixed at 44 dp; the length is a parameter, not a constant of the layout.

Without it: you build your own code entry.

<!-- feature:otp-field:end -->

<!-- feature:password-field:begin -->
<a id="password-field"></a>
## Password field

*Optional — `password-field`.*

`AppPasswordField` (`component/textfield/AppPasswordField.kt`) is an `AppTextField` for a password.

- The text is hidden with `PasswordVisualTransformation` and the keyboard type is `Password`.
- A trailing Show/Hide text button toggles visibility. The toggle is kept with `rememberSaveable`, so it survives
  rotation. The labels are the localised `password_show` and `password_hide` strings.
- Parameters: `value`, `onValueChange`, `label`, `error`, `enabled`, `keyboardActions`.

How to use it:
```kotlin
AppPasswordField(value = password, onValueChange = onPasswordChange, label = "Password", error = passwordError)
```

Without it: no password field and no `password_show` / `password_hide` strings.

<!-- feature:password-field:end -->

<!-- feature:skeleton-placeholder:begin -->
<a id="skeleton-placeholder"></a>
## Skeleton placeholder

*Optional — `skeleton-placeholder`.*

`AppSkeleton(modifier, shape)` (`component/skeleton/AppSkeleton.kt`) is a pulsing block in the shape of content that is
still loading.

How it works:
- The alpha animates between 1 and 0.4 over 900 ms, in a reversing infinite transition, on the `skeleton` colour.
- The alpha is read inside `graphicsLayer { }`, in the draw phase, so the pulse never recomposes.
- Size it like the real content so nothing jumps when it arrives. The default shape is `AppTheme.shapes.small`.

How to use it:
```kotlin
AppSkeleton(Modifier.fillMaxWidth().height(20.dp))
```

Without it: loading screens use only the spinner state.

<!-- feature:skeleton-placeholder:end -->

<!-- feature:form-container:begin -->
<a id="form-container"></a>
## Form screen container

*Optional — `form-container`.*

`FormScreenContainer { ... }` (`component/layout/FormScreenContainer.kt`) is the frame of a form screen.

How it works:
- The content is a `Column` that scrolls vertically, with `md` padding and `md` spacing between children.
- The whole area has `imePadding()`, so the form stays above the keyboard.
- The column is capped at `AppTheme.sizes.formMaxWidth` (480 dp) and centred at the top, so a form stays readable on a
  tablet or in landscape.
- A tap on an empty spot clears focus and closes the keyboard. The same behaviour is public as the modifier
  `Modifier.dismissKeyboardOnTap()`.

How to use it:
```kotlin
FormScreenContainer {
    AppTextField(value = email, onValueChange = onEmail, label = "Email")
    AppPrimaryButton(text = "Continue", onClick = onContinue)
}
```

Without it: each form screen handles scrolling, the keyboard and tablet width itself.

<!-- feature:form-container:end -->

<!-- feature:transient-messages:begin -->
<a id="transient-messages"></a>
## One-off message bus

*Optional — `transient-messages`.*

A message such as "Saved" is an event, not state: shown once, and not shown again after a rotation. The bus in
`component/message/TransientMessageBus.kt` carries these.

How it works:
- `TransientMessageBus` wraps a `MutableSharedFlow<UiText>` with an extra buffer of 8 that drops the oldest message on
  overflow. `post(message)` never suspends; `flow` is the read side. A shared flow keeps no replay, so a new collector
  sees only later messages.
- `ObserveTransientMessages(bus, snackbarHostState)` collects the bus in a `LaunchedEffect` and shows each message with
  `showSnackbar`, one after another.
- Messages are `UiText`, so a component posts them without a `Context`.

How to use it:
```kotlin
// component
val messages = TransientMessageBus()
messages.post(UiText.Resource(Res.string.saved))
// screen
val snackbar = remember { SnackbarHostState() }
ObserveTransientMessages(component.messages, snackbar)
```

Limits: a message posted while nothing collects the bus is lost, and a burst of more than 8 drops the oldest.

Without it: one-off messages are modelled as state in each screen.

<!-- feature:transient-messages:end -->

<!-- feature:plural-fallback:begin -->
<a id="plural-fallback"></a>
## Plural strings for any language

*Optional — `plural-fallback`.*

Compose Resources' `pluralStringResource` throws `NoSuchElementException` for a language that CLDR has no plural rules
for (Tajik, for one), out of the composable on Android and out of a coroutine on iOS. `appPluralStringResource` avoids
that crash.

How it works:
- `core/util/.../AppPluralStringResource.kt` holds `pluralOrSingleFormStringResource`, the only place that calls
  `pluralStringResource`. It asks `hasPluralRulesFor(Locale.current.language)`; with rules it uses the plural, without
  them it renders the `singleForm` string. It reads the language the same way Compose Resources does, so the guard cannot
  disagree with the lookup.
- `core/designsystem/.../util/AppPluralStringResource.kt` wraps it as `appPluralStringResource(plural, singleForm,
  quantity, vararg formatArgs)`, answering the question with `AppLanguage.hasPluralRulesFor` from `core/settings`.

How to use it:
```kotlin
Text(appPluralStringResource(Res.plurals.items_count, Res.string.items_count_single, quantity = n, n))
```
Every plural resource therefore needs a single-form string that covers every quantity. Use this function and never call
`pluralStringResource` directly.

Without it: a language without plural rules can crash the app on a plural string.

<!-- feature:plural-fallback:end -->

<!-- feature:email-validator:begin -->
<a id="email-validator"></a>
## Email validator

*Optional — `email-validator`.*

`EmailValidator.validate(email: String?): Boolean` (`core/util/.../EmailValidator.kt`) checks an address structurally,
with no regular expression, so it behaves the same on every platform.

Rules: not null or blank (the value is trimmed); exactly one `@`, not first; the local part contains only letters,
digits or `._%+-`; the domain is not empty, contains a dot, does not start or end with a dot, and contains only letters,
digits, `.` or `-`; `..` is not allowed anywhere.

How to use it:
```kotlin
val valid: Boolean = EmailValidator.validate(input)
```
Limits: it is a structural check; it does not know whether the mailbox exists, and `user@localhost` is rejected.
`EmailValidatorTest.kt` covers the rules.

Without it: you write your own email check.

<!-- feature:email-validator:end -->

<!-- feature:password-validator:begin -->
<a id="password-validator"></a>
## Password validator

*Optional — `password-validator`.*

`PasswordValidator.validate(password: String?): PasswordValidationError?` (`core/util/.../PasswordValidator.kt`) returns
the first unmet rule, or `null` when the password is valid, so the UI can say exactly what is missing.

Rules, checked in this order: at least `PasswordValidator.MIN_LENGTH` (8) characters (`TOO_SHORT`), one uppercase letter
(`MISSING_UPPERCASE`), one digit (`MISSING_DIGIT`). It uses character checks, not a regular expression.

How to use it:
```kotlin
val error: PasswordValidationError? = PasswordValidator.validate(password)
```
The validator does not decide when it applies. The comments say the rules are meant for builds without developer tooling,
so the caller decides whether to invoke it. `PasswordValidatorTest.kt` covers it.

Without it: you write your own password rules.

<!-- feature:password-validator:end -->

<!-- feature:name-validator:begin -->
<a id="name-validator"></a>
## Name validator

*Optional — `name-validator`.*

`NameValidator.hasInvalidChars(name: String): Boolean` (`core/util/.../NameValidator.kt`) is true when a name contains a
character that is not allowed.

Allowed: any Unicode letter (`Char.isLetter`, so Latin, Cyrillic, Arabic and others), space, hyphen and apostrophe.
Digits and symbols are not allowed. It has no regular expression, so it works on every platform, and it is cheap enough
to run on every keystroke.

How to use it:
```kotlin
val invalid: Boolean = NameValidator.hasInvalidChars(firstName)
```

Limits: it does not reject an empty name; check that separately.

Without it: you write your own name check.

<!-- feature:name-validator:end -->

<!-- feature:duration-format:begin -->
<a id="duration-format"></a>
## Duration formatting

*Optional — `duration-format`.*

`formatSecondsToMinutesSeconds(seconds: Long): String` (`core/util/.../DurationFormat.kt`) turns seconds into `mm:ss`.
Examples: 0 gives `00:00`, 65 gives `01:05`, 300 gives `05:00`.

Limits: minutes are not capped at 59, so 3600 seconds gives `60:00`; there is no hours part.

Without it: you format durations yourself.

<!-- feature:duration-format:end -->

<!-- feature:current-time-millis:begin -->
<a id="current-time-millis"></a>
## Current time in milliseconds

*Optional — `current-time-millis`.*

`currentTimeMillis(): Long` (`core/util/.../CurrentTimeMillis.kt`) returns the milliseconds since the Unix epoch from
`kotlin.time.Clock.System`, so the same call works in common code on Android and iOS with no `expect`/`actual`.

How to use it:
```kotlin
val now: Long = currentTimeMillis()
```
Limits: it reads the system clock directly, so it is not controllable in tests; pass the value in where a test needs a
fixed time.

Without it: common code has no ready clock helper.

<!-- feature:current-time-millis:end -->
