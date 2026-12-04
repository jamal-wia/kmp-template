#!/bin/bash
# adb helper for manual and exploratory testing: dump the screen, find an element, tap it, type, take
# screenshots — without retyping the same sequences by hand. Targets the package UI_PKG names; by default
# the debug build of the id in gradle/libs.versions.toml (app-id).
#
# Usage:
#   ./scripts/ui.sh dump                     -> fresh uiautomator dump to /tmp/ui_dump.xml
#   ./scripts/ui.sh shot [name]              -> screenshot to scripts/shots/<name-or-timestamp>.png
#   ./scripts/ui.sh find <text-or-id>        -> bounds + center of an element by resource-id (exact) or text (substring)
#   ./scripts/ui.sh tap_id <resource-id>     -> find by resource-id and tap its center
#   ./scripts/ui.sh tap_text <substring>     -> find by text and tap its center
#   ./scripts/ui.sh tap_xy <x> <y>           -> raw tap, device pixels
#   ./scripts/ui.sh type <text>              -> input text (spaces handled)
#   ./scripts/ui.sh clear_field              -> clear the focused field
#   ./scripts/ui.sh back                     -> KEYCODE_BACK
#   ./scripts/ui.sh restart_app              -> force-stop and relaunch $UI_PKG
#
# Coordinates come straight from the uiautomator bounds, in real device pixels — no screenshot scaling.
# Finding by resource-id works because the app root applies Modifier.testTagsAsResourceId(): every
# TestTags constant is a resource-id. A Dialog renders in its own window, so its content needs the
# modifier applied again inside it.

set -e
source "$(dirname "${BASH_SOURCE[0]}")/app-identity.sh"
PKG="${UI_PKG:-${APP_ID}.debug}"
DUMP=/tmp/ui_dump.xml
# Git Bash on Windows: MSYS would rewrite the /sdcard/ argument of adb.exe, and the Windows python3 cannot open a
# /tmp path. There the dump goes to the native form of the path, with MSYS path conversion off. Elsewhere nothing changes.
if command -v cygpath >/dev/null 2>&1; then
  export MSYS_NO_PATHCONV=1
  DUMP_NATIVE="$(cygpath -m "$DUMP")"
else
  DUMP_NATIVE="$DUMP"
fi
SHOTS_DIR="$(dirname "$0")/shots"
mkdir -p "$SHOTS_DIR"

do_dump() {
    adb shell uiautomator dump /sdcard/window_dump.xml >/dev/null 2>&1
    adb pull /sdcard/window_dump.xml "$DUMP_NATIVE" >/dev/null 2>&1
}

do_find() {
    local needle="$1"
    python3 -c "
import re, sys
data = open('$DUMP_NATIVE', encoding='utf-8').read()
needle = '''$needle'''
# Try exact resource-id first, then substring text match.
m = re.search(r'resource-id=\"' + re.escape(needle) + r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"', data)
if not m:
    idx = data.find(needle)
    if idx == -1:
        print('NOT_FOUND', file=sys.stderr); sys.exit(1)
    tail = data[idx:idx+400]
    bm = re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"', tail)
    if not bm:
        print('NOT_FOUND_BOUNDS', file=sys.stderr); sys.exit(1)
    m = bm
x1,y1,x2,y2 = map(int, m.groups())
cx, cy = (x1+x2)//2, (y1+y2)//2
print(f'{x1},{y1},{x2},{y2} center={cx},{cy}')
"
}

case "$1" in
    dump)
        do_dump
        echo "Dumped to $DUMP"
        ;;
    shot)
        name="${2:-$(date +%s)}"
        adb exec-out screencap -p > "$SHOTS_DIR/$name.png"
        echo "$SHOTS_DIR/$name.png"
        ;;
    find)
        do_dump
        do_find "$2"
        ;;
    tap_id|tap_text)
        do_dump
        result=$(do_find "$2")
        center=$(echo "$result" | grep -o 'center=[0-9]*,[0-9]*' | cut -d= -f2)
        x=$(echo "$center" | cut -d, -f1)
        y=$(echo "$center" | cut -d, -f2)
        echo "Tapping $2 at $x,$y"
        adb shell input tap "$x" "$y"
        ;;
    tap_xy)
        adb shell input tap "$2" "$3"
        ;;
    type)
        shift
        adb shell input text "$(echo "$*" | sed 's/ /%s/g')"
        ;;
    clear_field)
        adb shell input keyevent --longpress KEYCODE_MOVE_END
        for i in $(seq 1 40); do adb shell input keyevent KEYCODE_DEL; done
        ;;
    back)
        adb shell input keyevent KEYCODE_BACK
        ;;
    restart_app)
        adb shell am force-stop "$PKG"
        adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null
        ;;
    *)
        echo "Unknown command: $1" >&2
        exit 1
        ;;
esac
