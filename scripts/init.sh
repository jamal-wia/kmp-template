#!/usr/bin/env bash
# Creates a new project from this template.
#
#   ./scripts/init.sh --name "My App" --package com.company.myapp [--project MyApp] [--dest ../MyApp]
#                     [--features a,b,c | --without a,b,c]
#   ./scripts/init.sh --list-features
#
#   --name     the app's display name: the launcher label and the iOS home-screen name.
#   --package  the Kotlin package root, the Android applicationId and the iOS bundle id
#              (lowercase segments of letters and digits: com.company.myapp).
#   --project  the Gradle root project and Xcode product name; letters, digits and `_`, starting with a
#              letter. Defaults to --name without spaces and punctuation.
#   --dest     where to create it. Defaults to ../<project> next to this template.
#   --features the optional features the project gets, and only these (`none` for the bare frame). What a chosen
#              feature needs is added and named.
#   --without  the optional features the project is created without; it gets all the others.
#              With neither, the project gets every feature. --list-features prints their names.
#
# What it does: copies the template without build outputs and local files, renames the package (in code
# and in directories), the display name, and the app id and product name in gradle/libs.versions.toml
# (the one place both platforms take them from), leaves out the features that were not chosen (see
# scripts/features/features.py), generates a new debug
# keystore, writes local.properties with this machine's Android SDK, and creates a git repository with
# one initial commit. The template itself is left untouched.
set -euo pipefail

usage() {
  sed -n '2,/^set -euo pipefail$/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
  exit 1
}

TEMPLATE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FEATURES_TOOL="$TEMPLATE_DIR/scripts/features/features.py"

NAME=""
PACKAGE=""
PROJECT=""
DEST=""
FEATURE_ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --name) NAME="${2:-}"; shift 2 ;;
    --package) PACKAGE="${2:-}"; shift 2 ;;
    --project) PROJECT="${2:-}"; shift 2 ;;
    --dest) DEST="${2:-}"; shift 2 ;;
    --features) FEATURE_ARGS+=(--features "${2:-}"); shift 2 ;;
    --without) FEATURE_ARGS+=(--without "${2:-}"); shift 2 ;;
    --list-features) exec python3 "$FEATURES_TOOL" list ;;
    -h | --help) usage ;;
    *) echo "ERROR: unknown argument '$1'" >&2; usage ;;
  esac
done

[ -n "$NAME" ] || { echo "ERROR: --name is required" >&2; usage; }
[ -n "$PACKAGE" ] || { echo "ERROR: --package is required" >&2; usage; }

# Lowercase dotted segments of letters and digits: valid as a Kotlin package, an Android applicationId
# and an iOS bundle id alike (an underscore is fine in the first two and invalid in the third).
if ! echo "$PACKAGE" | grep -Eq '^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$'; then
  echo "ERROR: --package '$PACKAGE' must look like com.company.app: at least two lowercase segments of letters and digits" >&2
  exit 1
fi

if [ -z "$PROJECT" ]; then
  PROJECT="$(echo "$NAME" | tr -cd '[:alnum:]')"
fi
if ! echo "$PROJECT" | grep -Eq '^[A-Za-z][A-Za-z0-9_]*$'; then
  echo "ERROR: --project '$PROJECT' must be letters, digits and '_', starting with a letter" >&2
  exit 1
fi

DEST="${DEST:-$TEMPLATE_DIR/../$PROJECT}"

# The choice is checked before anything is created: an unknown name must not leave a half-made project behind.
python3 "$FEATURES_TOOL" resolve ${FEATURE_ARGS[@]+"${FEATURE_ARGS[@]}"} >/dev/null

if [ -e "$DEST" ]; then
  echo "ERROR: $DEST already exists" >&2
  exit 1
fi
mkdir -p "$DEST"
DEST="$(cd "$DEST" && pwd)"

echo "Creating $PROJECT ($PACKAGE) in $DEST"

# Everything except build outputs, IDE state, local secrets and the template's own git history. `.git` without a
# slash: in a linked git worktree it is a FILE pointing at the template's repository, and copying that file would
# make the `git init` and the commit below land in the template's own repository.
rsync -a \
  --exclude '.git' \
  --exclude 'docs/creating-a-project.md' \
  --exclude '.gradle/' \
  --exclude '.kotlin/' \
  --exclude '.idea/' \
  --exclude 'build/' \
  --exclude 'local.properties' \
  --exclude 'debug.keystore' \
  --exclude 'android-builds/' \
  --exclude 'ios-archives/' \
  --exclude 'builds-*/' \
  --exclude 'app/release/' \
  --exclude 'app/beta/' \
  --exclude 'xcuserdata/' \
  --exclude 'iosApp/Configuration/Identity.xcconfig' \
  --exclude 'iosApp/Configuration/Toolchain.xcconfig' \
  --exclude 'iosApp/Configuration/DevTeam.xcconfig' \
  --exclude 'GoogleService-Info.plist' \
  --exclude 'google-services.json' \
  --exclude 'scripts/init.sh' \
  --exclude 'scripts/features/' \
  --exclude '.DS_Store' \
  "$TEMPLATE_DIR/" "$DEST/"

