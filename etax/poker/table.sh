#!/usr/bin/env bash
# 在没有网的容器里：开虚拟屏、开游戏、打牌。
export HOME=/root DISPLAY=:7 QT_QPA_PLATFORM=xcb QT_SCALE_FACTOR="$SCALE" QT_SCALE_FACTOR_ROUNDING_POLICY=PassThrough LIBGL_ALWAYS_SOFTWARE=1
mkdir -p /out; cd /; chmod +x game.AppImage; ./game.AppImage --appimage-extract >/dev/null
Xvfb :7 -screen 0 "${W}x${H}x24" >/dev/null 2>&1 & sleep 2
start() { ./squashfs-root/AppRun > /out/game.log 2>&1 & sleep "$1"; for _ in 1 2 3; do xdotool search --onlyvisible --name PokerTH windowmove 0 0 windowsize "$W" "$H" || true; sleep 1; done; }
start 10; pkill -f squashfs-root || true; sleep 2
config=$(find / -name config.xml -path '*okerth*' -not -path '/proc/*' 2>/dev/null | head -1); echo "config $config"
set_() { sed -i -E "s|(<$1 [^>]*value=\")[^\"]*|\1$2|" "$config"; grep -o "<$1 [^>]*>" "$config"; }
set_ GameSpeed "$SPEED"; set_ PlaySoundEffects 0; set_ NumberOfPlayers "$PLAYERS"; set_ StartCash "$CASH"; set_ FirstSmallBlind "$BLIND"; set_ DarkMode "${DARK:-1}"; [ -n "$LANG_CODE" ] && set_ Language "$LANG_CODE"
start 8
java -cp /desk.jar:/co.jar io.github.mangi.eta.agent.poker.DeskKt /out "$W" "$H" "$SCALE" "$SECONDS_" "$STYLE" 2>&1 | tee /out/desk.log
cp "$config" /out/; find / -name '*.pdb' -path '*okerth*' -not -path '/proc/*' -exec cp {} /out/ \; 2>/dev/null
