# Creating a project from the template

The template is not a library and is not published to any artifact repository. You clone it, run one script, and get
a new, independent project with its own name, package and git history. The template is the source; the created project
never depends on it afterwards.

## Requirements

- macOS, Linux or Windows (Git Bash / WSL) with `bash`, `git`, `rsync`, `python3` and a JDK (for `keytool`).
- To build the result: Android Studio with the Android SDK; Xcode 16+ on a Mac for iOS.

## Steps

```bash
git clone git@github.com:jamal-wia/kmp-template.git
cd kmp-template
./scripts/init.sh --name "My App" --package com.company.myapp
cd ../MyApp
./scripts/setup.sh
./gradlew :app:assembleDebug
```

`init.sh` never changes the template. It:

1. copies the template to the destination without build outputs, IDE state, local files and the template's git data;
2. leaves out the features that were not chosen (see below);
3. renames the package root in code and in directories, the display name, the Gradle/Xcode project name, and the app id
   and product name in `gradle/libs.versions.toml` (the one place both platforms read them from);
4. generates a debug keystore of its own for the project, when the project keeps the committed debug key;
5. writes `local.properties` with this machine's Android SDK path;
6. runs `git init` and makes one initial commit. It refuses to run when the destination already has a `.git`.

## Options

| Option | Meaning |
|---|---|
| `--name "My App"` | Required. The display name: the Android launcher label and the iOS home-screen name. |
| `--package com.company.myapp` | Required. Kotlin package root, Android `applicationId`, iOS bundle id. At least two lowercase segments of letters and digits. |
| `--project MyApp` | Gradle root project and Xcode product name. Defaults to `--name` without spaces and punctuation. |
| `--dest ../MyApp` | Where to create the project. Defaults to `../<project>` next to the template. |
| `--features a,b,c` | The project gets only these optional features. `none` gives the bare frame. |
| `--without a,b,c` | The project gets every optional feature except these. |
| `--list-features` | Prints every feature, group by group, with the names to pass. |

## Choosing features: three modes

Every mechanism of the template is in a catalog. A mechanism is either **base** (the frame; every project has it) or
**optional** (has a name; can be left out).

**1. Everything (default).** No feature option: the project gets all optional features.

```bash
./scripts/init.sh --name "My App" --package com.company.myapp
```

**2. Everything except a list.**

```bash
./scripts/init.sh --name "My App" --package com.company.myapp --without dev-menu,mock-backend,screenshots
```

If a feature you keep needs one you asked to drop, the script stops and names both, so you either keep the needed one or
drop the dependent one as well.

**3. Only a list.**

```bash
./scripts/init.sh --name "My App" --package com.company.myapp --features build-checks,guard-flaky-tests,splash-screen
./scripts/init.sh --name "My App" --package com.company.myapp --features none
```

What a chosen feature needs is added automatically, and the script prints which feature was added and why.

`--features` and `--without` cannot be combined. An unknown name stops the script before anything is created.

The names, with a one-line description of each, are in the main [README](../README.md) and in `--list-features`; the
full description of every mechanism is in the other files of this folder.

## After creation

- Replace the sample feature with real ones (`feature/`), see "Adding a feature" in the README.
- Set the backend URLs in `BackendEnvironment`.
- Set the palette in `core/designsystem/.../theme/Palettes.kt` and replace the icons.
- Set the Apple team id in `iosApp/Configuration/Config.xcconfig`.
- The created project's README lists exactly the mechanisms that project has, and its `docs/` folder describes only
  those.

## How a feature is cut out

The tool is `scripts/features/features.py`; the catalog is `scripts/features/catalog/*.json`, one file per group. An
optional feature owns parts of the repository in three ways:

- **paths** — files and folders deleted when the feature is left out (a trailing `/` for a folder, `*` allowed);
- **markers** — in any text file, the lines between a `begin` and an `end` marker of that feature are deleted when it is
  left out; when it is kept, only the marker lines go. A marker is a comment in the file's own syntax, alone on its
  line, of the form `feature:` + name + `:begin` / `:end`. A block may contain an `:else` marker: the commented lines
  after it are what the file gets instead when the feature is left out. A single line can be owned with a trailing
  `:line` marker;
- **toggles** — an exact piece of text replaced by another when the feature is left out, for files that cannot carry a
  comment or for a value that must change instead of disappear.

A created project contains no markers and no catalog: `scripts/features/` stays in the template.

```bash
python3 scripts/features/features.py list            # every feature, group by group
python3 scripts/features/features.py check           # the catalog agrees with the repository
python3 scripts/features/features.py readme --write  # regenerate the list in README.md from the catalog
```

`check` is part of `./gradlew check` in the template. It fails when a marker names an unknown feature, a block is not
closed, a path or a toggle text does not exist, a feature owns nothing, or the README list is out of date.

## Adding a mechanism to the template

1. Add an entry to the group file in `scripts/features/catalog/`: `id`, `kind`, `title`, `summary` (one line, shown in
   the README), and for an optional one its `paths`, `requires` and `toggles`. A base entry says in `why_base` why it
   cannot be left out.
2. For an optional one, mark its lines in shared files with `begin` / `end` markers.
3. Describe it in the group's file in this folder, under an anchor named by its id; wrap an optional one's section in
   its markers, so a project created without it does not get the text.
4. Run `features.py readme --write` and `features.py check`.

## Checking many feature sets

`scripts/features/matrix.py` creates projects with many different sets — everything, nothing, each optional feature
left out alone, each kept alone, and random subsets — and checks each one.

```bash
python3 scripts/features/matrix.py plan --random 20
python3 scripts/features/matrix.py run --out /tmp/matrix --level static --random 20
```

Levels, each including the previous: `static` (the project is created, no marker is left, nothing of a left-out feature
is on disk, git is clean), `config` (`./gradlew help` configures every module), `build` (detekt, unit tests and a debug
build). The report is `report.md` in the output folder.
