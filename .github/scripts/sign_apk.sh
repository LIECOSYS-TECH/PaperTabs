#!/usr/bin/env bash
# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
set -euo pipefail

UNSIGNED=$1
SIGNED=$2
TOOLS=$(bash "$(dirname "$0")/android_sdk.sh" tools-dir)
KEYSTORE="$RUNNER_TEMP/papertabs-release.jks"

if [ -z "${EXPECTED_CERT_SHA256:-}" ]; then
  echo "::error::Set the SIGNING_CERT_SHA256 variable. Without it, nothing can tell whether the right key signed the APK."
  exit 1
fi
if [ -z "${SIGNING_KEYSTORE_BASE64:-}" ] || [ -z "${SIGNING_STORE_PASSWORD:-}" ] || [ -z "${SIGNING_KEY_ALIAS:-}" ]; then
  echo "::error::The signing secrets are missing: SIGNING_KEYSTORE_BASE64, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD."
  exit 1
fi
export SIGNING_KEY_PASSWORD="${SIGNING_KEY_PASSWORD:-$SIGNING_STORE_PASSWORD}"

umask 077
trap 'shred -u -z "$KEYSTORE" 2> /dev/null || rm -f "$KEYSTORE"' EXIT
printf '%s' "$SIGNING_KEYSTORE_BASE64" | base64 --decode > "$KEYSTORE"
unset SIGNING_KEYSTORE_BASE64

"$TOOLS/zipalign" -c -P 16 4 "$UNSIGNED"
"$TOOLS/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias "$SIGNING_KEY_ALIAS" \
  --ks-pass env:SIGNING_STORE_PASSWORD --key-pass env:SIGNING_KEY_PASSWORD \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
  --in "$UNSIGNED" --out "$SIGNED"

REPORT=$("$TOOLS/apksigner" verify --min-sdk-version 24 --verbose --print-certs "$SIGNED")
echo "$REPORT"
for SCHEME in v2 v3; do
  if ! grep -qE "^Verified using $SCHEME scheme .*: true$" <<< "$REPORT"; then
    echo "::error::The APK has no $SCHEME signature."
    exit 1
  fi
done
CERTS=$(sed -nE 's/^.*certificate SHA-256 digest: ([0-9a-f]{64})$/\1/p' <<< "$REPORT" | sort -u)
if [ "$CERTS" != "$EXPECTED_CERT_SHA256" ]; then
  echo "::error::The APK is signed with an unexpected key: $CERTS"
  exit 1
fi
