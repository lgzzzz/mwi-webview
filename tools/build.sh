#!/usr/bin/env bash
# Build mwi-shell. Defaults to a signed release APK copied to dist/
# (requires the private signing material; see docs/SIGNING.md).
#
# Usage:
#   tools/build.sh                # assembleRelease -> dist/mwi-shell-<versionName>.apk
#   tools/build.sh debug          # assembleDebug   -> dist/mwi-shell-<versionName>-debug.apk
#   tools/build.sh test           # unit tests (JUnit + Node + server Python tests if present)
#   tools/build.sh clean          # remove app/build and dist output
#   tools/build.sh <gradle-task>  # pass any other task straight to ./gradlew
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT_DIR/tools/android-env.sh"
cd "$ROOT_DIR"

MODE="${1:-release}"
shift || true
GRADLE_ARGS=(--console=plain --no-daemon)

# Output names follow versionName in app/build.gradle.kts.
BUILD_FILE="app/build.gradle.kts"
if [ ! -f "$BUILD_FILE" ]; then
  echo "Cannot read versionName: $BUILD_FILE not found" >&2
  exit 1
fi
APP_VERSION="$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$BUILD_FILE" | head -1)"
if [ -z "$APP_VERSION" ]; then
  echo "Cannot read versionName from $BUILD_FILE" >&2
  exit 1
fi
APK_RELEASE="dist/mwi-shell-${APP_VERSION}.apk"
APK_DEBUG="dist/mwi-shell-${APP_VERSION}-debug.apk"

case "$MODE" in
  release)
    ./gradlew "${GRADLE_ARGS[@]}" assembleRelease "$@"
    mkdir -p dist
    cp -f app/build/outputs/apk/release/app-release.apk "$APK_RELEASE"
    "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose --print-certs "$APK_RELEASE"
    shasum -a 256 "$APK_RELEASE"
    ;;
  debug)
    ./gradlew "${GRADLE_ARGS[@]}" assembleDebug "$@"
    mkdir -p dist
    cp -f app/build/outputs/apk/debug/app-debug.apk "$APK_DEBUG"
    "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$APK_DEBUG"
    shasum -a 256 "$APK_DEBUG"
    ;;
  test)
    ./gradlew "${GRADLE_ARGS[@]}" --no-build-cache testDebugUnitTest "$@"
    if [ -f app/src/test/js/bootstrap.test.mjs ]; then
      if command -v node >/dev/null 2>&1; then
        node --test app/src/test/js/*.test.mjs
      else
        echo "node not found; skipped JS tests" >&2
      fi
    fi
    if [ -d server/tests ]; then
      if command -v python3 >/dev/null 2>&1; then
        PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s server/tests -p 'test_*.py'
      else
        echo "python3 not found; skipped server tests" >&2
      fi
    fi
    ;;
  clean)
    ./gradlew "${GRADLE_ARGS[@]}" clean "$@"
    rm -rf dist
    ;;
  *)
    ./gradlew "${GRADLE_ARGS[@]}" "$MODE" "$@"
    ;;
esac
