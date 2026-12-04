#!/usr/bin/env bash
# Reads the app's id, product name and version from gradle/libs.versions.toml (the only place they are
# written) into APP_ID, APP_PRODUCT_NAME, APP_VERSION_CODE and APP_VERSION_NAME. Source it; it runs nothing else.
#
#   source "$(dirname "${BASH_SOURCE[0]}")/app-identity.sh"

APP_IDENTITY_CATALOG="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/gradle/libs.versions.toml"

app_identity_value() {
  local value
  value=$(sed -nE "s/^$1 *= *\"([^\"]*)\".*/\\1/p" "$APP_IDENTITY_CATALOG")
  if [ -z "$value" ]; then
    echo "ERROR: $APP_IDENTITY_CATALOG has no $1" >&2
    return 1
  fi
  printf '%s' "$value"
}

APP_ID=$(app_identity_value app-id) || exit 1
APP_PRODUCT_NAME=$(app_identity_value app-productName) || exit 1
APP_VERSION_CODE=$(app_identity_value app-versionCode) || exit 1
APP_VERSION_NAME=$(app_identity_value app-versionName) || exit 1
