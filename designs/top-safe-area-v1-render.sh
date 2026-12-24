#!/bin/sh
# Render the top-safe-area design PNGs with local Chrome headless.
# Usage: ./top-safe-area-v1-render.sh
set -eu
cd "$(dirname "$0")"

CHROME="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
PROFILE="$(mktemp -d /private/tmp/mwi-safe-design-chrome.XXXXXX)"
trap 'rm -rf "$PROFILE"' EXIT

render() {
  size="$1"; query="$2"; out="$3"
  "$CHROME" \
    --headless=new --no-sandbox --disable-gpu --hide-scrollbars \
    --no-first-run --no-default-browser-check --disable-breakpad --disable-crash-reporter \
    --user-data-dir="$PROFILE" --force-device-scale-factor=1 \
    --window-size="$size" --virtual-time-budget=2500 \
    --screenshot="$PWD/$out" \
    "file://$PWD/top-safe-area-v1.html$query" > "$PROFILE/chrome.log" 2>&1
  sips -g pixelWidth -g pixelHeight "$PWD/$out" | tail -2
}

# --no-sandbox is required when Chrome is launched from inside a restricted sandbox.
render 1800,1500 "" top-safe-area-v1-board.png
render 1080,2400 "?view=sheet" top-safe-area-v1-sheet.png
