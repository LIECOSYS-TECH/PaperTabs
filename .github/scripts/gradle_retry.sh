#!/usr/bin/env bash
# Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
set -uo pipefail

LOG="$(mktemp)"
trap 'rm -f "$LOG"' EXIT
COPY="$(cd "$(dirname "$0")" && pwd)/mirror.init.gradle"
REFUSED='Received status code (429|500|502|503|504) from server|Could not (GET|HEAD) .*(429|50[0234])|Read timed out|Connection reset|[Cc]onnect timed out|UnknownHostException|Remote host terminated the handshake|Server returned HTTP response code: (429|50[0234])|could not resolve plugin artifact'
SOURCE=()
PAUSES=(10 60 120)

for ATTEMPT in 1 2 3 4; do
  ./gradlew ${SOURCE[@]+"${SOURCE[@]}"} "$@" 2>&1 | tee "$LOG"
  STATUS=${PIPESTATUS[0]}
  if [ "$STATUS" = 0 ]; then exit 0; fi
  if [ "$ATTEMPT" = 4 ] || ! grep -qE "$REFUSED" "$LOG"; then exit "$STATUS"; fi
  if [ ${#SOURCE[@]} = 0 ]; then
    SOURCE=(-I "$COPY")
    NEXT="Google's copy of Maven Central"
  else
    SOURCE=()
    NEXT="Maven Central"
  fi
  PAUSE=${RETRY_PAUSE:-${PAUSES[ATTEMPT - 1]}}
  echo "A download was refused. Attempt $((ATTEMPT + 1)) of 4 starts in $PAUSE seconds, with $NEXT."
  sleep "$PAUSE"
done
