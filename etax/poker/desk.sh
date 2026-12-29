#!/usr/bin/env bash
# 云端牌局台：官方 Linux 版 PokerTH（和安卓版同一套界面）开成手机大小的窗口，让 PANG 的打牌代码和电脑对手打。
# 装完依赖就把容器的网拔掉，游戏全程断网。
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]] || exit 64
out=build/poker; mkdir -p "$out"
lib="$(dirname "$(readlink -f "$(which kotlinc)")")/../lib"; src=app/src/main/kotlin/io/github/mangi/eta/agent/poker
prepare() { docker run -d --name desk ubuntu:26.04 sleep infinity >/dev/null; docker exec -e DEBIAN_FRONTEND=noninteractive desk bash -c 'apt-get update -qq && apt-get install -y -qq --no-install-recommends \
  xvfb xdotool openjdk-21-jre libgl1 libegl1 libopengl0 libgl1-mesa-dri libglx-mesa0 libxkbcommon-x11-0 libxcb-cursor0 libxcb-icccm4 libxcb-keysyms1 libxcb-shape0 libxcb-xinerama0 \
  libxcb-randr0 libxcb-render-util0 libxcb-image0 libxcb-xkb1 libxcb-util1 libdbus-1-3 libfontconfig1 libfreetype6 libasound2t64 libpulse0 libpulse-mainloop-glib0 libnss3 libgssapi-krb5-2 libxi6 libxtst6 libxrender1 \
  libdrm2 libgbm1 libva2 libva-drm2 libva-x11-2 libvdpau1 fonts-dejavu-core fonts-noto-cjk >/dev/null'; }
prepare & preparing=$!
# 只编不碰安卓的那几个文件，和 App 里是同一份。
kotlinc "$src"/Poker{Odds,Brain,Policy,PolicyTable,Advisor,Glyphs,Table,Player}.kt etax/poker/Desk.kt -cp "$lib/kotlinx-coroutines-core-jvm.jar" -include-runtime -d "$RUNNER_TEMP/desk.jar"
wait $preparing
docker cp "$GAME" desk:/game.AppImage; docker cp "$RUNNER_TEMP/desk.jar" desk:/desk.jar
docker cp "$lib/kotlinx-coroutines-core-jvm.jar" desk:/co.jar; docker cp etax/poker/table.sh desk:/table.sh
docker network disconnect bridge desk
docker exec desk timeout 5 bash -c '</dev/tcp/1.1.1.1/443' 2>/dev/null && { echo 还有网，不开局; exit 1; }
docker exec -e W="$W" -e H="$H" -e SCALE="$SCALE" -e LANG_CODE="$LANG_CODE" -e SPEED="$SPEED" -e SECONDS_="$SECONDS_" -e STYLE="$STYLE" -e PLAYERS="$PLAYERS" -e CASH="$CASH" -e BLIND="$BLIND" -e DARK="$DARK" desk bash /table.sh || true
docker cp desk:/out/. "$out/"
