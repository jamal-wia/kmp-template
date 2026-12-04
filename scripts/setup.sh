#!/usr/bin/env bash
# First-time setup of a checkout: checks the tools the build needs and creates local.properties.
# Safe to run again; it changes nothing that already exists.
#
# Usage: ./scripts/setup.sh
set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"
PROBLEMS=0
WARNINGS=0

check() {
  local label="$1"
  shift
  if "$@" >/dev/null 2>&1; then
    echo "  ok   $label"
  else
    echo "  MISS $label"
    PROBLEMS=$((PROBLEMS + 1))
  fi
}

# An optional tool is a warning, not a problem: Xcode is needed for the iOS targets only, python3 and adb for
# scripts/ui.sh and for installing on a device. A missing one does not change the exit code.
optional() {
  local label="$1"
  shift
  if "$@" >/dev/null 2>&1; then
    echo "  ok   $label"
  else
    echo "  skip $label (optional)"
    WARNINGS=$((WARNINGS + 1))
  fi
}

echo "Tools:"
check "java (any JDK to start Gradle; the build itself downloads JetBrains JDK 21)" java -version
check "git" git --version
optional "Xcode command line tools (iOS targets only)" xcodebuild -version
optional "python3 (scripts/init.sh, scripts/ui.sh)" python3 --version
optional "adb (scripts/ui.sh, installing on a device)" adb version

# The SDK: ANDROID_HOME, else the default of the platform. Under Git Bash on Windows, bash tests the directory in its own
# form (cygpath -u), and local.properties gets the Windows form with forward slashes (cygpath -m): Gradle's Properties
# reads a backslash as an escape, so `C:\Users\...` would lose its backslashes. Elsewhere both forms are the path itself.
if [ -n "${ANDROID_HOME:-}" ]; then
  SDK_DIR="$ANDROID_HOME"
elif command -v cygpath >/dev/null 2>&1 && [ -n "${LOCALAPPDATA:-}" ]; then
  SDK_DIR="$LOCALAPPDATA/Android/Sdk"
else
  SDK_DIR="$HOME/Library/Android/sdk"
fi
if command -v cygpath >/dev/null 2>&1; then
  SDK_TEST="$(cygpath -u "$SDK_DIR")"
  SDK_PROP="$(cygpath -m "$SDK_DIR")"
else
  SDK_TEST="$SDK_DIR"
  SDK_PROP="$SDK_DIR"
fi
echo
if [ -f local.properties ]; then
  echo "local.properties exists — left as is."
elif [ -d "$SDK_TEST" ]; then
  echo "sdk.dir=$SDK_PROP" > local.properties
  echo "Created local.properties with sdk.dir=$SDK_PROP"
  echo "Release signing keys go there too — see local.properties.example."
else
  echo "MISS Android SDK: none at $SDK_DIR. Install Android Studio, or set ANDROID_HOME, then run again."
  PROBLEMS=$((PROBLEMS + 1))
fi

echo
if [ "$WARNINGS" -gt 0 ]; then
  echo "$WARNINGS optional tool(s) skipped; the build does not need them."
fi
if [ "$PROBLEMS" -eq 0 ]; then
  echo "Ready: ./gradlew :app:assembleDebug"
else
  echo "$PROBLEMS item(s) to fix above."
  exit 1
fi
