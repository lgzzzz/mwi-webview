#!/usr/bin/env bash
# Verify the built APK(s) in dist/: signature, zipalign, package metadata, sha256.
# Usage: source tools/android-env.sh && tools/verify.sh [apk...]
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT_DIR/tools/android-env.sh"
BT="$ANDROID_HOME/build-tools/35.0.0"
EXPECTED_CERT="a6058156696a48487e89be30ae0e6a6a69d7a6312a91beceb29bbcab0bb541a8"

# Current version (from app/build.gradle.kts), used to order the default APK list.
BUILD_FILE="$ROOT_DIR/app/build.gradle.kts"
if [ ! -f "$BUILD_FILE" ]; then
  echo "Cannot read versionName: $BUILD_FILE not found" >&2
  exit 1
fi
CUR_VERSION="$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)".*/\1/p' "$BUILD_FILE" | head -1)"
if [ -z "$CUR_VERSION" ]; then
  echo "Cannot read versionName from $BUILD_FILE" >&2
  exit 1
fi

if [ "$#" -gt 0 ]; then
  APKS=("$@")
else
  # Default: verify every APK currently in dist/ (old versions may be kept).
  APKS=()
  for f in "$ROOT_DIR"/dist/mwi-shell-*.apk; do
    [ -f "$f" ] && APKS+=("$f")
  done
  # Put the current version first for readability.
  ORDERED=()
  for f in "$ROOT_DIR/dist/mwi-shell-${CUR_VERSION}.apk" "$ROOT_DIR/dist/mwi-shell-${CUR_VERSION}-debug.apk"; do
    [ -f "$f" ] && ORDERED+=("$f")
  done
  for f in "${APKS[@]}"; do
    case "$f" in
      "$ROOT_DIR/dist/mwi-shell-${CUR_VERSION}.apk"|"$ROOT_DIR/dist/mwi-shell-${CUR_VERSION}-debug.apk") ;;
      *) ORDERED+=("$f") ;;
    esac
  done
  APKS=("${ORDERED[@]}")
fi

rc=0
for apk in "${APKS[@]}"; do
  echo "=== $apk"
  if [ ! -f "$apk" ]; then echo "MISSING"; rc=1; continue; fi
  ls -l "$apk" | awk '{print "size="$5}'
  shasum -a 256 "$apk"
  if "$BT/apksigner" verify --print-certs "$apk" | grep -q "$EXPECTED_CERT"; then
    echo "signature: OK (expected cert)"
  else
    echo "signature: MISMATCH"; rc=1
  fi
  "$BT/zipalign" -c -P 16 4 "$apk" && echo "zipalign: OK"
  badging="$("$BT/aapt2" dump badging "$apk")"
  echo "$badging" | head -1
  echo "$badging" | grep -E "^minSdkVersion|^targetSdkVersion" || true
  if echo "$badging" | grep -q "application-debuggable"; then
    echo "debuggable: true"
  else
    echo "debuggable: false"
  fi
done
exit $rc
