#!/usr/bin/env bash
# 侦察：在一次性模拟器里开 PokerTH 的本地局（断网），收集牌桌画面，用来做认牌。
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 64
out=build/poker; mkdir -p "$out"
export ANDROID_AVD_HOME="$RUNNER_TEMP/poker-avd"; mkdir -p "$ANDROID_AVD_HOME"
image="system-images;android-${API:-36};google_apis;x86_64"
sdkmanager emulator "$image" >/dev/null
echo no | avdmanager create avd -n eta_smoke -k "$image" --force >/dev/null
config="$ANDROID_AVD_HOME/eta_smoke.avd/config.ini"
sed -i -E '/^(hw.lcd.(width|height|density)|skin.(name|path)|hw.ramSize) *=/d' "$config"
printf 'hw.lcd.width=1080\nhw.lcd.height=2400\nhw.lcd.density=420\nskin.name=1080x2400\nskin.path=1080x2400\nhw.ramSize=4096\n' >> "$config"
"$ANDROID_HOME/emulator/emulator" -avd eta_smoke -port 5554 -no-window -no-audio -no-boot-anim \
  -no-snapshot -wipe-data -gpu "${GPU:-swiftshader_indirect}" -accel on > "$RUNNER_TEMP/emu.log" 2>&1 &
pid=$!; trap 'kill $pid 2>/dev/null || true; tail -5 "$RUNNER_TEMP/emu.log" || true' EXIT
export ANDROID_SERIAL=emulator-5554
timeout 200 adb wait-for-device
timeout 200 adb shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
# 刚开机时 adbd 偶尔还没准备好，切 root 会被断开。
for _ in 1 2 3 4 5 6; do adb root >/dev/null 2>&1 || true; sleep 3; timeout 60 adb wait-for-device; [[ "$(adb shell id -u | tr -d '\r')" == 0 ]] && break; done
adb shell getprop ro.product.cpu.abilist | tee "$out/abi.txt"
timeout 200 adb install -g "$GAME_APK"
pkg=$(adb shell pm list packages | tr -d '\r' | sed -n 's/^package://p' | grep -i pokerth); echo "$pkg" | tee "$out/package.txt"
adb shell dumpsys package "$pkg" | grep -E 'versionName|minSdk|primaryCpuAbi|android.permission' | sort -u > "$out/package-info.txt"
# 只断这一个应用的网：断前能连，断后它连不上、别的应用照常，恢复后又能连。
uid=$(adb shell cmd package list packages -U "$pkg" | tr -d '\r' | sed -n "s/^package:$pkg uid://p")
reach() { adb shell "su $1 sh -c 'toybox nc -w 4 $2 </dev/null >/dev/null 2>&1; echo rc=\$?'" | tr -d '\r'; }
probe() { echo "$1 game=$(reach "$uid" '1.1.1.1 443') shell=$(reach 2000 '1.1.1.1 443')"; }
{
  probe before
  for c in get-chain3-enabled "set-chain3-enabled true" get-chain3-enabled "get-package-networking-enabled $pkg" \
    "set-package-networking-enabled false $pkg" "get-package-networking-enabled $pkg"; do echo "[$c] $(adb shell "su 2000 cmd connectivity $c" 2>&1 | head -3)"; done
  probe cut
  for c in "set-package-networking-enabled true $pkg" "get-package-networking-enabled $pkg" "set-chain3-enabled false"; do echo "[$c] $(adb shell "su 2000 cmd connectivity $c" 2>&1 | head -3)"; done
  probe restored
} | tee "$out/offline.txt" || true
adb shell cmd connectivity airplane-mode enable
# 这个包只有 arm64，模拟器靠转译跑；Java 侧设的环境变量传不进转译后的进程，游戏拿不到临时目录，
# 「只允许开一个」的锁文件建不出来，会一启动就退出。真机没有这一层，不需要这一步。
adb shell "setprop wrap.$pkg 'HOME=/data/data/$pkg TMPDIR=/data/data/$pkg/cache'"
adb shell getprop "wrap.$pkg"
python3 etax/poker/recon.py "$pkg" "$out" || true
adb logcat -d -v time > "$out/logcat.txt"; gzip -f "$out/logcat.txt"