# Before the rename: the catalog names files by the template's own package.
python3 "$FEATURES_TOOL" apply --dest "$DEST" ${FEATURE_ARGS[@]+"${FEATURE_ARGS[@]}"}

python3 - "$DEST" "$PACKAGE" "$PROJECT" "$NAME" <<'PY'
import os
import shutil
import sys

dest, package, project, name = sys.argv[1:5]

OLD_PACKAGE = "com.example.template"
OLD_PACKAGE_PATH = os.path.join("com", "example", "template")
NEW_PACKAGE_PATH = os.path.join(*package.split("."))
TEXT_SUFFIXES = (
    ".kt", ".kts", ".xml", ".toml", ".properties", ".md", ".sh", ".swift", ".plist", ".xcconfig",
    ".pbxproj", ".xcscheme", ".json", ".yml", ".yaml", ".pro", ".conf", ".entitlements", ".gitignore",
    ".gitattributes",
    "RuleSetProvider",
)

# Longest first, so "KMP Template Debug" is handled by the "KMP Template" rule and "KMPTemplate" never
# matches inside the package.
replacements = [
    (OLD_PACKAGE, package),
    ("com/example/template", "/".join(package.split("."))),
    ("KMP Template", name),
    ("KMPTemplate", project),
]

for root, dirs, files in os.walk(dest):
    for file in files:
        path = os.path.join(root, file)
        if not (file.endswith(TEXT_SUFFIXES) or file in ("gradlew", "Info.plist")):
            continue
        with open(path, encoding="utf-8") as handle:
            text = handle.read()
        updated = text
        for old, new in replacements:
            updated = updated.replace(old, new)
        if updated != text:
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(updated)

# The README's parts about the template itself (what it is for, how to create a project) belong to the template only.
readme = os.path.join(dest, "README.md")
with open(readme, encoding="utf-8") as handle:
    text = handle.read()
while True:
    start, end = text.find("<!-- template:start -->"), text.find("<!-- template:end -->")
    if start == -1 or end < start:
        break
    text = text[:start] + text[end + len("<!-- template:end -->"):].lstrip("\n")
with open(readme, "w", encoding="utf-8") as handle:
    handle.write(text)

# Move every source tree's com/example/template to the new package path.
moved = 0
for root, dirs, files in os.walk(dest, topdown=False):
    if root.endswith(os.sep + OLD_PACKAGE_PATH):
        base = root[: -len(OLD_PACKAGE_PATH)]
        target = os.path.join(base, NEW_PACKAGE_PATH)
        if target == root:
            continue
        os.makedirs(os.path.dirname(target), exist_ok=True)
        if os.path.exists(target):
            for entry in os.listdir(root):
                shutil.move(os.path.join(root, entry), os.path.join(target, entry))
            os.rmdir(root)
        else:
            shutil.move(root, target)
        moved += 1
        # Drop the now-empty com/example parents.
        for leftover in (os.path.join(base, "com", "example"), os.path.join(base, "com")):
            if os.path.isdir(leftover) and not os.listdir(leftover):
                os.rmdir(leftover)

print(f"Renamed the package in {moved} source trees")

# Room names each database's schema directory after the class's full name.
for root, dirs, files in os.walk(dest, topdown=False):
    for directory in dirs:
        if OLD_PACKAGE in directory:
            os.rename(os.path.join(root, directory), os.path.join(root, directory.replace(OLD_PACKAGE, package)))
PY

# A debug key of its own: the debug SHA-1 is what Firebase and Google sign-in register for debug builds,
# so two projects must not share one. A project created without the committed debug key gets none.
if grep -q 'debug.keystore' "$DEST/app/build.gradle.kts"; then
  keytool -genkeypair -keystore "$DEST/debug.keystore" -storetype PKCS12 \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10950 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi

SDK_DIR="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
if [ -f "$TEMPLATE_DIR/local.properties" ]; then
  grep '^sdk.dir=' "$TEMPLATE_DIR/local.properties" > "$DEST/local.properties" || true
fi
if [ ! -s "$DEST/local.properties" ] && [ -d "$SDK_DIR" ]; then
  echo "sdk.dir=$SDK_DIR" > "$DEST/local.properties"
fi

chmod +x "$DEST/gradlew" "$DEST"/scripts/*.sh

cd "$DEST"
# The template's own git data must never come along. In a git worktree `.git` is a FILE that points at the
# worktree's repository, and a copied one would make the commit below land on the template's branch.
if [ -e .git ]; then
  echo "ERROR: $DEST/.git exists before the repository is created; refusing to commit into another repository" >&2
  exit 1
fi
git init -q -b main
git add -A
git commit -q -m "Create $PROJECT from KMPTemplate"

echo
echo "Done: $DEST"
echo "Next:"
echo "  cd \"$DEST\""
echo "  ./gradlew :app:assembleDebug"
echo "  open iosApp/iosApp.xcodeproj"
