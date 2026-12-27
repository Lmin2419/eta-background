#!/usr/bin/env bash
# Create a fresh disposable userdebug AVD. All device selection is explicit.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 64
if [[ "${SUITE:-}" == endurance39-* ]]; then
  [[ "${GITHUB_REF_NAME:-}" == codex39/all ]] || exit 64
  [[ "$SUITE" == endurance39-small || "$SUITE" == endurance39-large ]] || exit 64
fi
report=build/engine-smoke
if [[ -n "${ROUND:-}" ]]; then
  [[ "$ROUND" =~ ^[1-5]$ && "$SUITE" == ops-* ]] || exit 64
  report="$report/round-$ROUND"
fi
source etax/tools/ci39/host_probe.sh
mkdir -p "$report"
stage() { echo "::notice::$1"; echo "$1" >> "$report/phases.txt"; }
stage boot
: "${ANDROID_HOME:?}"
: "${RUNNER_TEMP:?}"
api=${API_LEVEL:-36}
export ANDROID_AVD_HOME="$RUNNER_TEMP/eta-smoke-avd"
graphics=(-gpu swiftshader_indirect)
isolated=false
if [[ "$api" == 36 && ( "$SUITE" == pages || "$SUITE" == watch || "$SUITE" == stress-* || "$SUITE" == leak39-* ) ]]; then
  # Both SwiftShader configurations on Android 16 exited with SIGSEGV.
  # Use Mesa on a cold guest and record the actual driver for comparison.
  isolated=true
  graphics=(-gpu lavapipe)
  ANDROID_AVD_HOME="$(mktemp -d "$RUNNER_TEMP/eta-$SUITE.XXXXXXXX")"
  stage "$SUITE-fresh-avd"
  stage lavapipe
fi
mkdir -p "$ANDROID_AVD_HOME" build/engine-smoke
[[ "$api" == 30 || "$api" == 36 || "$api" == 37 ]] || exit 64
image="system-images;android-$api;google_apis;x86_64"
if [[ "$api" == 37 ]]; then
  image="system-images;android-37.0;google_apis;x86_64"
  sdkmanager "emulator"
  sdkmanager --channel=3 "$image"
else
  sdkmanager "emulator" "$image"
fi
snap=(-snapshot pristine -no-snapshot-save)
# Android 11 Quick Boot across runner CPUs can restore sys.boot_completed=1
# while the window service is dead. Recreate this disposable AVD from its SDK
# image only. No retry of the application or reuse of a failed guest.
if [[ "$api" == 30 || ! -f "$ANDROID_AVD_HOME/eta_smoke.avd/snapshots/pristine/snapshot.pb" ]]; then
  echo no | avdmanager create avd -n eta_smoke -k "$image" --force
  # API 30 limits wm size overrides to twice the physical panel. Keep the
  # 1768x2208 assertion and raise the test hardware width instead of cropping it.
  config="$ANDROID_AVD_HOME/eta_smoke.avd/config.ini"
  sed -i -E '/^(hw.lcd.(width|height)|skin.(name|path)) *=/d' "$config"
  if [[ "$api" == 30 ]]; then
    printf 'hw.lcd.width=900\nhw.lcd.height=1600\nskin.name=900x1600\nskin.path=900x1600\n' >> "$config"
  elif [[ "$api" == 37 && ( "$SUITE" == overlay || "$SUITE" == wake-ui ) ]]; then
    printf 'hw.lcd.width=1100\nhw.lcd.height=1600\nskin.name=1100x1600\nskin.path=1100x1600\n' >> "$config"
  else
    printf 'hw.lcd.width=720\nhw.lcd.height=1280\nskin.name=720x1280\nskin.path=720x1280\n' >> "$config"
  fi
  snap=(-no-snapshot-load -no-snapshot-save -wipe-data)
