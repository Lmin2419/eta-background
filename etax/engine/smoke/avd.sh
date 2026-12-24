#!/usr/bin/env bash
# Create a fresh disposable userdebug AVD. All device selection is explicit.
set -euo pipefail
[[ "$${GITHUB_ACTIONS:-}" == true && "$${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 64
report=build/engine-smoke
mkdir -p "$report"
stage() { echo "::notice::$1"; echo "$1" >> "$report/phases.txt"; }
stage boot
: "${ANDROID_HOME:?}"
: "${RUNNER_TEMP:?}"
export ANDROID_AVD_HOME="$RUNNER_TEMP/eta-smoke-avd"
mkdir -p "$ANDROID_AVD_HOME" build/engine-smoke
image='system-images;android-36;google_apis;x86_64'
sdkmanager "emulator" "$image"
snap=(-snapshot pristine -no-snapshot-save)
if [[ ! -f "$ANDROID_AVD_HOME/eta_smoke.avd/snapshots/pristine/snapshot.pb" ]]; then
  echo no | avdmanager create avd -n eta_smoke -k "$image" --force
  snap=(-no-snapshot-load -no-snapshot-save -wipe-data)
fi
cache="$ANDROID_AVD_HOME"
export ANDROID_AVD_HOME="$RUNNER_TEMP/work-avd"
cp -a --sparse=always "$cache" "$ANDROID_AVD_HOME"
sed -i "s|$cache|$ANDROID_AVD_HOME|g" "$ANDROID_AVD_HOME/eta_smoke.ini"
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd eta_smoke -port 5554 -no-window -no-audio \
  -no-boot-anim "${snap[@]}" -gpu swiftshader_indirect -accel on >"$RUNNER_TEMP/eta-emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
timeout 200 adb -s "$ANDROID_SERIAL" wait-for-device
for attempt in {1..100}; do
  [[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] && break
  kill -0 "$pid" || { tail -15 "$RUNNER_TEMP/eta-emulator.log"; exit 1; }
  sleep 2
done
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo "AVD boot timed out"; exit 1; }
adb -s "$ANDROID_SERIAL" shell wm dismiss-keyguard
adb -s "$ANDROID_SERIAL" shell cmd connectivity airplane-mode enable
if [[ ${snap[0]} == -no-snapshot-load ]]; then
  adb -s "$ANDROID_SERIAL" emu avd snapshot save pristine | grep -q OK
  adb -s "$ANDROID_SERIAL" emu kill
  wait "$pid" || true
  trap - EXIT
  test -s "$ANDROID_AVD_HOME/eta_smoke.avd/snapshots/pristine/snapshot.pb"
  mv "$cache" "$RUNNER_TEMP/empty-avd"
  mv "$ANDROID_AVD_HOME" "$cache"
  exec bash "$0" "$@"
fi
pkg=io.github.mangi.etax
component="$pkg/io.github.mangi.eta.ui.MainActivity"
case "$SUITE" in
  root|shell)
    stage "six-$SUITE"
    /usr/bin/python3 etax/engine/smoke/run.py --identity "$SUITE" --serial "$ANDROID_SERIAL" \
      --apk "$1" --fixture build/fixture.apk --out "$report/$SUITE" ;;
  launch)
    stage install
    adb install -t "$1"
    for n in {1..5}; do
      stage "launch-$n"
      adb shell am start -W -S -n "$component" | tee "$report/start-$n.txt" | grep 'Status: ok'
      sleep 3
      adb shell pidof "$pkg" | grep -E '[0-9]+'
      adb shell dumpsys activity activities | grep -E '(ResumedActivity|topResumedActivity).*io.github.mangi.etax'
      adb exec-out screencap -p > "$report/home-$n.png"
      test -s "$report/home-$n.png"
    done ;;
  *) exit 64 ;;
esac
