#!/usr/bin/env bash
# Same public SDK pin as fetch-ohos-sdk.sh; build needs the complete Linux
# component set, not merely the existing stand-alone checker components.
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
archive="$ROOT/ohos-sdk-26.tar.gz"
url=https://mirrors.huaweicloud.com/openharmony/os/7.0-Release/ohos-sdk-windows_linux-public.tar.gz
sha=130a438cbcddd46a2a5b09ee9925339cddf4cca99223329b860f96a5c72f338f
if [[ ! -f "$archive" ]]; then
  curl -fsSL --retry 2 --retry-delay 5 --connect-timeout 30 --max-time 1800 "$url" -o "$archive.part"
  if ! printf '%s  %s\n' "$sha" "$archive.part" | sha256sum --check; then rm -f "$archive.part"; exit 1; fi
  mv "$archive.part" "$archive"
fi
printf '%s  %s\n' "$sha" "$archive" | sha256sum --check
work="$(mktemp -d "$ROOT/sdk-extract.XXXXXX")"
trap 'rm -rf "$work"' EXIT
tar xzf "$archive" -C "$work" --wildcards \
  'ohos-sdk/linux/ets-linux-x64-26.0.0.38-Beta.zip' \
  'ohos-sdk/linux/js-linux-x64-26.0.0.38-Beta.zip' \
  'ohos-sdk/linux/native-linux-x64-26.0.0.38-Beta.zip' \
  'ohos-sdk/linux/toolchains-linux-x64-26.0.0.38-Beta.zip'
rm -f "$archive"
mkdir -p "$ROOT/sdk/linux/26"
for package in "$work"/ohos-sdk/linux/*.zip; do
  unzip -q -o "$package" -d "$ROOT/sdk/linux/26"
done
test -f "$ROOT/sdk/linux/26/ets/oh-uni-package.json"
test -x "$ROOT/sdk/linux/26/toolchains/restool"
test -x "$ROOT/sdk/linux/26/toolchains/hdc"
echo "OpenHarmony SDK API 26.0.0.38-Beta archive verified"
