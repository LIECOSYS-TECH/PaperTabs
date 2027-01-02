#!/usr/bin/env bash
# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
set -euo pipefail
export LC_ALL=C

APK=$1
AAPT2="$(bash "$(dirname "$0")/android_sdk.sh" tools-dir)/aapt2"
ALLOWED="android.permission.FOREGROUND_SERVICE
android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK
android.permission.FOREGROUND_SERVICE_MICROPHONE
android.permission.HIDE_OVERLAY_WINDOWS
android.permission.MODIFY_AUDIO_SETTINGS
android.permission.POST_NOTIFICATIONS
android.permission.RECEIVE_BOOT_COMPLETED
android.permission.RECORD_AUDIO
android.permission.USE_BIOMETRIC
android.permission.USE_EXACT_ALARM
android.permission.USE_FINGERPRINT
android.permission.WAKE_LOCK
xyz.liecosys.papertabs.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

ASKED=$("$AAPT2" dump permissions "$APK" | sed -nE "s/^uses-permission[^:]*: name='([^']+)'.*$/\1/p" | sort -u)
if [ -z "$ASKED" ]; then
  echo "::error::Could not read the permissions of the APK."
  exit 1
fi
echo "$ASKED"
EXTRA=$(comm -23 <(echo "$ASKED") <(echo "$ALLOWED" | sort -u))
if [ -n "$EXTRA" ]; then
  echo "::error::The APK asks for permissions that are not on the list in check_apk.sh: $(echo "$EXTRA" | tr '\n' ' ')"
  exit 1
fi

MIN_SDK=$("$AAPT2" dump badging "$APK" | sed -nE "s/^(min)?[sS]dkVersion:'([0-9]+)'$/\2/p" | sed -n 1p)
if [ "$MIN_SDK" != "33" ]; then
  echo "::error::The APK's minSdkVersion is '$MIN_SDK', expected 33 (Android 13)."
  exit 1
fi
