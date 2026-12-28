#!/usr/bin/env bash
# Download the ArkTS (ets) and toolchains components of the public OpenHarmony 7.0 Release SDK, API 26.
# No Huawei account is needed. The archive is verified against a pinned SHA-256 before use.
#
#   bash scripts/fetch-ohos-sdk.sh [--with-previewer] [--with-native] [target-dir]   default: ~/.cache/ohos-sdk-26
#   export OHOS_SDK_ETS=<target-dir>/ets && npm run check:ets && npm run check:res
#
# Only the two Linux zips (ets for the ArkTS checker, toolchains for restool) are extracted from the
# 3.4 GB archive after verification. The temporary archive is removed on exit. --with-previewer keeps the Linux
# Previewer used by the UI tests (scripts/ui-preview); --with-native keeps the native toolchain (clang for
# aarch64-linux-ohos, sysroot, CMake toolchain file) used by scripts/build-native-ohos.sh. Same download.
set -euo pipefail

URL="https://mirrors.huaweicloud.com/openharmony/os/7.0-Release/ohos-sdk-windows_linux-public.tar.gz"
SHA256="130a438cbcddd46a2a5b09ee9925339cddf4cca99223329b860f96a5c72f338f"
ETS_MEMBER="ohos-sdk/linux/ets-linux-x64-26.0.0.38-Beta.zip"
TOOLS_MEMBER="ohos-sdk/linux/toolchains-linux-x64-26.0.0.38-Beta.zip"
PREVIEWER_MEMBER="ohos-sdk/linux/previewer-linux-x64-26.0.0.38-Beta.zip"
NATIVE_MEMBER="ohos-sdk/linux/native-linux-x64-26.0.0.38-Beta.zip"
WITH_PREVIEWER=0
WITH_NATIVE=0
while [ "${1:-}" = "--with-previewer" ] || [ "${1:-}" = "--with-native" ]; do
  [ "$1" = "--with-previewer" ] && WITH_PREVIEWER=1
  [ "$1" = "--with-native" ] && WITH_NATIVE=1
  shift
done
TARGET="${1:-${HOME}/.cache/ohos-sdk-26}"

if [ -f "$TARGET/ets/oh-uni-package.json" ] && [ -x "$TARGET/toolchains/restool" ] && { [ "$WITH_PREVIEWER" = 0 ] || [ -x "$TARGET/previewer/common/bin/Previewer" ]; } \
   && { [ "$WITH_NATIVE" = 0 ] || [ -f "$TARGET/native/build/cmake/ohos.toolchain.cmake" ]; }; then
  echo "SDK already present: $TARGET/ets"
  exit 0
fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
echo "Downloading $URL (3.4 GB, only the ArkTS and toolchains parts are kept)…"
# curl cannot resume a pipe. Retain only this invocation's partial file,
# resume interrupted reads, and verify the whole pinned archive before tar.
ARCHIVE="$WORK/sdk.tar.gz"
for attempt in 1 2 3 4; do
  if curl -fsSL --connect-timeout 30 --max-time 900 --continue-at - --output "$ARCHIVE" "$URL"; then
    break
  else
    rc=$?
  fi
  if [ "$attempt" = 4 ]; then exit "$rc"; fi
  case "$rc" in
    33) rm -f "$ARCHIVE" ;; # Mirror did not accept a Range request.
    5|6|7|16|18|22|28|35|52|55|56|92) ;;
    *) exit "$rc" ;;
  esac
  echo "SDK transfer interrupted (curl $rc), retrying after attempt $attempt" >&2
  sleep 5
done
ACTUAL="$(sha256sum "$ARCHIVE" | cut -d' ' -f1)"
if [ "$ACTUAL" != "$SHA256" ]; then
  echo "SHA-256 mismatch: expected $SHA256, got $ACTUAL" >&2
  exit 1
fi
tar xzf "$ARCHIVE" -C "$WORK" "$ETS_MEMBER" "$TOOLS_MEMBER" $([ "$WITH_PREVIEWER" = 1 ] && echo "$PREVIEWER_MEMBER") $([ "$WITH_NATIVE" = 1 ] && echo "$NATIVE_MEMBER")
mkdir -p "$TARGET"
unzip -q -o "$WORK/$ETS_MEMBER" -d "$TARGET"
unzip -q -o "$WORK/$TOOLS_MEMBER" -d "$TARGET"
if [ "$WITH_PREVIEWER" = 1 ]; then unzip -q -o "$WORK/$PREVIEWER_MEMBER" -d "$TARGET"; fi
if [ "$WITH_NATIVE" = 1 ]; then unzip -q -o "$WORK/$NATIVE_MEMBER" -d "$TARGET"; fi
echo "SDK ready: $TARGET/ets (API $(node -p "require('$TARGET/ets/oh-uni-package.json').apiVersion"))"
