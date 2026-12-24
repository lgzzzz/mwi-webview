#!/usr/bin/env bash
# Headless Android emulator helper for mwi-shell.
#
#   tools/emulator.sh start      # boot mwi_api35 headless in the background
#   tools/emulator.sh boot       # block until sys.boot_completed=1
#   tools/emulator.sh status     # adb devices + boot flag
#   tools/emulator.sh stop       # adb emu kill
#   tools/emulator.sh logcat     # tail app logcat
#
# Env: source tools/android-env.sh (sets ANDROID_HOME, ANDROID_AVD_HOME, PATH).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT_DIR/tools/android-env.sh"
ADB="$ANDROID_HOME/platform-tools/adb"
EMU="$ANDROID_HOME/emulator/emulator"
AVD_NAME="${MWI_AVD:-mwi_api35}"
TMP_ROOT="${TMPDIR:-/tmp}"
TMP_ROOT="${TMP_ROOT%/}"
LOG_DIR="${MWI_EMU_LOG_DIR:-$TMP_ROOT/mwi-build/logs}"
LOG="$LOG_DIR/emulator-$AVD_NAME.log"
SERIAL="${MWI_EMU_SERIAL:-emulator-5554}"

mkdir -p "$LOG_DIR"
# The emulator writes console-auth tokens and JWKs into $HOME / $TMPDIR; keep
# those under a writable temp directory rather than the user's real $HOME.
WORK_HOME="${MWI_TOOL_HOME:-$TMP_ROOT/mwi-build/home}"
mkdir -p "$WORK_HOME" "$LOG_DIR/tmp"

cmd="${1:-status}"
case "$cmd" in
  start)
    if "$ADB" devices | awk 'NR>1 {print $1}' | grep -q '^emulator-'; then
      echo "emulator already attached:"
      "$ADB" devices
      exit 0
    fi
    HOME="$WORK_HOME" TMPDIR="$LOG_DIR/tmp" nohup "$EMU" -avd "$AVD_NAME" -no-window -no-audio -no-boot-anim -no-snapshot \
      -gpu swiftshader_indirect -netdelay none -netspeed full \
      >"$LOG" 2>&1 &
    echo "started emulator pid $! ; log: $LOG"
    ;;
  boot)
    echo "waiting for $SERIAL sys.boot_completed..."
    for i in $(seq 1 120); do
      b="$("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
      if [ "$b" = "1" ]; then
        echo "boot completed after ${i}0s"
        "$ADB" -s "$SERIAL" shell settings put global window_animation_scale 0 || true
        "$ADB" -s "$SERIAL" shell settings put global transition_animation_scale 0 || true
        "$ADB" -s "$SERIAL" shell settings put global animator_duration_scale 0 || true
        "$ADB" -s "$SERIAL" shell settings put global stay_on_while_plugged_in 3 || true
        exit 0
      fi
      sleep 10
    done
    echo "emulator did not finish booting; see $LOG" >&2
    exit 1
    ;;
  status)
    "$ADB" devices -l
    echo "boot_completed=$("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    ;;
  stop)
    "$ADB" -s "$SERIAL" emu kill || true
    ;;
  logcat)
    exec "$ADB" -s "$SERIAL" logcat -v time "${@:2}"
    ;;
  *)
    echo "usage: $0 {start|boot|status|stop|logcat}" >&2
    exit 2
    ;;
esac
