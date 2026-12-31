#!/usr/bin/env bash
# 在一次性的隔离模拟器里，用真的安装包把「试一试」和闪控球从头点到尾。
set -euo pipefail
: "${PANG_CI_ROOT:?}"
[[ "${GITHUB_ACTIONS:-}" == true ]]
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
HERE="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$ROOT/report"
launcher="$(cat "$ROOT/launcher-path")"
[[ -f "$launcher" ]]
ns=pang-trial
runner="$(id -un)"
sudo ip netns add "$ns"
trap 'sudo ip netns pids "$ns" | xargs -r sudo kill -TERM; sudo ip netns del "$ns"' EXIT
# 命名空间里只有回环，没有外网，外面也连不进来。
sudo ip netns exec "$ns" ip link set lo up
run_local() { sudo ip netns exec "$ns" sudo -u "$runner" env HOME="$HOME" PATH="$ROOT/node/bin:$PATH" HDC="$ROOT/sdk/linux/26.0.0/toolchains/hdc" "$@"; }
(cd "$(dirname "$launcher")" && run_local bash "$launcher" --headless --audio none -a kvm) > "$ROOT/report/emulator.log" 2>&1 &
run_local python3 "$HERE/phone_model.py" 18081 > "$ROOT/report/phone-model.log" 2>&1 &
run_local python3 "$HERE/trial-drive.py" "$ROOT"
