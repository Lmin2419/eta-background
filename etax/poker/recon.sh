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
# 转译加软件显卡时每个方块只画出半个，换画法试。
[ -n "${DRAW:-}" ] && printf '    export %s %s\n' ${DRAW/=/ } >> "$RUNNER_TEMP/play.rc"
adb push "$RUNNER_TEMP/play.rc" /system/etc/init/play.rc; adb shell chmod 644 /system/etc/init/play.rc
adb reboot; sleep 8; ready; rooted
adb shell "setenforce 0; mkdir -p $play; chmod 777 $play; tr '\\0' '\\n' < /proc/\$(pidof zygote64)/environ | grep -E 'HOME|TMPDIR'" || true
adb shell getprop ro.product.cpu.abilist | tee "$out/abi.txt"
if [[ -n "${PANG_APK:-}" ]]; then
  # 整条路：真的 PANG、真的引擎、真的游戏。锁文件写在 /tmp，先挂一块内存盘。
  adb shell "chmod 1777 /data/local/tmp; mkdir -p /tmp; mount -t tmpfs -o mode=1777 tmpfs /tmp"
  code=0; python3 etax/poker/e2e.py --apk "$PANG_APK" --game "$GAME_APK" --seen onboarding_seen --out "$out" --seconds "${SECONDS_:-240}" ${SHORT:+--short} || code=$?
  adb logcat -d -v time > "$out/logcat.txt"; gzip -f "$out/logcat.txt"
  exit $code
fi
timeout 200 adb install -g "$GAME_APK"
pkg=$(adb shell pm list packages | tr -d '\r' | sed -n 's/^package://p' | grep -i pokerth); echo "$pkg" | tee "$out/package.txt"
adb shell dumpsys package "$pkg" | grep -E 'versionName|minSdk|primaryCpuAbi|android.permission' | sort -u > "$out/package-info.txt"
adb shell cmd connectivity airplane-mode enable
# 「只允许开一个」的锁文件写在 /tmp，安卓根目录只读，挂一块内存盘给它。
adb shell "chmod 1777 /data/local/tmp; mkdir -p /tmp; mount -t tmpfs -o mode=1777 tmpfs /tmp; ls -ld /tmp" || true
python3 etax/poker/recon.py "$pkg" "$out" || true
adb logcat -d -v time > "$out/logcat.txt"; gzip -f "$out/logcat.txt"
