# Screenshot tool

Renders real Compose code of this project into PNG files with one Gradle command, without an emulator or a
device. For checking UI by eye: the assistant reads the PNGs, a person opens the folder.

```bash
./gradlew screenshot -Psource=<what>
```

At the end the command prints how many pictures were written, what failed, and the folder
(`build/screenshots/` by default).

## What `-Psource` can be

| `-Psource=`                                   | Renders                                                                                    |
|-----------------------------------------------|--------------------------------------------------------------------------------------------|
| `com.example.template.feature.sample.presentation.list.SampleListContentPreview` | One top-level `@Composable` by its full name. It must have no parameters, or defaults for all of them. The module is found by itself. |
| `path/to/any-file.kt` (or `.txt`)             | A snippet: Compose code you wrote, compiled against a module (`-Pmodule`, default `:app`). See below. |
| `:feature:sample` (any module path)           | Every `@Preview` function of that module.                                                  |
| `previews`                                    | Every `@Preview` function of the whole project (slow: hundreds of previews × the variants). |

`-Pfilter=<text>` keeps only the previews whose picture name (`<File>.<function>`) contains the text, e.g.
`-Psource=:feature:sample -Pfilter=List`.

### Snippets

A snippet is a plain file anywhere on disk. It is copied into the module's generated test sources, so it sees
everything that module sees, `internal` declarations included. Two forms:

- **Body** — the file holds the inside of a composable:

  ```kotlin
  import com.example.template.core.designsystem.component.button.AppPrimaryButton

  Column(Modifier.padding(16.dp)) {
      AppPrimaryButton(text = "Save", onClick = {})
      Text("Under the button", color = AppTheme.colors.textSecondary)
  }
  ```

- **Declarations** — the file declares top-level functions; its `@Preview` functions are rendered, or, when it has
  none, its `@Composable` functions without parameters. Use this to give a screen a ready state:

  ```kotlin
  import com.example.template.feature.sample.presentation.list.SampleListContent

  @Preview
  @Composable
  private fun Loaded() = SampleListContent(state = loadedState(), actions = noActions())
  ```

A `package` line is ignored. These packages are imported for you (an explicit import wins over them):
`androidx.compose.foundation(.layout, .shape)`, `androidx.compose.material3`, `androidx.compose.runtime`,
`androidx.compose.ui(.graphics, .unit)` and the design-system theme (`AppTheme`, `AppPreviewTheme`).

## Variants

Every flag is optional and takes a comma-separated list. By default every picture is rendered in **8 variants**:
light and dark × English (left to right) and Arabic (right to left) × phone and narrow.

| Flag          | Default        | Values                                                                              |
|---------------|----------------|-------------------------------------------------------------------------------------|
| `-Ptheme`     | `light,dark`  | `light`, `dark`                                                                     |
| `-Plocale`    | `en,ar`        | any language tag the app has strings for: `ru`, `pt-BR`, …                           |
| `-Pdir`       | `auto`         | `auto` (from the language: `ar`, `fa`, `he`, `ur` … are right to left), `ltr`, `rtl` |
| `-Psize`      | `phone,narrow` | `phone` 412×915, `narrow` 320×640, `tablet` 800×1280, or `<w>x<h>` / `<w>` in dp     |
| `-Pdensity`   | `420`          | dpi (`420`), factor (`2.625`), or `mdpi` … `xxxhdpi`                                  |
| `-PfontScale` | `1`            | `1.3`, `2`, …                                                                       |
| `-Pout`       | `build/screenshots` | another folder; it is not emptied, the default one is emptied on every run     |

Example — one composable, dark, Arabic, large font:

```bash
./gradlew screenshot -Psource=com.example.template.feature.sample.presentation.list.SampleListContentPreview -Ptheme=dark -Plocale=ar -PfontScale=1.5
```

File names say the variant: `<picture>__<theme>_<locale>_<dir>_<size>_<dpi>dpi_fs<scale>.png`, for example
`SampleListScreen.SampleListContentPreview__dark_ar_rtl_phone_420dpi_fs1.png`. A picture is cut to the size of the content
(a badge is a small picture, a screen with `fillMaxSize` fills the window).

## How it renders

- The code runs in the Android unit-test runtime of its module through Robolectric (native graphics), the same
  runtime the project's UI tests use, so it is the real Android rendering of the real code and resources. The tool
  generates a runner class in `<module>/build/generated/screenshot/` and runs only it; no test is written by hand,
  and builds without `screenshot` are not changed at all.
- Every picture is wrapped in the app's language switch (`AppLocale` from kmptoolkit, which also sets the
  direction), the project's theme (`AppTheme`) and the page background (`background`).
- `AppPreviewTheme` inside a preview follows the variant's theme (`LocalPreviewDarkTheme`), so a preview written
  for light is also rendered dark. `LocalInspectionMode` is on, as in the Android Studio preview.
- Every picture gets a fresh activity, so one that fails cannot break the next. Failures are printed and written to
  `failures.txt` in the folder; the command then ends with an error after writing every picture it could.

## Limits

- **A screen that needs live data does not render by its public function.** A composable that calls `koinInject`,
  takes a Decompose component or waits for a server fails (the failure says so). Render it through its `@Preview`, or
  through a snippet that calls the inner `*Content` composable with a ready state.
- A function with a parameter that has no default value is rendered through a snippet that passes the value.
  Functions inside a class or object, and previews with `@PreviewParameter`, are not rendered by name either.
- `@Preview` arguments (`widthDp`, `locale`, `uiMode`, `showSystemUi`, …) are ignored: the variants come from the
  flags.
- Only what is drawn in the activity's own window is in the picture: a `Dialog`, `Popup` or `ModalBottomSheet` opens
  a window of its own and is not captured. Render its content composable instead.
- Robolectric draws with the real Android graphics library but cannot compile every runtime shader: an effect built
  on one (a blur, for example) fails with `RuntimeShaderRenderEffectException`. A dialog's dimmed backdrop is not
  drawn either; the dialog window is the whole picture.
- Android only. Previews in `iosMain` or `jvmMain` (desktop) are not found; common and Android code is.
- The unit tests of a module run against its `debug` build type (`testDebugUnitTest`).
