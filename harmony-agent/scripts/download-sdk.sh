#!/usr/bin/env bash
# Only download bytes. Each installer must check its pinned SHA-256 before use.
set -euo pipefail
URL="${1:?missing download URL}"
ARCHIVE="${2:?missing temporary archive}"
attempts="${3:?missing maximum number of attempts}"
for ((attempt=1; attempt<=attempts; attempt++)); do
  if curl -fsSL --connect-timeout 30 --max-time 900 --continue-at - --output "$ARCHIVE" "$URL"; then
    exit 0
  else
    rc=$?
  fi
  if [ "$attempt" -eq "$attempts" ]; then exit "$rc"; fi
  case "$rc" in
    33) rm -f "$ARCHIVE" ;; # Mirror did not accept a Range request.
    5|6|7|16|18|22|28|35|52|55|56|92) ;;
    *) exit "$rc" ;;
  esac
  echo "SDK transfer interrupted (curl $rc), retrying after attempt $attempt" >&2
  sleep 5
done
exit 1
