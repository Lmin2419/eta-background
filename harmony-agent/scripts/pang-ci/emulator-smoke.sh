#!/usr/bin/env bash
# Only the app-owned bundle on one disposable isolated cloud emulator.
# No arbitrary target, general remote shell, real phone, or public debug port.
set -euo pipefail
: "${PANG_CI_ROOT:?}"
[[ "${GITHUB_ACTIONS:-}" == true ]]
ROOT="$(cd "$PANG_CI_ROOT" && pwd)"
mkdir -p "$ROOT/report"
launcher="$(cat "$ROOT/launcher-path")"
[[ "$launcher" == "$ROOT"/image/*/run.sh || "$launcher" == "$ROOT"/image/run.sh ]]
[[ -f "$launcher" ]]
ns=pang40-ci
runner="$(id -un)"
sudo ip netns add "$ns"
trap 'sudo ip netns pids "$ns" | xargs -r sudo kill -TERM; sudo ip netns del "$ns"' EXIT
sudo ip netns exec "$ns" ip link set lo up
# No NIC/route outside this namespace; all listeners are inaccessible to the public network.
run_local() { sudo ip netns exec "$ns" sudo -u "$runner" env HOME="$HOME" PATH="$ROOT/node/bin:$PATH" ONIRO_SDK_ROOT_DIR="$ROOT/sdk" ONIRO_HDC_PATH="$ROOT/sdk/linux/26/toolchains/hdc" "$@"; }
accel=tcg
if [[ -c /dev/kvm && -r /dev/kvm && -w /dev/kvm ]]; then accel=kvm; fi
printf 'acceleration=%s\n' "$accel" | tee "$ROOT/report/host.txt"
qemu-system-x86_64 --version | head -1 >> "$ROOT/report/host.txt"
(
  cd "$(dirname "$launcher")"
  run_local bash "$launcher" --headless --audio none -a "$accel"
) > "$ROOT/report/emulator.log" 2>&1 &
# Standard Oniro development commands, fixed localhost target and app bundle.
cli="$ROOT/cli/node_modules/.bin/oniro-app"
[[ -x "$cli" && -x "$ROOT/sdk/linux/26/toolchains/hdc" ]] || {
  echo "SDK/CLI not available: cannot check guest boot or app." | tee "$ROOT/report/smoke-status.txt"
  exit 1
}
ready=0
for _ in $(seq 1 60); do
  if run_local timeout 15 "$cli" emulator connect --address 127.0.0.1:55555 > "$ROOT/report/connect.log" 2>&1; then
    if run_local timeout 20 "$cli" screenshot --device 127.0.0.1:55555 -o "$ROOT/report/boot.jpeg" >/dev/null 2>&1 && [[ -s "$ROOT/report/boot.jpeg" ]]; then ready=1; break; fi
  fi
  sleep 10
done
[[ "$ready" == 1 ]] || { echo "Guest screenshot not obtained" | tee "$ROOT/report/smoke-status.txt"; exit 1; }
echo "BOOT_SCREEN_CAPTURED" | tee "$ROOT/report/smoke-status.txt"
[[ -s "$ROOT/emulator-test.hap" ]] || { echo "No app HAP; install and chat unverified" | tee -a "$ROOT/report/smoke-status.txt"; exit 1; }
run_local timeout 120 "$cli" app install "$ROOT/emulator-test.hap" --device 127.0.0.1:55555 2>&1 | tee "$ROOT/report/install.log"
run_local timeout 120 "$cli" app launch --bundle com.example.harmonyagent --ability EntryAbility \
  --device 127.0.0.1:55555 --smoke --smoke-delay 5000 --smoke-screenshot "$ROOT/report/app-launch.jpeg" \
  2>&1 | tee "$ROOT/report/launch.log"
echo "APP_LAUNCH_SMOKE_OK; CHAT_PERSISTENCE_NOT_RUN" | tee -a "$ROOT/report/smoke-status.txt"
# A launch is not acceptance: a dedicated, fixed local chat fixture is still required.
exit 1