fi
cache="$ANDROID_AVD_HOME"
copy_smoke_avd() {
  # A cached snapshot may have been saved under a previous work-avd. Rebind this
  # private copy by key, independent of the path written by its original runner.
  local dest=$ANDROID_AVD_HOME
  local meta="$dest/eta_smoke.ini" image_dir="$dest/eta_smoke.avd"
  [[ ! -e "$dest" && ! -L "$dest" ]] || return 1
  cp -a --sparse=always "$cache" "$dest" || return 1
  [[ -d "$image_dir" && ! -L "$image_dir" && -f "$meta" && ! -L "$meta" ]] || return 1
  sed -i '/^path=/d; /^path\.rel=/d' "$meta" || return 1
  printf '\npath=%s\n' "$image_dir" >> "$meta" || return 1
  find "$image_dir" -name '*.lock' -prune -exec rm -rf -- {} +
}
export ANDROID_AVD_HOME="$RUNNER_TEMP/work-avd"
copy_smoke_avd
export ANDROID_SERIAL=emulator-5554
host_label=initial
emulator_log="$RUNNER_TEMP/eta-emulator.log"
host_diagnostics() {
  local label=$1 dest="$report/host-$1"
  mkdir -p "$dest"
  # Host-only emulator log from this disposable job. Never copy guest logcat,
  # environment, application files, key material or the whole AVD.
  if [[ "${SUITE:-}" != endurance39-* && -f "$emulator_log" ]]; then
    sed -E 's#https?://[^/@[:space:]]+:[^/@[:space:]]+@#https://[REDACTED]@#g; s/(token|password|secret|api[_-]?key)([=:][[:space:]]*)[^[:space:]]+/\1\2[REDACTED]/Ig' "$emulator_log" > "$dest/emulator.log" || true
  fi
  {
    printf 'pid=%s label=%s\n' "${pid:-unknown}" "$label"
    grep -E '^(MemTotal|MemFree|MemAvailable|SwapTotal|SwapFree):' /proc/meminfo || true
    ps -p "${pid:-0}" -o pid,stat,etime,rss,vsz,%mem,%cpu || true
    if [[ "${SUITE:-}" != endurance39-* ]]; then df -h "$RUNNER_TEMP" || true; fi
    if command -v nvidia-smi >/dev/null; then
      nvidia-smi --query-gpu=memory.used,memory.total --format=csv,noheader,nounits || true
    else
      echo "GPU=${graphics[1]} requested; hardware VRAM unavailable"
    fi
  } > "$dest/host.txt"
}
host_exited() {
  # ADB offline is NOT proof. Only the actual process started by this script
  # disappearing (or a zombie awaiting wait) is eligible for compensation.
  eta_host_exited "$pid"
}
record_host_exit() {
  local code=0
  host_exited || return 1
  if [[ ! -f "$report/host-$host_label/exit.txt" ]]; then
    wait "$pid" 2>/dev/null || code=$?
    host_diagnostics "$host_label"
    printf 'host_process_exit=%s\n' "$code" > "$report/host-$host_label/exit.txt"
  fi
}
finish_host() {
  local code=$?
  if [[ "${SUITE:-}" == overlay ]]; then
    python3 etax/tools/ci39/overlay_timing.py "$report" > "$report/overlay-timing.json" || true
  fi
  if [[ -n "${pid:-}" ]]; then
    host_diagnostics "$host_label" || true
    if host_exited; then record_host_exit || true; else
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
  fi
  exit "$code"
}
if [[ -n "${ROUND:-}" ]]; then
  # Hosted runners can recreate /dev/kvm after a guest exits. Apply the
  # workflow's user-scoped ACL immediately before each new guest launch.
  test -c /dev/kvm
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
  [[ -r /dev/kvm && -w /dev/kvm ]]
  "$ANDROID_HOME/emulator/emulator" -accel-check | tee "$report/accel.txt"
fi
"$ANDROID_HOME/emulator/emulator" -avd eta_smoke -port 5554 -no-window -no-audio \
  -no-boot-anim "${snap[@]}" "${graphics[@]}" -accel on >"$emulator_log" 2>&1 &
pid=$!
trap finish_host EXIT
if ! timeout 200 adb -s "$ANDROID_SERIAL" wait-for-device; then
  grep -Ei 'ERROR|FATAL|snapshot|Not enough space' "$RUNNER_TEMP/eta-emulator.log" | tail -15 || true
  df -h "$RUNNER_TEMP"
  exit 1
