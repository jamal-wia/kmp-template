#!/usr/bin/env bash
# Builds every distributable into one folder at the repo root:
#   builds-<yyyy-MM-dd-HH-mm>-v<versionCode>-n<versionName>/
#     - Android APKs (debug/beta/release) and the beta/release .aab, through build-android.sh
#     - iOS xcarchives (Debug/Beta/Release), through archive-ios.sh; on a Mac only
#
# A variant that fails does not stop the run: its full log takes its place as <label>-FAILED.txt.
#
# Usage: ./scripts/build-all.sh
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

source "$ROOT_DIR/scripts/app-identity.sh"
OUT_DIR="$ROOT_DIR/builds-$(date +"%Y-%m-%d-%H-%M")-v${APP_VERSION_CODE}-n${APP_VERSION_NAME}"

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
echo "Output: $OUT_DIR"
echo

run_step() {
  local label="$1"
  shift
  local log_file
  log_file="$(mktemp)"
  echo "==> $label"
  if "$@" >"$log_file" 2>&1; then
    sed -nE 's#^(APK|AAB|Archive): .*/#    OK -> #p' "$log_file"
  else
    cp "$log_file" "$OUT_DIR/${label}-FAILED.txt"
    echo "    FAILED -> ${label}-FAILED.txt"
  fi
  rm -f "$log_file"
}

for variant in debug beta release; do
  run_step "android-$variant" ./scripts/build-android.sh "$variant" "$OUT_DIR"
done
# The iOS archives need Xcode, which only a Mac has (the Android and JVM builds also run on Windows and Linux).
if [ "$(uname -s)" = "Darwin" ]; then
  for configuration in Debug Beta Release; do
    run_step "ios-$(echo "$configuration" | tr '[:upper:]' '[:lower:]')" ./scripts/archive-ios.sh "$configuration" "$OUT_DIR"
  done
else
  echo "==> iOS archives skipped: they need Xcode, which only a Mac has"
fi

echo
echo "Done."
ls -la "$OUT_DIR"
