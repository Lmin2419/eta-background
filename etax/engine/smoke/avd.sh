#!/usr/bin/env bash
# Create a fresh disposable userdebug AVD. All device selection is explicit.
set -euo pipefail
: "${ANDROID_HOME:?}"
: "${RUNNER_TEMP:?}"
export ANDROID_AVD_HOME="$RUNNER_TEMP/eta-smoke-avd"
mkdir -p "$ANDROID_AVD_HOME" build/engine-smoke
image='system-images;android-34;google_apis;x86_64'
sdkmanager "emulator" "$image"
echo no | avdmanager create avd -n eta_smoke -k "$image" --force
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd eta_smoke -port 5554 -no-window -no-audio \
  -no-boot-anim -no-snapshot -wipe-data -gpu swiftshader_indirect -accel on >"$RUNNER_TEMP/eta-emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
timeout 200 adb -s "$ANDROID_SERIAL" wait-for-device
for attempt in {1..100}; do
  [[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] && break
  kill -0 "$pid" || { tail -15 "$RUNNER_TEMP/eta-emulator.log"; exit 1; }
  sleep 2
done
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo "AVD boot timed out"; exit 1; }
/usr/bin/python3 etax/engine/smoke/run.py --serial "$ANDROID_SERIAL" --apk "$1" --fixture "$2" --out build/engine-smoke
