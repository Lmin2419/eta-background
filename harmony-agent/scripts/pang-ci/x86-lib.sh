#!/usr/bin/env bash
# 模拟器是 x86_64，手机用的库是 arm64：另编一份 x86_64 的，只放一次性目录，有缓存就不重编。
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
REPO="$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
SDK="$ROOT/sdk/linux/26.0.0"
if [[ ! -s "$ROOT/x86/libagent_hdc.so" ]]; then
  work="$ROOT/native"; rm -rf "$work"; mkdir -p "$work" "$ROOT/x86"
  git -C "$REPO" archive HEAD:harmony-agent scripts entry/src/main/cpp | tar xf - -C "$work"
  sed -i 's/aarch64-linux-ohos/x86_64-linux-ohos/g; s/linux-aarch64 no-shared/linux-x86_64 no-shared/; s/OHOS_ARCH=arm64-v8a/OHOS_ARCH=x86_64/; s#libs/arm64-v8a#libs/x86_64#; s#native-build/arm64-v8a#native-build/x86_64#; s/AArch64/X86-64/g' "$work/scripts/build-native-ohos.sh"
  OHOS_SDK_NATIVE="$SDK/native" bash "$work/scripts/build-native-ohos.sh"
  cp "$work/entry/libs/x86_64/libagent_hdc.so" "$ROOT/x86/"
fi
