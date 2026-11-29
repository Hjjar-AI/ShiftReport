#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
    platform-and-build-tools|build-tools) ;;
    *) exit 2 ;;
esac

platform="$ANDROID_HOME/platforms/android-34"
tools="$ANDROID_HOME/build-tools/34.0.0"
missing=()
if [[ "$1" == platform-and-build-tools ]]; then
    if ! [[ -s "$platform/android.jar" ]] ||
       ! grep -Fqs 'path="platforms;android-34"' "$platform/package.xml"; then
        missing+=("platforms;android-34")
    fi
fi
if ! [[ -x "$tools/aapt" && -x "$tools/aapt2" && -x "$tools/d8" &&
        -x "$tools/apksigner" && -x "$tools/zipalign" ]] ||
   ! grep -Fqs 'path="build-tools;34.0.0"' "$tools/package.xml"; then
    missing+=("build-tools;34.0.0")
fi
if (( ${#missing[@]} )); then
    printf 'Installing missing SDK packages: %s\n' "${missing[*]}"
    "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "${missing[@]}"
else
    printf 'Using verified installed Android SDK packages.\n'
fi
