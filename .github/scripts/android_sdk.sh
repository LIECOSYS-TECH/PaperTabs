#!/usr/bin/env bash
# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
set -euo pipefail

GRADLE_FILE=app/build.gradle.kts
BUILD_TOOLS=$(sed -nE 's/^ *buildToolsVersion = "([0-9.]+)"$/\1/p' "$GRADLE_FILE")
MAJOR=$(sed -nE 's/^ *version = release\(([0-9]+)\).*$/\1/p' "$GRADLE_FILE")
MINOR=$(sed -nE 's/^ *minorApiLevel = ([0-9]+)$/\1/p' "$GRADLE_FILE")
if [ -z "$BUILD_TOOLS" ] || [ -z "$MAJOR" ] || [ -z "$MINOR" ]; then
  echo "::error::Could not read the Android SDK versions from $GRADLE_FILE."
  exit 1
fi
PLATFORM="android-$MAJOR.$MINOR"

case "${1:-}" in
  versions)
    echo "build_tools=$BUILD_TOOLS"
    echo "platform=$PLATFORM"
    ;;
  install)
    SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    if [ "${2:-}" = "--fresh" ]; then
      rm -rf "$ANDROID_HOME/build-tools/$BUILD_TOOLS" "$ANDROID_HOME/platforms/$PLATFORM"
    fi
    set +o pipefail
    yes | "$SDKMANAGER" --licenses > /dev/null
    set -o pipefail
    for ATTEMPT in 1 2 3; do
      if "$SDKMANAGER" --install "build-tools;$BUILD_TOOLS" "platforms;$PLATFORM" > /dev/null; then break; fi
      if [ "$ATTEMPT" = 3 ]; then
        echo "::error::The Android SDK could not be downloaded."
        exit 1
      fi
      echo "The Android SDK could not be downloaded. Attempt $((ATTEMPT + 1)) of 3 starts in $((ATTEMPT * ${RETRY_PAUSE:-30})) seconds."
      sleep $((ATTEMPT * ${RETRY_PAUSE:-30}))
    done
    test -x "$ANDROID_HOME/build-tools/$BUILD_TOOLS/aapt2"
    echo "Android SDK ready: $PLATFORM, build-tools $BUILD_TOOLS"
    ;;
  tools-dir)
    echo "$ANDROID_HOME/build-tools/$BUILD_TOOLS"
    ;;
  *)
    echo "Usage: android_sdk.sh versions | install [--fresh] | tools-dir"
    exit 2
    ;;
esac
