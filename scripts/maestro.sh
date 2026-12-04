#!/usr/bin/env bash
# Runs the Maestro flows against the debug build. The flows take the app id from APP_ID, which comes from
# gradle/libs.versions.toml (app-id), so no flow names the id itself.
#
# Usage: ./scripts/maestro.sh [flow-or-folder…]     (defaults to .maestro/flows)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
source "$ROOT_DIR/scripts/app-identity.sh"

if [ "$#" -eq 0 ]; then
  set -- "$ROOT_DIR/.maestro/flows"
fi
exec maestro test -e "APP_ID=${APP_ID}.debug" "$@"