fi
for attempt in {1..100}; do
  [[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] && break
  kill -0 "$pid" || { tail -15 "$RUNNER_TEMP/eta-emulator.log"; exit 1; }
  sleep 2
done
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo "AVD boot timed out"; exit 1; }
sdk=$(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')
abis=$(adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abilist | tr -d '\r')
printf 'image=%s sdk=%s abi=%s\n' "$image" "$sdk" "$abis" | tee "$report/device.txt"
[[ "$sdk" == "$api" ]] || { echo "::error::snapshot API mismatch"; exit 1; }
[[ ",$abis," == *,arm64-v8a,* ]] || { echo "::error::image lacks arm64-v8a translation"; exit 1; }
adb -s "$ANDROID_SERIAL" shell settings get global power_button_long_press > "$report/power-button-long-press.txt"
adb -s "$ANDROID_SERIAL" shell dumpsys window policy | grep -i LongPressOnPowerBehavior >> "$report/power-button-long-press.txt" || true
adb -s "$ANDROID_SERIAL" shell wm dismiss-keyguard
adb -s "$ANDROID_SERIAL" shell cmd connectivity airplane-mode enable
if [[ "$api" == 36 && "$isolated" == false && -z "${ROUND:-}" && ${snap[0]} == -no-snapshot-load ]]; then
  adb -s "$ANDROID_SERIAL" emu avd snapshot save pristine | grep -q OK
  test -s "$ANDROID_AVD_HOME/eta_smoke.avd/snapshots/pristine/snapshot.pb"
  # Freeze writes while checkpointing the clean disk. Never cache the test AVD after installing apps.
  adb -s "$ANDROID_SERIAL" emu avd stop | grep -q OK
  cp -a --sparse=always --reflink=auto "$ANDROID_AVD_HOME/." "$cache/"
  find "$cache" -name '*.lock' -prune -exec rm -rf -- {} +
  sed -i "s|$ANDROID_AVD_HOME|$cache|g" "$cache/eta_smoke.ini"
  adb -s "$ANDROID_SERIAL" emu avd start | grep -q OK
  stage clean-snapshot

fi
host_diagnostics "$host_label-boot" || true
if [[ "$isolated" == true ]]; then
  adb shell dumpsys SurfaceFlinger | grep -E '^[[:space:]]*GLES:' | tee "$report/renderer.txt" ||
    stage renderer-unspecified
fi
pkg=io.github.mangi.etax
component="$pkg/io.github.mangi.eta.ui.MainActivity"
case "$SUITE" in
  watch)
    [[ "$api" == 36 || "$api" == 37 ]]
    stage watch
    adb install -t "$1"
    python3 etax/engine/smoke/watch42.py "$1" ;;
  power|power-boot|power-exceptions|power-audio)
    [[ "$api" == 37 ]]
    stage "$SUITE"
    adb install -t "$1"
    if [[ "$SUITE" == power-audio ]]; then adb install -t app/build/outputs/apk/androidTest/debug/*.apk; fi
    python3 etax/engine/smoke/power42.py ;;
  manual-root|manual-shell)
    [[ "$sdk" == "$api" ]]
    stage "$SUITE"
    /usr/bin/python3 etax/engine/smoke/run.py --identity "${SUITE#manual-}" --serial "$ANDROID_SERIAL" \
      --apk "$1" --fixture build/fixture.apk --manual-driver app/build/outputs/apk/androidTest/debug/*.apk --out "$report/$SUITE" ;;
  ops-root|ops-shell)
    [[ "$sdk" == "$api" ]]
    stage "$SUITE"
    /usr/bin/python3 etax/engine/smoke/operations42.py --api "$api" --identity "${SUITE#ops-}" --serial "$ANDROID_SERIAL" \
      --apk "$1" --fixture build/fixture.apk --out "$report/$SUITE" ;;
  exam39)
    [[ "$api" == 30 ]]
    stage exam39
    adb install -t "$1"
    adb install -t build/fixture.apk
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    adb shell am instrument -w -e suite exam39 "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK'
    grep -E 'exam39=passed=20/20 ' "$report/result.txt" ;;
  accessops)
    [[ "$sdk" == "$api" ]]
    adb install -t "$1"
    adb install -t build/fixture.apk
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage accessops
    adb shell am instrument -w -e suite accessops "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK'
    grep -E 'accessops=step=10 .*passed=10/10' "$report/result.txt"
    adb exec-out run-as "$pkg" cat files/accessops.png > "$report/accessops.png"
    test -s "$report/accessops.png" ;;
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
  overlay)
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    adb shell appops set "$pkg" SYSTEM_ALERT_WINDOW allow
    # The overlay suite measures post-launch geometry. Compile only the two test packages
    # before recording. Leave launch and macrobenchmark cold-start compilation untouched.
    stage overlay-prepare
    adb shell cmd package compile -m speed -f "$pkg" | grep -i success
    adb shell cmd package compile -m speed -f "$pkg.test" | grep -i success
    failures=0
    overlay_anrs() {
      # Only report allowlisted categories and epoch time. Do not export the log buffer.
      adb logcat -b events -d -v epoch -s am_anr:I | awk '
        /am_anr:/ && /io\.github\.mangi\.etax[, :]/ {
          reason="other"
          if (/Input dispatching timed out/) reason="input_timeout"
          else if (/executing service/) reason="service_timeout"
          else if (/Broadcast of Intent/) reason="broadcast_timeout"
          if ($1 ~ /^[0-9.]+$/) print $1, reason
          else print "unknown", reason
        }'
    }
    for dim in 1080x2280 1768x2208 832x2268; do
      # am instrument starts a new target process. Unbind the old test service first,
      # otherwise a second "enabled=1" is a no-op and that process gets no binder.
      if [[ "$dim" != 1080* ]]; then
        adb shell settings delete secure enabled_accessibility_services
        adb shell settings put secure accessibility_enabled 0
        adb shell settings get secure accessibility_enabled | tr -d '\r' | grep -Fx 0
        if [[ "$api" -ge 36 && "$dim" == 832* ]]; then
          # The secure settings write alone does not prove AccessibilityManager
          # has finished detaching the preceding 1768x2208 fixture.
          cleared=no
          for attempt in {1..25}; do
            if adb shell dumpsys accessibility | tr -d '\r' | awk '
                $1 ~ /^(Bound|Enabled|Binding|Crashed)$/ && $2 == "services:{}" { seen[$1]=1 }
                END { exit !(seen["Bound"] && seen["Enabled"] && seen["Binding"] && seen["Crashed"]) }'; then
              cleared=yes
              break
            fi
            sleep 0.2
          done
          [[ "$cleared" == yes ]] || { echo "::error::Previous overlay service not cleared"; exit 1; }
          stage overlay-detached
        fi
      fi
      adb shell wm size "$dim"
      hole=yes
      if [[ "$dim" == 1080* ]]; then
        hole=no
      else
        stage "system-hole-$dim"
        cutout=com.android.internal.display.cutout.emulation.hole
        if [[ "$api" == 30 ]] && ! adb shell cmd overlay list | grep -F "$cutout"; then
          cutout=com.android.internal.display.cutout.emulation.tall
        fi
        echo "$cutout" >> "$report/cutouts.txt"
        adb shell cmd overlay enable-exclusive --category "$cutout"
        adb shell cmd overlay list | grep -F "[x] $cutout"
      fi
      sleep 2
      adb shell wm size | tr -d '\r' | tee "$report/$dim-size.txt"
      grep -Fx "Override size: $dim" "$report/$dim-size.txt"
      dest="$report/$dim"
      mkdir -p "$dest"
      labels=(appear expanded collapsed fullscreen restored rotate1 rotate0 finished)
      if [[ "$api" -ge 36 && "$hole" == no ]]; then
        labels+=(android-landscape-full container-portrait container-landscape container-landscape-full container-restored container-portrait-full)
      fi
      fold=no
      if [[ "$api" == 37 && "$dim" == 832* ]]; then
        fold=yes
        labels+=(outer inner refolded)
      fi
      for label in "${labels[@]}"; do
        adb shell run-as "$pkg" rm -f "files/$label.png" "files/$label.txt"
      done
      adb shell rm -f /sdcard/clip.mp4
      # Keep screenshots and window coordinates at full resolution. Avoid a simultaneous
      # software encode at 1768x2208 on the same two cores as the instrumented application.
      case "$dim" in
        1080*) video=540x1140 ;;
        1768*) video=884x1104 ;;
        832*) video=416x1134 ;;
      esac
      stage "overlay-$dim"
      if [[ "$api" == 30 && "$hole" == yes ]]; then
        adb shell run-as "$pkg" rm -f files/island-shade.png
      fi
      overlay_anrs > "$dest/anr-before.txt"
      adb shell screenrecord --size "$video" --bit-rate 3000000 --time-limit 90 /sdcard/clip.mp4 &
      recorder=$!
      adb shell am instrument -w -e suite overlay -e cutout "$hole" -e fold "$fold" "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$dest/result.txt"
      if ! grep -q 'result=OK' "$dest/result.txt"; then
        echo "::error::overlay-$dim instrument did not finish normally"
        failures=1
        # Framework exit classification only. No package data, raw log lines or crash messages.
        adb shell dumpsys activity exit-info "$pkg" | grep -Eo 'reason=[0-9]+ *\([a-zA-Z_ ]+\)' \
          | head -3 | tee "$dest/exit-reasons.txt" || true
        adb logcat -d -b crash -t 100 | grep -Eo 'at io\.github\.mangi\.eta\.[a-zA-Z0-9_.$]+\([a-zA-Z0-9_.]+:[0-9]+\)' | head -8 || true
      fi
      if [[ "$api" == 30 && "$hole" == yes ]]; then
        adb exec-out run-as "$pkg" cat files/island-shade.png > "$dest/island-shade.png"
        grep 'islandShade42=systemui' "$dest/result.txt" && test -s "$dest/island-shade.png" || failures=1
      fi
      overlay_anrs > "$dest/anr-after.txt"
      if ! cmp -s "$dest/anr-before.txt" "$dest/anr-after.txt"; then
        failures=1
        echo "::error::ANR during overlay-$dim"
        cat "$dest/anr-after.txt"
      fi
      # SIGINT finalizes the recording. The first launch can spend 30s in translation alone.
      adb shell pkill -2 -x screenrecord || true
      wait "$recorder"
      adb pull /sdcard/clip.mp4 "$dest/"
      ffmpeg -loglevel error -i "$dest/clip.mp4" -vf "fps=6,scale=360:-2" "$dest/f-%03d.png"
      for label in "${labels[@]}"; do
        for ext in txt png; do
          if adb shell run-as "$pkg" test -f "files/$label.$ext"; then
            adb exec-out run-as "$pkg" cat "files/$label.$ext" > "$dest/$label.$ext"
          fi
        done
      done
      for label in "${labels[@]}"; do
        if [[ ! -s "$dest/$label.png" || ! -s "$dest/$label.txt" ]]; then
          echo "::error::overlay-$dim missing evidence for $label"
          failures=1
        fi
      done
    done
    exit "$failures" ;;
  accessibility)
    adb install -t "$1"
    adb install -t build/fixture.apk
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage accessibility-only
    ok=0
    adb shell am instrument -w -e suite accessibility "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK' || ok=1
    for file in access-0.png access-1.png; do
      adb exec-out run-as "$pkg" cat "files/$file" > "$report/$file"
      test -s "$report/$file" || ok=1
    done
    exit "$ok" ;;
  wake-ui)
    [[ "$api" == 37 ]]
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage wake-ui
    # Match 391dp / 733dp on the two synthetic displays. At the AVD's
    # 160dpi default both screens incorrectly select the tablet layout.
    adb shell wm density 480
    adb shell wm density | tr -d '\r' | grep -Fx 'Override density: 480'
    adb shell settings put system font_scale 2.0
    adb shell settings get system font_scale | tr -d '\r' | grep -Fx 2.0
    adb shell wm user-rotation lock 0
    sleep 2
    ok=0
    adb shell am instrument -w -e suite wake-ui "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK' || ok=1
    for locale in en zh-Hans zh-Hant; do
      for mode in LIGHT DARK; do
        for size in outer inner; do
          label="wake-$locale-$mode-$size"
          grep -F "wakeUi42=$label " "$report/result.txt" | grep -F 'font=2.0' || ok=1
          for variant in "$label" "$label-guide" "$label-primary"; do
            if adb shell run-as "$pkg" test -s "files/$variant.png"; then
              adb exec-out run-as "$pkg" cat "files/$variant.png" > "$report/$variant.png"
              test -s "$report/$variant.png" || ok=1
            else
              echo "::error::Missing $variant"
              ok=1
            fi
          done
        done
      done
    done
    exit "$ok" ;;
  wireless)
    [[ "$api" == 37 && "$(adb shell id -u | tr -d '\r')" == 2000 ]]
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage post-connection-grants
    adb shell am instrument -w -e suite wireless "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK'
    grep 'wireless42=post-connection-shell checked=' "$report/result.txt" ;;
  vivo)
    [[ "$api" == 30 || "$api" == 37 ]]
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage vivo-debug-only
    ok=0
    adb shell am instrument -w -e suite vivo "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" | grep 'result=OK' || ok=1
    labels=(locale-en locale-zh-Hans locale-zh-Hant ordinary-permissions vivo-initial vivo-permissions vivo-permissions-bottom vivo-wake vivo-guide)
    if [[ "$api" == 37 ]]; then labels+=(vivo_start vivo_popup vivo_lock); fi
    for label in "${labels[@]}"; do
      if adb shell run-as "$pkg" test -s "files/$label.png"; then
        adb exec-out run-as "$pkg" cat "files/$label.png" > "$report/$label.png"
        test -s "$report/$label.png" || ok=1
      else
        echo "::error::Missing $label"
        ok=1
      fi
    done
    exit "$ok" ;;
  pages)
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    # As in stress/overlay, keep bytecode translation out of the readiness probes.
    stage pages-prepare
    adb shell cmd package compile -m speed -f "$pkg" | grep -i success
    adb shell cmd package compile -m speed -f "$pkg.test" | grep -i success
    adb shell am instrument -w -e suite pages "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/result.txt" || {
      # Preserve both ends of the failed pipeline. Do not retry or copy raw system logs.
      status=$? instrument=${PIPESTATUS[0]} writer=${PIPESTATUS[1]}
      {
        echo "instrument=$instrument writer=$writer"
        if kill -0 "$pid" 2>/dev/null; then echo emulator=running; else echo emulator=exited; fi
        state=$(timeout 5 adb get-state 2>/dev/null) || state=unknown
        case "$state" in device|offline) echo "transport=$state" ;; *) echo transport=unknown ;; esac
        timeout 8 adb logcat -b events -d -t 500 -v epoch -s am_anr:I am_crash:I am_proc_died:I am_kill:I 2>/dev/null |
          awk '$1 ~ /^[0-9.]+$/ && /io\.github\.mangi\.etax(\.test)?[, :]/ {
            if (/am_anr *:/) print $1, "anr"
            else if (/am_crash *:/) print $1, "crash"
            else if (/am_proc_died *:/) print $1, "process_died"
            else if (/am_kill *:/) print $1, "kill"
          }' || echo events=unavailable
      } | tee "$report/pages-error.txt" || echo "Could not save failure diagnostics" >&2
      exit "$status"
    }
    # Do not pass quoted shell expressions through multiple adb/run-as shells.
    adb shell run-as "$pkg" ls files | tr -d '\r' > "$RUNNER_TEMP/files"
    mkdir -p "$report/pages"
    while read -r entry; do
      [[ "$entry" =~ ^(page-[0-9]+|failed-ready)-[A-Za-z0-9_]+\.(png|txt)$ ]] || continue
      adb exec-out run-as "$pkg" cat "files/$entry" > "$report/pages/$entry"
    done < "$RUNNER_TEMP/files"
    grep -q 'result=OK' "$report/result.txt"
    python3 - "$report" <<'PYTHON'
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
names = re.findall(r"page=(\d+) ([A-Za-z0-9_]+)", (root / "result.txt").read_text())
assert len(names) >= 57
assert [n for n, _ in names] == [str(i) for i in range(len(names))], "missing or repeated page index"
statuses = (root / "result.txt").read_text()
exits = re.findall(r"back=(\d+) finishing=", statuses)
assert exits == [i for i, route in names if route != "Home"], "missing or repeated Back evidence"
ready = re.findall(r"ready=([A-Za-z0-9_]+)", statuses)
assert ready == ["Home", "Settings", "AppearanceSettings", "Terminal"], "missing foreground page evidence"
foreground_frames = {}
for number, route in names:
    image = root / "pages" / f"page-{number}-{route}.png"
    bounds = image.with_suffix(".txt")
    assert bounds.is_file() and bounds.stat().st_size > 0, bounds.name
    payload = image.read_bytes()
    assert payload.startswith(b"\x89PNG\r\n\x1a\n") and payload.endswith(b"IEND\xaeB\x60\x82"), image.name
    if route in ready:
        foreground_frames[route] = payload
assert len(set(foreground_frames.values())) == len(ready), "duplicate or missing foreground screenshots"
print("PNG frames:", len(names))
PYTHON
    ;;
  retirement)
    [[ "$api" == 36 || "$api" == 37 ]]
    collect_islands() {
      local mark=$1 kind
      grep -E '^INSTRUMENTATION_STATUS: island42=(phone|desktop) x=-?[0-9]+ y=-?[0-9]+ w=[0-9]+ h=[0-9]+' \
        "$report/$mark.txt" | tr -d '\r' > "$report/$mark-geometry.txt"
      for kind in phone desktop; do
        grep -Fq "island42=$kind " "$report/$mark-geometry.txt"
        adb exec-out run-as "$pkg" cat "files/upgrade-$kind.png" > "$report/$mark-$kind.png"
        test -s "$report/$mark-$kind.png"
        adb shell run-as "$pkg" rm "files/upgrade-$kind.png"
      done
    }
    stage retirement-old
    adb install -t prior/app/build/outputs/apk/debug/*.apk
    adb install -t prior/app/build/outputs/apk/androidTest/debug/*.apk
    adb shell appops set "$pkg" SYSTEM_ALERT_WINDOW allow
    adb shell am instrument -w "$pkg.test/io.github.mangi.eta.BeforeRetirement42" | tee "$report/seed.txt" | grep 'seed42=OK'
    collect_islands seed
    stage retirement-upgrade
    adb install -r -t "$1"
    adb install -r -t app/build/outputs/apk/androidTest/debug/*.apk
    for pass in first reopen; do
      stage "retirement-$pass"
      adb shell am instrument -w -e suite retirement42 "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/$pass.txt" | grep 'result=OK'
      collect_islands "$pass"
    done
    diff -u "$report/seed-geometry.txt" "$report/first-geometry.txt"
    diff -u "$report/seed-geometry.txt" "$report/reopen-geometry.txt" ;;
  recovery)
    stage upgrade-old
    adb install -t old/app/build/outputs/apk/debug/*.apk
    adb install -t old/app/build/outputs/apk/androidTest/debug/*.apk
    driver() {
      adb shell am instrument -w -e suite "$1" "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/$1.txt" | grep 'result=OK'
    }
    driver seed
    stage upgrade-new
    adb install -r -t "$1"
    adb install -r -t app/build/outputs/apk/androidTest/debug/*.apk
    driver verify
    mv "$report/verify.txt" "$report/after-upgrade.txt"
    # Only an explicit device-side "no match" is absence. A broken transport,
    # missing pidof or empty reply must never satisfy the process-loss checks.
    recovery_pid() {
      local value
      value=$(adb shell "pidof '$pkg' || { test \$? -eq 1 && echo absent; }" | tr -d '\r') || return 1
      [[ "$value" == absent || "$value" =~ ^[1-9][0-9]*$ ]] || return 1
      printf '%s' "$value"
    }
    interrupt_recovery_app() {
      local target=$1 current name signal=9 masks mask n qemu
      [[ "$target" =~ ^[1-9][0-9]*$ && "$target" != 1 ]]
      [[ "$ANDROID_SERIAL" == emulator-5554 && "$pkg" == io.github.mangi.etax && "$sdk" == "$api" ]]
      qemu=$(adb shell getprop ro.kernel.qemu | tr -d '\r')
      [[ "$qemu" == 1 ]]
      current=$(recovery_pid)
      [[ "$current" == "$target" ]]
      if [[ "$sdk" == 30 ]]; then
        # Android 11 runas_app permits signal but lacks sigkill. Use the default
        # terminating disposition only: no handler, ignored or blocked SIGTERM.
        signal=15
        masks=$(adb shell run-as "$pkg" cat "/proc/$target/status" | tr -d '\r' |
          awk '$1 == "SigCgt:" || $1 == "SigIgn:" || $1 == "SigBlk:" { seen[$1] = $2 }
            END { print seen["SigCgt:"], seen["SigIgn:"], seen["SigBlk:"] }')
        [[ "$masks" =~ ^[[:xdigit:]]+[[:space:]][[:xdigit:]]+[[:space:]][[:xdigit:]]+$ ]]
        for mask in $masks; do
          [[ ${#mask} -ge 4 ]]
          (( (16#${mask: -4} & 0x4000) == 0 )) || { stage recovery-term-not-default; return 1; }
        done
      fi
      name=$(adb exec-out run-as "$pkg" cat "/proc/$target/cmdline" | tr '\000' '\n' | sed -n '1p')
      current=$(recovery_pid)
      [[ "$name" == "$pkg" && "$current" == "$target" ]]
      stage "process-loss-signal-$target"
      stage "recovery-signal-$signal"
      adb shell run-as "$pkg" kill "-$signal" "$target"
      for n in {1..25}; do
        current=$(recovery_pid)
        [[ "$current" == absent ]] && return 0
        [[ "$current" == "$target" ]] || { stage unexpected-restart; return 1; }
        sleep 0.2
      done
      stage recovery-process-still-alive
      return 1
    }
    # Instrumentation.finish reports OK before its MainActivity necessarily exits.
    # Do not deliver the launch to that dying activity or kill a replacement process.
    stage wait-for-verify-exit
    for n in {1..50}; do
      active=$(recovery_pid)
      [[ "$active" == absent ]] && break
      sleep 0.2
    done
    if [[ "$active" != absent ]]; then stage verify-still-running; exit 1; fi
    stage process-loss
    adb shell am start -W -n "$component" | tee "$report/loss-start.txt"
    grep -Eq '^LaunchState: COLD[[:space:]]*$' "$report/loss-start.txt"
    previous=$(recovery_pid)
    [[ "$previous" =~ ^[1-9][0-9]*$ ]]
    sleep 2
    adb shell input keyevent HOME
    interrupt_recovery_app "$previous"
    stage process-loss-confirmed
    sleep 2
    active=$(recovery_pid)
    if [[ "$active" != absent ]]; then stage unexpected-restart; exit 1; fi
    stage relaunch-after-loss
    adb shell am start -W -n "$component"
    sleep 3
    adb exec-out screencap -p > "$report/recovery.png"
    driver verify
    # Synthetic checkpoints only, on this disposable debug emulator. Require the instrumentation
    # process to be alive with a committed event before each loss. Never kill the service or host.
    for kind in lossTool lossText; do
      stage "checkpoint-$kind"
      adb shell run-as "$pkg" rm -f "files/$kind.ready"
      adb shell am instrument -w -e suite "$kind" "$pkg.test/io.github.mangi.eta.SmokeDriver" > "$report/$kind.txt" &
      session=$!
      for n in {1..120}; do
        owner=$(adb shell "run-as '$pkg' sh -c 'if [ -s files/$kind.ready ]; then cat files/$kind.ready; fi'" | tr -d '\r')
        kill -0 "$session"
        [[ "$owner" =~ ^[1-9][0-9]*$ ]] && break
        sleep 0.25
      done
      interrupt_recovery_app "$owner"
      wait "$session"
      active=$(recovery_pid)
      [[ "$active" == absent ]]
      adb shell am start -W -n "$component"
      sleep 4
      adb exec-out screencap -p > "$report/$kind.png"
    done
    stage verify-checkpoints
    driver lossVerify
    driver verify ;;
  stress|stress-*)
    adb install -t "$1"
    stage stress-prepare
    adb shell cmd package compile -m speed -f "$pkg" | grep -i success
    failed=0
    can_compensate=true
    seeds=({361..370})
    if [[ "$SUITE" == stress || "$SUITE" == stress-preview ]]; then
      adb install -t app/build/outputs/apk/androidTest/debug/*.apk
      adb shell cmd package compile -m speed -f "$pkg.test" | grep -i success
      rc=0
      timeout -k 10 16m adb shell am instrument -w -e suite stress "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/rounds.txt" || rc=$?
      if (( rc != 0 )) || ! grep -q 'result=OK' "$report/rounds.txt"; then
        failed=1
        echo "Preview round instrumentation incomplete (rc=$rc); no executed round is replayed" >> "$report/compensation.txt"
      fi
      adb exec-out run-as "$pkg" cat files/retained.txt > "$report/windows.txt" || failed=1
      if grep -Eq 'failure=|shortMsg=Process crashed|CRASH: |ANR in ' "$report/rounds.txt"; then
        can_compensate=false
      fi
      if [[ "$SUITE" == stress-preview ]]; then
        [[ "$(grep -c 'previewClosed=.* released=true destroyed=true detached=true hostFocused=true' "$report/rounds.txt")" == 30 ]] || failed=1
        exit "$failed"
      fi
    else
      [[ "$SUITE" =~ ^stress-(36[13579])-(36[2468]|370)$ ]] || exit 64
      seeds=("${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}")
      (( seeds[0] + 1 == seeds[1] )) || exit 64
    fi
    supplemented=0
    supplemented_ok=0
    fresh_device() {
      # Never kill an alive host solely because ADB went offline.
      record_host_exit || return 1
      export ANDROID_AVD_HOME="$RUNNER_TEMP/stress-$seed"
      copy_smoke_avd || return 1
      host_label="stress-$seed"
      emulator_log="$RUNNER_TEMP/$host_label.log"
      local restore=(-snapshot pristine -no-snapshot-save)
      if [[ "$isolated" == true ]]; then restore=(-no-snapshot -wipe-data); fi
      "$ANDROID_HOME/emulator/emulator" -avd eta_smoke -port 5554 -no-window -no-audio \
        -no-boot-anim "${restore[@]}" "${graphics[@]}" -accel on \
        > "$emulator_log" 2>&1 &
      pid=$!
      timeout 180 adb wait-for-device || return 1
      timeout 120 adb shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done' || return 1
      adb shell wm dismiss-keyguard || return 1
      adb shell cmd connectivity airplane-mode enable || return 1
      adb install -t "$1" || return 1
      host_diagnostics "$host_label-boot" || true
    }
    for seed in "${seeds[@]}"; do
      stage "monkey-$seed"
      dest="$report/seed-$seed.txt"
      if ! timeout 10 adb get-state 2>/dev/null | grep -qx device; then
        failed=1
        stage "offline-before-$seed"
        if [[ "$can_compensate" != true ]] || ! host_exited; then
          echo "UNEXECUTED: offline; no verified eligible host exit" > "$dest"
          continue
        fi
        fresh_device "$1" || { echo "UNEXECUTED: replacement failed" > "$dest"; continue; }
        printf 'replacement ready for unexecuted seed %s\n' "$seed" >> "$report/compensation.txt"
      fi
      adb shell pm clear "$pkg" || { failed=1; echo "UNEXECUTED: clear failed" > "$dest"; continue; }
      if [[ "$host_label" != initial ]]; then
        supplemented=$((supplemented + 1))
        printf 'supplemented seed started: %s\n' "$seed" >> "$report/compensation.txt"
      fi
      start=$SECONDS
      rc=0
      # Monkey counts gesture sub-events too. 6000 ran out in 153-219s even at 100ms throttle.
      # Host timeout has a well-defined 124 exit code. Disable device-wide keys and switches.
      timeout -k 10 300 adb shell "monkey -s $seed -p $pkg --throttle 100 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 100000" \
        > "$RUNNER_TEMP/monkey" 2>&1 || rc=$?
      elapsed=$((SECONDS - start))
      cleanup_ok=true
      if (( rc == 124 )); then
        timeout 10 adb shell 'for p in $(pidof com.android.commands.monkey); do kill "$p"; done' || { failed=1; cleanup_ok=false; }
      fi
      printf 'seed=%d rc=%d elapsed=%d\n' "$seed" "$rc" "$elapsed" > "$dest"
      # Keep a short run or an unexpected exit red even if there is no crash text.
      if (( elapsed < 300 || rc != 124 )); then
        failed=1
        echo "::error::seed $seed incomplete (rc=$rc elapsed=$elapsed)"
        timeout 10 adb get-state 2>/dev/null | grep -Ex 'device|offline' >> "$dest" || echo "disconnected" >> "$dest"
      fi
      if grep -Eq 'CRASH: |ANR in |NOT RESPONDING|Monkey aborted' "$RUNNER_TEMP/monkey"; then
        failed=1
        echo "CRASH_OR_ANR" >> "$dest"
        can_compensate=false
        # A Monkey abort alone provides no process attribution. Keep source
        # locations and failure types only, including Monkey's own crash trace.
        { cat "$RUNNER_TEMP/monkey"; timeout 10 adb logcat -d -b crash -t 100; } |
          python3 etax/engine/smoke/monkey_diagnostics.py "$pkg" >> "$dest" || true
      elif [[ "$host_label" != initial && "$cleanup_ok" == true ]] && (( elapsed >= 300 && rc == 124 )); then
        supplemented_ok=$((supplemented_ok + 1))
      fi
    done
    printf 'supplemented_seed_starts=%s supplemented_seed_passes=%s\n' "$supplemented" "$supplemented_ok" >> "$report/compensation.txt"
    exit "$failed" ;;
  leak39|leak39-browser|leak39-preview|leak39-conversation|leak39-image|leak39-assistant)
    scenes=(browser preview conversation image assistant)
    if [[ "$SUITE" == leak39-* ]]; then scenes=("${SUITE#leak39-}"); fi
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    mkdir -p "$report/leak39"
    aggregate="$report/leak39-samples.jsonl"
    : > "$aggregate"
    failed=0
    for scene in "${scenes[@]}"; do
      stage "leak39-$scene"
      # Fresh synthetic app state for each independent scene on this blank AVD.
      if ! adb shell pm clear "$pkg" | tr -d '\r' | grep -Fx Success; then
        printf 'UNEXECUTED: reset failed\n' > "$report/rounds-$scene.txt"
        failed=1
        continue
      fi
      rc=0
      timeout -k 10 16m adb shell am instrument -w -e suite leak39 -e leakScene "$scene" \
        "$pkg.test/io.github.mangi.eta.SmokeDriver" | tee "$report/rounds-$scene.txt" || rc=$?
      # Retrieve aggregate only, including partial observations. No raw hprof,
      # application data, log buffers or user content.
      if adb exec-out run-as "$pkg" cat files/leak39.jsonl > "$report/leak39-$scene.jsonl"; then
        cat "$report/leak39-$scene.jsonl" >> "$aggregate"
      else
        failed=1
      fi
      if (( rc != 0 )) || ! grep -q 'INSTRUMENTATION_RESULT: result=OK' "$report/rounds-$scene.txt"; then
        failed=1
      fi
    done
    python3 etax/tools/ci39/leak/analyze.py "$aggregate" --out "$report/leak39" \
      --require "${scenes[@]}" || failed=1
    exit "$failed" ;;
  endurance39-small|endurance39-large)
    # One fixed fixture per empty final-integration AVD. A 210-minute host
    # instrumentation budget leaves 30 minutes in this independent 240-minute
    # job for setup, collecting partial samples and analysis. A timeout is red.
    if [[ "$SUITE" == endurance39-small ]]; then variant=small; else variant=large; fi
    adb install -t "$1"
    adb install -t app/build/outputs/apk/androidTest/debug/*.apk
    stage "endurance39-$variant"
    failed=0
    rc=0
    start=$SECONDS
    timeout -k 30s 210m adb shell am instrument -w -e suite endurance39 -e enduranceFixture "$variant" \
      "$pkg.test/io.github.mangi.eta.SmokeDriver" 2>&1 | tee "$RUNNER_TEMP/endurance-instrument.log" | \
      awk '/^INSTRUMENTATION_STATUS: endurance39=/{print "endurance39 sample received"; fflush()}' || rc=$?
    elapsed=$((SECONDS - start))
    # Export only fixed status labels and the test-generated numeric file.
    # The raw instrumentation output remains ephemeral on this runner.
    tr -d '\r' < "$RUNNER_TEMP/endurance-instrument.log" | \
      grep -E '^INSTRUMENTATION_(RESULT: (result=OK|failure=[[:alnum:]_.]+|shortMsg=Process crashed[.])|CODE: -?[0-9]+)$' \
      > "$report/endurance-status.txt" || true
    printf 'fixture=%s rc=%s elapsed=%s\n' "$variant" "$rc" "$elapsed" >> "$report/endurance-status.txt"
    if (( rc != 0 )) || ! grep -Fxq 'INSTRUMENTATION_RESULT: result=OK' "$report/endurance-status.txt" ||
      ! grep -Fxq 'INSTRUMENTATION_CODE: -1' "$report/endurance-status.txt"; then
      failed=1
    fi
    if ! timeout 45s adb exec-out run-as "$pkg" cat files/endurance39.jsonl > "$report/endurance-samples.jsonl"; then
      echo 'numeric sample capture incomplete' >> "$report/endurance-status.txt"
      failed=1
    fi
    python3 etax/tools/ci39/endurance/analyze.py "$report/endurance-samples.jsonl" \
      --fixture "$variant" --out "$report/endurance39" || failed=1
    exit "$failed" ;;
  profile)
    stage profile
    for mode in collect none bundled; do
      class=ChatBenchmark
      if [[ "$mode" == collect ]]; then class=ChatBaselineProfile; fi
      stage "profile-$mode"
      mkdir -p "$report/$mode"
      if ! ./gradlew --offline -Peta.benchmark=true "-Pandroid.testInstrumentationRunnerArguments.class=io.github.mangi.eta.measure.$class" \
        "-Pandroid.testInstrumentationRunnerArguments.profile=$mode" \
        -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR \
        :macrobenchmark:connectedBenchmarkAndroidTest; then
        # The runner only prints a link to a transient HTML file. Preserve class and frame, never page data.
        python3 etax/engine/smoke/profile_failure.py macrobenchmark/build/outputs \
          | tee "$report/$mode/failure.txt"
        exit 1
      fi
      find macrobenchmark/build/outputs/connected_android_test_additional_output -type f \
        \( -name '*baseline-prof.txt' -o -name '*benchmarkData.json' \) -exec cp {} "$report/$mode/" \;
      test -n "$(ls -A "$report/$mode")"
    done
    python3 macrobenchmark/tools/profile_summary.py "$report" | tee "$report/comparison.json" ;;
  *) exit 64 ;;
esac
