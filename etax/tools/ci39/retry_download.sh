#!/usr/bin/env bash
# Only wrap dependency acquisition, never compilation, tests or instrumentation.
set -euo pipefail
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
    set +e
    "$@" 2>&1 | tee "$log"
    code=${PIPESTATUS[0]}
    set -e
    (( code == 0 )) && exit 0
    # A checksum mismatch, verification failure or ordinary Gradle configuration
    # error is not a transient network failure and must stop immediately.
    if grep -Eqi 'checksum.*(mismatch|failed|unexpected)|dependency verification failed|unexpected plugin checksum' "$log" ||
        ! grep -Eqi '429|403 Forbidden|HTTP[^0-9]*403|status code 403|timed out|connection (reset|refused)|temporary failure|Could not resolve host|502 Bad Gateway|503 Service Unavailable|504 Gateway Time' "$log"; then
        exit "$code"
    fi
    (( attempt < 3 )) || exit "$code"
    delay=$((attempt * attempt * 15))
    echo "::warning::Dependency acquisition attempt $attempt failed; retry in ${delay}s"
    sleep "$delay"
done
