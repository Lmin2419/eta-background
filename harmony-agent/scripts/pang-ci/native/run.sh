#!/usr/bin/env bash
# 在隔离的一次性模拟器里跑一组场景：$RUNS = {"宽x高":["场景",…]}。命名空间里只有回环，没有外网。
set -euo pipefail
: "${PANG_CI_ROOT:?}" "${RUNS:?}"
[[ "${GITHUB_ACTIONS:-}" == true ]]
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
HERE="$(cd "$(dirname "$0")" && pwd)"
PROJECT="$(cd "$HERE/../../.." && pwd)"
mkdir -p "$ROOT/report"
launcher="$(cat "$ROOT/launcher-path")"
[[ -f "$launcher" ]]
ns=pang-native
runner="$(id -un)"
sudo ip netns add "$ns"
trap 'sudo ip netns pids "$ns" | xargs -r sudo kill -TERM; sudo ip netns del "$ns"' EXIT
sudo ip netns exec "$ns" ip link set lo up
inside() { sudo ip netns exec "$ns" sudo -u "$runner" env HOME="$HOME" HDC="$ROOT/tools/hdc" LD_LIBRARY_PATH="$ROOT/tools" PYTHONDONTWRITEBYTECODE=1 "$@"; }
inside python3 "$HERE/model_server.py" 18080 > "$ROOT/report/model-server.log" 2>&1 &
cd "$PROJECT"
failed=0
while IFS=$'\t' read -r size scenes; do
  echo "== 屏幕 $size"
  for try in 1 2; do  # 偶尔有一台开机卡住：只为开机重来一次，场景没过不重跑
    sudo setfacl -m "u:$runner:rw" /dev/kvm  # 上一台关掉后系统会把权限收回去
    (cd "$(dirname "$launcher")" && inside bash "$launcher" --headless --audio none -a kvm -r "$size") > "$ROOT/report/emulator-$size-$try.log" 2>&1 < /dev/null &
    emulator=$!
    code=0
    # shellcheck disable=SC2086 场景路径由清单脚本给出，没有空格
    inside python3 "$HERE/drive.py" "$ROOT" "$size" $scenes < /dev/null || code=$?
    sudo ip netns pids "$ns" | while read -r pid; do if [[ "$(ps -o comm= -p "$pid")" == qemu-system* ]]; then sudo kill -TERM "$pid"; fi; done
    wait "$emulator" || true
    [[ $code == 3 && $try == 1 ]] || break
    echo "== 重开一次模拟器"
  done
  [[ $code == 0 ]] || failed=1
done < <(python3 -c 'import json,os
for size, scenes in json.loads(os.environ["RUNS"]).items(): print(size + "\t" + " ".join(scenes))')
exit "$failed"
