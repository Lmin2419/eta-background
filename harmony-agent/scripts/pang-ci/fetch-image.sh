#!/usr/bin/env bash
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
archive="$ROOT/oniro-v7.0.7-x86_64.zip"
url=https://github.com/eclipse-oniro4openharmony/device_board_oniro/releases/download/v7.0.7/oniro_emulator.zip
sha=35ffe1c830e4e6bbdf9908a5c61c4a9df074b9c71da200b7c912ba7ced903b56
if [[ ! -f "$archive" ]]; then
  curl -fsSL --retry 2 --retry-delay 5 --connect-timeout 30 --max-time 1800 "$url" -o "$archive.part"
  if ! printf '%s  %s\n' "$sha" "$archive.part" | sha256sum --check; then rm -f "$archive.part"; exit 1; fi
  mv "$archive.part" "$archive"
fi
printf '%s  %s\n' "$sha" "$archive" | sha256sum --check
mkdir -p "$ROOT/image"
unzip -q -o "$archive" -d "$ROOT/image"
rm -f "$archive"
mapfile -t launcher < <(find "$ROOT/image" -type f -name run.sh)
[[ "${#launcher[@]}" = 1 ]]
printf '%s\n' "${launcher[0]}" > "$ROOT/launcher-path"
