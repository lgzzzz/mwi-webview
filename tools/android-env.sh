#!/usr/bin/env bash
# Android toolchain for mwi-shell.
# Usage: source tools/android-env.sh
#
# Caller-provided values win (JAVA_HOME, ANDROID_HOME, ANDROID_SDK_ROOT,
# ANDROID_AVD_HOME, ANDROID_USER_HOME, GRADLE_USER_HOME, GRADLE_HOME, MWI_AVD).
# Paths from the original development machine are used only as fallbacks and
# only when they exist. New-machine prerequisites: see docs/CONTINUE.md.

# JDK 17+ (original machine: Corretto 21; Java sources compile at level 17).
if [ -z "${JAVA_HOME:-}" ]; then
  for _mwi_jdk in \
    "/Users/lz/Library/Java/JavaVirtualMachines/corretto-21.0.12/Contents/Home" \
    "/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home"
  do
    if [ -d "$_mwi_jdk" ]; then
      JAVA_HOME="$_mwi_jdk"
      break
    fi
  done
  unset _mwi_jdk
fi
if [ -n "${JAVA_HOME:-}" ] && [ ! -d "$JAVA_HOME" ]; then
  echo "mwi-shell: JAVA_HOME does not exist: $JAVA_HOME" >&2
  echo "mwi-shell: set JAVA_HOME to a JDK 17+ installation (see docs/CONTINUE.md)." >&2
  return 1
fi
if [ -z "${JAVA_HOME:-}" ]; then
  if command -v java >/dev/null 2>&1; then
    echo "mwi-shell: JAVA_HOME is not set; using java from PATH (JDK 17+ required)." >&2
  else
    echo "mwi-shell: JAVA_HOME is not set and java was not found." >&2
    echo "mwi-shell: install JDK 17+ and set JAVA_HOME (see docs/CONTINUE.md)." >&2
    return 1
  fi
fi

# Android SDK: platform 35, build-tools 35.0.0, platform-tools.
if [ -z "${ANDROID_HOME:-}" ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  ANDROID_HOME="$ANDROID_SDK_ROOT"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "${HOME:-}/Library/Android/sdk" ]; then
  ANDROID_HOME="$HOME/Library/Android/sdk"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "/Users/lz/Desktop/lgz/android-sdk" ]; then
  ANDROID_HOME="/Users/lz/Desktop/lgz/android-sdk"
fi
if [ -z "${ANDROID_HOME:-}" ]; then
  echo "mwi-shell: Android SDK not found. Set ANDROID_HOME (or ANDROID_SDK_ROOT) to an Android SDK with" >&2
  echo "mwi-shell: platform 35, build-tools 35.0.0 and platform-tools; see docs/CONTINUE.md." >&2
  return 1
fi
if [ ! -d "$ANDROID_HOME" ]; then
  echo "mwi-shell: ANDROID_HOME does not exist: $ANDROID_HOME" >&2
  echo "mwi-shell: set ANDROID_HOME (or ANDROID_SDK_ROOT) to an Android SDK; see docs/CONTINUE.md." >&2
  return 1
fi
_mwi_missing_sdk=""
for _mwi_part in platforms/android-35 build-tools/35.0.0 platform-tools; do
  if [ ! -d "$ANDROID_HOME/$_mwi_part" ]; then
    _mwi_missing_sdk="${_mwi_missing_sdk:+$_mwi_missing_sdk, }$_mwi_part"
  fi
done
if [ -n "$_mwi_missing_sdk" ]; then
  echo "mwi-shell: Android SDK at $ANDROID_HOME is missing: $_mwi_missing_sdk" >&2
  echo "mwi-shell: install those packages with sdkmanager (see docs/CONTINUE.md), or set ANDROID_HOME to a complete SDK." >&2
  unset _mwi_part _mwi_missing_sdk
  return 1
fi
unset _mwi_part _mwi_missing_sdk
export ANDROID_HOME
if [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  ANDROID_SDK_ROOT="$ANDROID_HOME"
fi
export ANDROID_SDK_ROOT

# Optional caches/locations from the original machine. Leave them unset on
# other machines so each tool uses its own default (~/.gradle, ~/.android, ...).
if [ -z "${ANDROID_AVD_HOME:-}" ] && [ -d "/Users/lz/Desktop/lgz/avd" ]; then
  ANDROID_AVD_HOME="/Users/lz/Desktop/lgz/avd"
fi
if [ -z "${ANDROID_USER_HOME:-}" ] && [ -d "/Users/lz/Desktop/lgz/android-user-home" ]; then
  ANDROID_USER_HOME="/Users/lz/Desktop/lgz/android-user-home"
fi
if [ -z "${GRADLE_USER_HOME:-}" ] && [ -d "/Users/lz/Desktop/lgz/gradle-home" ]; then
  GRADLE_USER_HOME="/Users/lz/Desktop/lgz/gradle-home"
fi
if [ -z "${GRADLE_HOME:-}" ] && [ -d "/Users/lz/Desktop/lgz/gradle-8.9" ]; then
  GRADLE_HOME="/Users/lz/Desktop/lgz/gradle-8.9"
fi
if [ -n "${JAVA_HOME:-}" ]; then export JAVA_HOME; fi
if [ -n "${ANDROID_AVD_HOME:-}" ]; then export ANDROID_AVD_HOME; fi
if [ -n "${ANDROID_USER_HOME:-}" ]; then export ANDROID_USER_HOME; fi
if [ -n "${GRADLE_USER_HOME:-}" ]; then export GRADLE_USER_HOME; fi
if [ -n "${GRADLE_HOME:-}" ]; then export GRADLE_HOME; fi

_mwi_prepend_path() {
  if [ -d "$1" ]; then
    case ":$PATH:" in
      *":$1:"*) ;;
      *) PATH="$1:$PATH" ;;
    esac
  fi
}
if [ -n "${JAVA_HOME:-}" ]; then _mwi_prepend_path "$JAVA_HOME/bin"; fi
_mwi_prepend_path "$ANDROID_HOME/cmdline-tools/latest/bin"
_mwi_prepend_path "$ANDROID_HOME/platform-tools"
_mwi_prepend_path "$ANDROID_HOME/emulator"
if [ -n "${GRADLE_HOME:-}" ]; then _mwi_prepend_path "$GRADLE_HOME/bin"; fi
unset -f _mwi_prepend_path
export PATH

# Default AVD name; create it as described in docs/EMULATOR.md or override MWI_AVD.
export MWI_AVD="${MWI_AVD:-mwi_api35}"
