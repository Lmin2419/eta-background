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
  -writable-system -no-snapshot -wipe-data -gpu "${GPU:-swiftshader_indirect}" -accel on > "$RUNNER_TEMP/emu.log" 2>&1 &
pid=$!; trap 'kill $pid 2>/dev/null || true; tail -5 "$RUNNER_TEMP/emu.log" || true' EXIT
export ANDROID_SERIAL=emulator-5554
timeout 200 adb wait-for-device
timeout 200 adb shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
# 刚开机时 adbd 偶尔还没准备好，切 root 会被断开。
for _ in 1 2 3 4 5 6; do adb root >/dev/null 2>&1 || true; sleep 3; timeout 60 adb wait-for-device; [[ "$(adb shell id -u | tr -d '\r')" == 0 ]] && break; done
# 2.1.12 只有 arm64，模拟器靠转译跑：Java 侧设的 HOME / TMPDIR 传不进转译后的进程，「只允许开一个」的锁文件
# 建不出来，游戏一启动就退出。真机没有这一层。这里让 init 一开机就把两个变量给所有应用。
play=/data/local/tmp/play
ready() { timeout 240 adb wait-for-device; timeout 240 adb shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'; }
rooted() { for _ in 1 2 3 4 5 6; do adb root >/dev/null 2>&1 || true; sleep 3; timeout 60 adb wait-for-device; [[ "$(adb shell id -u | tr -d '\r')" == 0 ]] && return; done; return 1; }
adb remount 2>&1 | tail -3 || true
adb reboot; sleep 8; ready; rooted; adb remount 2>&1 | tail -3
printf 'on early-init\n    export HOME %s\n    export TMPDIR %s\n' $play $play > "$RUNNER_TEMP/play.rc"
adb push "$RUNNER_TEMP/play.rc" /system/etc/init/play.rc; adb shell chmod 644 /system/etc/init/play.rc
adb reboot; sleep 8; ready; rooted
adb shell "setenforce 0; mkdir -p $play; chmod 777 $play; tr '\\0' '\\n' < /proc/\$(pidof zygote64)/environ | grep -E 'HOME|TMPDIR'" || true
adb shell getprop ro.product.cpu.abilist | tee "$out/abi.txt"
timeout 200 adb install -g "$GAME_APK"
pkg=$(adb shell pm list packages | tr -d '\r' | sed -n 's/^package://p' | grep -i pokerth); echo "$pkg" | tee "$out/package.txt"
adb shell dumpsys package "$pkg" | grep -E 'versionName|minSdk|primaryCpuAbi|android.permission' | sort -u > "$out/package-info.txt"
# 只断这一个应用的网：断前能连，断后它连不上、别的应用照常，恢复后又能连。
front=com.google.android.apps.messaging
uid=$(adb shell cmd package list packages -U "$front" | tr -d '\r' | sed -n "s/^package:$front uid://p")
reach() { adb shell "su $1 sh -c 'toybox nc -w 4 $2 </dev/null >/dev/null 2>&1; echo rc=\$?'" | tr -d '\r'; }
probe() { echo "$1 game=$(reach "$uid" '1.1.1.1 443') shell=$(reach 2000 '1.1.1.1 443')"; }
{
  # 安卓 15 起不在前台的应用本来就没网，先把一个普通应用放到前台，拿它来量。
  adb shell monkey -p "$front" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
  adb shell dumpsys activity activities | grep -m1 topResumedActivity
  probe before
  for c in get-chain3-enabled "set-chain3-enabled true" get-chain3-enabled "get-package-networking-enabled $front" \
    "set-package-networking-enabled false $front" "get-package-networking-enabled $front"; do echo "[$c] $(adb shell "su 2000 cmd connectivity $c" 2>&1 | head -3)"; done
  probe cut
  for c in "set-package-networking-enabled true $front" "get-package-networking-enabled $front" "set-chain3-enabled false"; do echo "[$c] $(adb shell "su 2000 cmd connectivity $c" 2>&1 | head -3)"; done
  probe restored
} | tee "$out/offline.txt" || true
adb shell cmd connectivity airplane-mode enable
# 转译后的游戏到底卡在哪个文件上：看它自己发出的系统调用。
adb shell "chmod 1777 /data/local/tmp; [ -d /tmp ] && mount -t tmpfs -o mode=1777 tmpfs /tmp; ls -ld /tmp /data/local/tmp; which strace" > "$out/trace-setup.txt" 2>&1 || true
adb shell 'timeout 60 strace -f -s 200 -e trace=openat,unlinkat,flock,fcntl,exit_group -o /data/local/tmp/trace.txt -p $(pidof zygote64)' > "$RUNNER_TEMP/strace.log" 2>&1 &
sleep 2
python3 etax/poker/recon.py "$pkg" "$out" || true
adb shell "grep -E 'lock|/tmp|exit_group' /data/local/tmp/trace.txt" > "$out/trace.txt" 2>/dev/null || true; tail -c 2000 "$RUNNER_TEMP/strace.log" >> "$out/trace-setup.txt" || true
adb logcat -d -v time > "$out/logcat.txt"; gzip -f "$out/logcat.txt"
