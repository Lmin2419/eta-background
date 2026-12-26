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
run_local() { sudo ip netns exec "$ns" sudo -u "$runner" env HOME="$HOME" PATH="$ROOT/node/bin:$PATH" ONIRO_SDK_ROOT_DIR="$ROOT/sdk" ONIRO_HDC="$ROOT/sdk/linux/26.0.0/toolchains/hdc" "$@"; }
accel=tcg
if [[ -c /dev/kvm && -r /dev/kvm && -w /dev/kvm ]]; then accel=kvm; fi
printf 'acceleration=%s\n' "$accel" | tee "$ROOT/report/host.txt"
qemu-system-x86_64 --version | head -1 >> "$ROOT/report/host.txt"
(
  cd "$(dirname "$launcher")"
  run_local bash "$launcher" --headless --audio none -a "$accel"
) > "$ROOT/report/emulator.log" 2>&1 &
emulator_pid=$!
# Standard Oniro development commands, fixed localhost target and app bundle.
cli="$ROOT/cli/node_modules/.bin/oniro-app"
[[ -x "$cli" && -x "$ROOT/sdk/linux/26.0.0/toolchains/hdc" ]] || {
  echo "SDK/CLI not available: cannot check guest boot or app." | tee "$ROOT/report/smoke-status.txt"
  exit 1
}
ready=0
# Bound the entire boot probe rather than multiplying per-command timeouts.
# Hardware acceleration is expected to boot within minutes; TCG gets longer.
boot_budget=900
[[ "$accel" == tcg ]] && boot_budget=1800
# The shell SECONDS counter covers elapsed time spent inside each probe.
deadline=$((SECONDS + boot_budget))
while (( SECONDS < deadline )); do
  if ! kill -0 "$emulator_pid" 2>/dev/null; then
    set +e; wait "$emulator_pid"; rc=$?; set -e
    echo "Emulator launcher exited before guest screenshot: rc=$rc" | tee "$ROOT/report/smoke-status.txt"
    exit 1
  fi
  if run_local timeout 15 "$cli" emulator connect --address 127.0.0.1:55555 > "$ROOT/report/connect.log" 2>&1; then
    rm -f "$ROOT/report/boot.jpeg"
    if run_local timeout 20 "$cli" screenshot --device 127.0.0.1:55555 -o "$ROOT/report/boot.jpeg" > "$ROOT/report/boot-screen.log" 2>&1 &&
       [[ -s "$ROOT/report/boot.jpeg" ]] &&
       /usr/bin/python3 "$(dirname "$0")/verify-boot-frame.py" "$ROOT/report/boot.jpeg" >> "$ROOT/report/boot-observations.txt"; then
      ready=1; break
    fi
  fi
  sleep 10
done
[[ "$ready" == 1 ]] || { echo "Guest nonblank screenshot not obtained within boot budget" | tee "$ROOT/report/smoke-status.txt"; exit 1; }
printf 'BOOT_SCREEN_CAPTURED\nBOOT_SCREEN_CAPTURED_NONBLANK\n' | tee "$ROOT/report/smoke-status.txt"
[[ -s "$ROOT/emulator-test.hap" ]] || { echo "No app HAP; install and chat unverified" | tee -a "$ROOT/report/smoke-status.txt"; exit 1; }
# Verify the normal public emulator certificate and the exact bundle before
# making an installation. The official verifier is not modified.
run_local timeout 120 "$cli" app verify "$ROOT/emulator-test.hap" --json > "$ROOT/hap-verification.json"
python3 "$(dirname "$0")/verify-own-smoke.py" signature "$ROOT/hap-verification.json" | tee "$ROOT/report/signature-status.txt"
run_local timeout 120 "$cli" app install "$ROOT/emulator-test.hap" --device 127.0.0.1:55555 2>&1 | tee "$ROOT/report/install.log"
echo "APP_INSTALL_OK installations=1" | tee -a "$ROOT/report/smoke-status.txt"
fixture="$ROOT/project/entry/src/main/ets/platform/SyntheticChatFixture.ts"
if [[ -f "$fixture" ]] && [[ -f "$ROOT/project/entry/src/main/ets/platform/ChatProduct.ets" ]] && \
   [[ -f "$ROOT/report/chat-product-stage.txt" ]] && grep -Fxq "emulator_chat_staged=true" "$ROOT/report/chat-product-stage.txt"; then
  # The tested fixture is part of this very HAP, never injected into the default product.
  source "$(dirname "$0")/chat-smoke.sh"
  echo "APP_CHAT_RESTART_SMOKE_OK installations=1 chat_restart_rounds=3" | tee -a "$ROOT/report/smoke-status.txt"
  # Additional own-app, same-process check is separate evidence. Its failure is
  # a hard job failure; the original successful three-round receipt stays intact.
  if [[ "${GITHUB_REF:-}" == refs/heads/harmony/pang-native-appearance-acceptance ]]; then
    source "$(dirname "$0")/appearance-ui-smoke.sh"
  else
    source "$(dirname "$0")/conversation-ui-smoke.sh"
  fi
else
  run_local timeout 120 "$cli" app launch --bundle com.example.harmonyagent --ability EntryAbility \
    --device 127.0.0.1:55555 --smoke --smoke-delay 5000 --smoke-screenshot "$ROOT/report/app-launch.jpeg" \
    2>&1 | tee "$ROOT/report/launch.log"
  echo "APP_LAUNCH_SMOKE_OK; CHAT_PERSISTENCE_NOT_RUN" | tee -a "$ROOT/report/smoke-status.txt"
  exit 1
fi
