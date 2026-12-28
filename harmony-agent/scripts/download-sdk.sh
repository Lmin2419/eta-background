#!/usr/bin/env bash
# Only download bytes. Each installer checks its pinned SHA-256 before use.
set -euo pipefail
URL="${1:?missing download URL}"
ARCHIVE="${2:?missing temporary archive}"
stall_limit="${3:?missing maximum consecutive failures without progress}"
stalls=0
highest=0
# The mirror sometimes closes multiple connections during one 3.4 GB
# download. Count consecutive stalls separately from successful partial
# transfers. Retain the HAP installer's outer wall-clock deadline.
for ((attempt=1; attempt<=16; attempt++)); do
  if curl -fsSL --connect-timeout 30 --max-time 900 --speed-limit 1024 --speed-time 60 \
    --continue-at - --output "$ARCHIVE" "$URL"; then
    exit 0
  else
    rc=$?
  fi
  case "$rc" in
    33) rm -f "$ARCHIVE" ;; # Mirror did not accept a Range request.
    5|6|7|16|18|22|28|35|52|55|56|92) ;;
    *) exit "$rc" ;;
  esac
  bytes=0
  if [[ -f "$ARCHIVE" ]]; then bytes=$(stat -c %s "$ARCHIVE"); fi
  if (( bytes > highest )); then
    highest=$bytes
    stalls=0
  else
    stalls=$((stalls + 1))
  fi
  echo "SDK transfer interrupted (curl $rc) after $bytes bytes, attempt $attempt, stalls $stalls" >&2
  if (( stalls >= stall_limit || attempt == 16 )); then exit "$rc"; fi
  sleep 5
done
exit 1
