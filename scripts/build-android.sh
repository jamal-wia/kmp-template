#!/usr/bin/env bash
# Builds one Android build type of :app and copies the APK (+ the AAB for beta/release) into an
# output directory.
# feature:artifact-naming:begin
# :app names its own outputs (androidComponents.onVariants + FinalizeBundleTask):
#   debug          -> <project>-debug-<yyyy-MM-dd-HH-mm>.apk
#   beta / release -> <project>-<variant>-v<versionCode>-n<versionName>.apk (+ .aab)
# feature:artifact-naming:end
#
# Usage: ./scripts/build-android.sh <debug|beta|release> [output-directory]
#   output-directory defaults to android-builds/ at the repo root.
set -euo pipefail

VARIANT="${1:?Usage: $0 <debug|beta|release> [output-directory]}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${2:-$ROOT_DIR/android-builds}"

case "$VARIANT" in
  debug | beta | release) ;;
  *)
    echo "ERROR: unknown variant '$VARIANT' — expected debug, beta or release" >&2
    exit 1
    ;;
esac

# tr rather than ${x^}, which the bash 3.2 shipped with macOS lacks.
CAPITALISED="$(echo "$VARIANT" | cut -c1 | tr '[:lower:]' '[:upper:]')$(echo "$VARIANT" | cut -c2-)"
APK_DIR="$ROOT_DIR/app/build/outputs/apk/$VARIANT"
AAB_DIR="$ROOT_DIR/app/build/outputs/bundle/$VARIANT"

# Qualified with :app: — an unqualified assembleDebug would run in every module that has one.
TASKS=(":app:assemble$CAPITALISED")
WANTS_AAB=0
if [ "$VARIANT" != "debug" ]; then
  TASKS+=(":app:bundle$CAPITALISED")
  WANTS_AAB=1
fi

cd "$ROOT_DIR"

# Gradle keeps every artifact it ever produced there; clearing first means what is found afterwards is
# this build's output, not a leftover passed off as fresh.
rm -f "$APK_DIR"/*.apk 2>/dev/null || true
[ "$WANTS_AAB" -eq 1 ] && rm -f "$AAB_DIR"/*.aab 2>/dev/null

./gradlew "${TASKS[@]}"

mkdir -p "$OUT_DIR"

APK_PATH="$(find "$APK_DIR" -maxdepth 1 -name '*.apk' -print -quit 2>/dev/null)"
if [ -z "$APK_PATH" ]; then
  echo "ERROR: the build reported success but produced no .apk in $APK_DIR" >&2
  exit 1
fi
cp "$APK_PATH" "$OUT_DIR/"
echo "APK: $OUT_DIR/$(basename "$APK_PATH")"

if [ "$WANTS_AAB" -eq 1 ]; then
  AAB_PATH="$(find "$AAB_DIR" -maxdepth 1 -name '*.aab' -print -quit 2>/dev/null)"
  if [ -z "$AAB_PATH" ]; then
    echo "ERROR: the build reported success but produced no .aab in $AAB_DIR" >&2
    exit 1
  fi
  cp "$AAB_PATH" "$OUT_DIR/"
  echo "AAB: $OUT_DIR/$(basename "$AAB_PATH")"
fi
