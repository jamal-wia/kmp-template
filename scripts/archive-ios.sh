#!/usr/bin/env bash
# Builds an Xcode archive with no team signature (CODE_SIGNING_ALLOWED=NO, then an ad-hoc signature that
# only carries the entitlements, see README.md "iOS hand-off") for whoever signs and uploads
# (Organizer / xcodebuild -exportArchive / Transporter), named by product, configuration and version:
#   Debug          -> <product>-debug-<yyyy-MM-dd-HH-mm>.xcarchive
#   Beta / Release -> <product>-<configuration>-v<APP_VERSION_CODE>-n<APP_VERSION_NAME>.xcarchive
#
# Usage: ./scripts/archive-ios.sh <Debug|Beta|Release> [output-directory]
#   output-directory defaults to ios-archives/ at the repo root.
set -euo pipefail

CONFIGURATION="${1:?Usage: $0 <Debug|Beta|Release> [output-directory]}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT_DIR="${2:-$ROOT_DIR/ios-archives}"

case "$CONFIGURATION" in
  Debug | Beta | Release) ;;
  *)
    echo "ERROR: unknown configuration '$CONFIGURATION' — expected Debug, Beta or Release" >&2
    exit 1
    ;;
esac

# The product name and the version come from gradle/libs.versions.toml, as the archive's own do: the scheme
# refreshes Identity.xcconfig from it before the build.
source "$ROOT_DIR/scripts/app-identity.sh"
CONFIG_LOWER=$(echo "$CONFIGURATION" | tr '[:upper:]' '[:lower:]')

if [ "$CONFIG_LOWER" = "debug" ]; then
  ARCHIVE_NAME="${APP_PRODUCT_NAME}-debug-$(date +"%Y-%m-%d-%H-%M").xcarchive"
else
  ARCHIVE_NAME="${APP_PRODUCT_NAME}-${CONFIG_LOWER}-v${APP_VERSION_CODE}-n${APP_VERSION_NAME}.xcarchive"
fi

mkdir -p "$OUT_DIR"
ARCHIVE_PATH="$OUT_DIR/$ARCHIVE_NAME"

xcodebuild archive \
  -project "$ROOT_DIR/iosApp/iosApp.xcodeproj" \
  -scheme "iosApp $CONFIGURATION" \
  -configuration "$CONFIGURATION" \
  -archivePath "$ARCHIVE_PATH" \
  -destination 'generic/platform=iOS' \
  CODE_SIGNING_ALLOWED=NO

# xcodebuild only creates the .xcarchive bundle on success; anything else at that path (a stray empty
# file from an aborted run) must not masquerade as a build. A partial archive is removed so that a failed
# run leaves nothing a hand-off could pick up by mistake.
if [ ! -d "$ARCHIVE_PATH/Products" ]; then
  rm -rf "$ARCHIVE_PATH"
  echo "ERROR: archive was not produced at $ARCHIVE_PATH (build failed above)" >&2
  exit 1
fi

# CODE_SIGNING_ALLOWED=NO leaves the archive with no entitlements at all, and the publishing team's
# export decides which App ID capabilities to request from the entitlements already signed into the
# archived bundle: with none, it does not request Push Notifications, and the app it signs gets no push.
# An ad-hoc signature needs no identity or team, so the archive stays team-agnostic; the export replaces
# it with the real one. All configurations share one entitlements file, so no per-configuration choice is
# made here: the export swaps aps-environment "development" for "production" on its own.
APP_PATH="$ARCHIVE_PATH/Products/Applications/$APP_PRODUCT_NAME.app"
if ! codesign --force --sign - --entitlements "$ROOT_DIR/iosApp/iosApp/iosApp.entitlements" "$APP_PATH"; then
  rm -rf "$ARCHIVE_PATH"
  echo "ERROR: could not add the entitlements to $APP_PATH" >&2
  exit 1
fi

echo "Archive: $ARCHIVE_PATH"
