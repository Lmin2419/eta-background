#!/usr/bin/env bash
# 试一试（40 号工单第 1 步）：编出模拟器用的两个安装包。
# 模拟器是 x86_64，手机用的库是 arm64，所以这里另编一份 x86_64 的库，只放进一次性目录，不进仓库、不进交付包。
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
PROJECT="$(cd "$(dirname "$0")/../.." && pwd)"
REPO="$(git -C "$PROJECT" rev-parse --show-toplevel)"
SDK="$ROOT/sdk/linux/26.0.0"
export PATH="$ROOT/node/bin:$PATH" OHOS_BASE_SDK_HOME="$ROOT/sdk/linux" ONIRO_SDK_ROOT_DIR="$ROOT/sdk"
export ONIRO_HDC="$SDK/toolchains/hdc"
cli="$ROOT/cli/node_modules/.bin/oniro-app"
mkdir -p "$ROOT/report"

copy() { # 源目录 目标目录
  test ! -e "$2"; mkdir -p "$2"
  git -C "$REPO" archive "HEAD:$1" | tar xf - -C "$2"
  ln -s "$ROOT/hvigor/node_modules" "$2/node_modules"
  # 公开 SDK 的模拟器设备类型叫 default，只改一次性副本。
  sed -i 's/"phone",/"default",/' "$2/entry/src/main/module.json5"
}
hap() { # 工程目录 模块目标 输出 签名参数…
  local dir="$1" target="$2" out="$3"; shift 3
  (cd "$dir" && node "$ROOT/hvigor/node_modules/@ohos/hvigor/bin/hvigor.js" --mode module \
    -p product=emulator -p module="entry@$target" assembleHap --no-daemon --stacktrace) 2>&1 | tee "$ROOT/report/build-$(basename "$dir").log"
  "$cli" sign --hap "$dir/entry/build/emulator/outputs/$target/entry-$target-unsigned.hap" --out "$out" "$@"
  test -s "$out"
}

copy harmony-agent "$ROOT/main"
python3 "$PROJECT/scripts/pang-ci/native/overlay.py" --services "$ROOT/main"
# 只有这份一次性的包带示例模型（指向本机假服务），好让它真的操作一次模拟器。
cp "$PROJECT/scripts/pang-ci/PhoneChatProduct.ets" "$ROOT/main/entry/src/main/ets/platform/ChatProduct.ets"
copy harmony-agent/probes/float-ball "$ROOT/ball"

bash "$PROJECT/scripts/pang-ci/x86-lib.sh"
mkdir -p "$ROOT/main/entry/libs/x86_64"
cp "$ROOT/x86/libagent_hdc.so" "$ROOT/main/entry/libs/x86_64/"

hap "$ROOT/main" emulator "$ROOT/trial-main.hap" --apl normal --app-privilege-capabilities AllowAppUsePrivilegeExtension
# 闪控球：先用普通签名装（看系统原话），再用带许可的开发签名装（看代码本身能不能用）。
hap "$ROOT/ball" default "$ROOT/trial-ball-normal.hap" --apl normal
"$cli" sign --hap "$ROOT/ball/entry/build/emulator/outputs/default/entry-default-unsigned.hap" --out "$ROOT/trial-ball-allowed.hap" \
  --apl normal --acls ohos.permission.USE_FLOAT_BALL
