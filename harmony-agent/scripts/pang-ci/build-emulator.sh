#!/usr/bin/env bash
# Use a disposable copy, and only normal public development signing for Oniro.
set -euo pipefail
: "${PANG_CI_ROOT:?}"
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
PROJECT="$(cd "$(dirname "$0")/../.." && pwd)"
WORK="$ROOT/project"
mkdir -p "$ROOT/report"
test ! -e "$WORK"
mkdir -p "$WORK"
# Source is tracked code only; the temporary copy never changes the checkout.
REPO="$(git -C "$PROJECT" rev-parse --show-toplevel)"
git -C "$REPO" archive HEAD:harmony-agent | tar xf - -C "$WORK"
test -f "$WORK/build-profile.json5" && test -f "$WORK/entry/hvigorfile.ts"
export PATH="$ROOT/node/bin:$PATH"
# Stage only the bounded chat-product shim through the shared, checked source
# mapping used by standalone checks. The real default source remains intact.
shim="$PROJECT/entry/src/emulator/ets/platform/ChatProduct.ets"
fixture="$PROJECT/entry/src/emulator/ets/platform/SyntheticChatFixture.ts"
if [[ -e "$shim" || -e "$fixture" ]]; then
  test -f "$shim"
  test -f "$fixture"
  main_shim="$PROJECT/entry/src/main/ets/platform/ChatProduct.ets"
  test -f "$main_shim"
  before="$(sha256sum "$main_shim" | cut -d' ' -f1)"
  test ! -e "$PROJECT/entry/src/main/ets/platform/SyntheticChatFixture.ts"
  node -e 'Promise.resolve(require(process.argv[1]).stageEmulatorChatProduct(process.argv[2], process.argv[3])).catch(e => { console.error(e); process.exitCode = 1; })' \
    "$PROJECT/scripts/target-source-stage.cjs" "$PROJECT" "$WORK"
  test "$before" = "$(sha256sum "$main_shim" | cut -d' ' -f1)"
  test ! -e "$PROJECT/entry/src/main/ets/platform/SyntheticChatFixture.ts"
  test -f "$WORK/entry/src/main/ets/platform/ChatProduct.ets"
  test -f "$WORK/entry/src/main/ets/platform/SyntheticChatFixture.ts"
  test ! -e "$WORK/entry/src/emulator/ets/platform/ChatProduct.ets"
  test ! -e "$WORK/entry/src/emulator/ets/platform/SyntheticChatFixture.ts"
  grep -Fq 'PANG SYNTHETIC FIXTURE' "$WORK/entry/src/main/ets/platform/SyntheticChatFixture.ts"
  printf 'emulator_chat_staged=true\nsource_sha=%s\ndefault_shim_unchanged=true\n' "$(git -C "$REPO" rev-parse HEAD)" > "$ROOT/report/chat-product-stage.txt"
fi
# This is the official OpenHarmony device category, not a syscap override.
python3 "$PROJECT/scripts/pang-ci/prepare-emulator-manifest.py"
export OHOS_BASE_SDK_HOME="$ROOT/sdk/linux"
export ONIRO_SDK_ROOT_DIR="$ROOT/sdk"
export ONIRO_HDC="$ROOT/sdk/linux/26.0.0/toolchains/hdc"
ln -s "$ROOT/hvigor/node_modules" "$WORK/node_modules"
cd "$WORK"
# Profiles are strict JSON in this project. Reject nonempty production signing.
node -e 'const j=JSON.parse(require("fs").readFileSync("build-profile.json5")); if(j.app.signingConfigs.length) process.exit(1); if(j.app.products.find(x=>x.name==="default").runtimeOS!=="HarmonyOS") process.exit(1); if(j.app.products.find(x=>x.name==="emulator").runtimeOS!=="OpenHarmony") process.exit(1)'
node "$ROOT/hvigor/node_modules/@ohos/hvigor/bin/hvigor.js" --mode module \
  -p product=emulator -p module=entry@emulator assembleHap --no-daemon --stacktrace \
  2>&1 | tee "$ROOT/report/build.log"
# Never select an arbitrary HAP or alter privilege requests to get install to pass.
mapfile -t hap < <(find entry/build/emulator/outputs/emulator -maxdepth 1 -type f -name '*-unsigned.hap' -print)
[[ "${#hap[@]}" = 1 ]]
"$ROOT/cli/node_modules/.bin/oniro-app" sign --hap "${hap[0]}" \
  --out "$ROOT/emulator-test.hap" --product emulator --apl normal
test -s "$ROOT/emulator-test.hap"
sha256sum "$ROOT/emulator-test.hap" > "$ROOT/report/emulator-hap.sha256"
echo "Public normal development test HAP built; not a phone deliverable."
