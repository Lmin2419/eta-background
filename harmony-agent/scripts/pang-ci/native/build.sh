#!/usr/bin/env bash
# 原生验收用的安装包：产品代码原样，只在一次性目录里加「示例模型 + 界面树」，并带上各线的 Preview 部件页。
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(git -C "$HERE" rev-parse --show-toplevel)"
SDK="$ROOT/sdk/linux/26.0.0"
export PATH="$ROOT/node/bin:$PATH" OHOS_BASE_SDK_HOME="$ROOT/sdk/linux" ONIRO_SDK_ROOT_DIR="$ROOT/sdk" ONIRO_HDC="$SDK/toolchains/hdc"
app="$ROOT/native-app"
test ! -e "$app"; mkdir -p "$app" "$ROOT/report"
git -C "$REPO" archive HEAD:harmony-agent | tar xf - -C "$app"
ln -s "$ROOT/hvigor/node_modules" "$app/node_modules"
python3 -B "$HERE/overlay.py" "$app" "$HERE/overlay"
bash "$HERE/../x86-lib.sh"
mkdir -p "$app/entry/libs/x86_64"
cp "$ROOT/x86/libagent_hdc.so" "$app/entry/libs/x86_64/"
(cd "$app" && node "$ROOT/hvigor/node_modules/@ohos/hvigor/bin/hvigor.js" --mode module \
  -p product=emulator -p module=entry@emulator assembleHap --no-daemon --stacktrace) 2>&1 | tee "$ROOT/report/build.log"
"$ROOT/cli/node_modules/.bin/oniro-app" sign --hap "$app/entry/build/emulator/outputs/emulator/entry-emulator-unsigned.hap" \
  --out "$ROOT/pang-native.hap" --apl normal --app-privilege-capabilities AllowAppUsePrivilegeExtension
test -s "$ROOT/pang-native.hap"
