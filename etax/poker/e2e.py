#!/usr/bin/env python3
"""整条路走一遍：真的 PANG + 真的引擎 + 真的安卓版 PokerTH。只在一次性模拟器里跑，整机断网。"""
import argparse
import re
import sqlite3
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "engine" / "smoke"))
from run import APP, Smoke, check  # noqa: E402

GAME = "net.pokerth.PokerTH_QML"


class Table(Smoke):
    def adb(self, *args, data=None, timeout=45):
        return super().adb(*args, data=data, timeout=240 if args[0] == "install" else timeout)

    def texts(self):
        self.shell("uiautomator", "dump", "/data/local/tmp/ui.xml")
        nodes = ET.fromstring(self.adb("exec-out", "cat", "/data/local/tmp/ui.xml")).iter("node")
        return [(n.get("text") or n.get("content-desc") or "", n.get("bounds")) for n in nodes if n.get("text") or n.get("content-desc")]

    def press(self, *labels, tries=12):
        for _ in range(tries):
            try:
                for text, bounds in self.texts():
                    if text in labels:
                        x0, y0, x1, y1 = map(int, re.findall(r"\d+", bounds))
                        self.shell("input", "tap", (x0 + x1) // 2, (y0 + y1) // 2)
                        return
            except Exception as error:  # 页面还在动时抓不到，再来一次
                self.record("dump " + type(error).__name__)
            time.sleep(1.5)
        self.main_frame("missing")
        raise RuntimeError("missing " + "/".join(labels) + " in " + str([t for t, _ in self.texts()][:30]))

    def network(self):
        return self.shell("cmd", "connectivity", "get-package-networking-enabled", GAME)

    def short(self):
        """筹码很少、盲注很大，几手就会输光：专门看输光以后能不能自己重开。"""
        self.shell("monkey", "-p", GAME, "-c", "android.intent.category.LAUNCHER", "1")
        # 安卓版直接把 HOME 和文件名拼在一起，中间没有斜杠：/data/local/tmp/playconfig.xml。
        find = f"find /data/data/{GAME} /data/local/tmp -name '*config.xml' 2>/dev/null || true"
        path = []
        for _ in range(20):
            time.sleep(3)
            path = self.shell("sh", "-c", find).split()
            if path:
                break
        if not path:
            self.main_frame("no-config")
            self.record(self.shell("sh", "-c", f"pidof {GAME}; ls -la /data/local/tmp /data/local/tmp/play || true"))
        check(path, "the game has no config")
        time.sleep(5)
        self.shell("am", "force-stop", GAME)
        raw = self.adb("exec-out", "cat", path[0]).decode()
        for key, value in dict(StartCash=1000, FirstSmallBlind=200, NumberOfPlayers=5).items():
            raw, changed = re.subn(rf'(<{key} [^>]*value=")[^"]*', rf"\g<1>{value}", raw)
            check(changed == 1, "no " + key)
        local = self.out / "config.xml"
        local.write_text(raw)
        self.adb("push", str(local), "/data/local/tmp/seed.xml")
        self.shell("sh", "-c", f"cat /data/local/tmp/seed.xml > {path[0]}")

    def play(self, seconds):
        self.install()
        if self.args.short:
            self.short()
        self.begin("open")
        owner = self.shell("stat", "-c", "%u:%g", "/data/data/" + APP)
        prefs = f"/data/data/{APP}/shared_prefs"
        self.shell("sh", "-c", f"mkdir -p {prefs}; echo '<?xml version=\"1.0\" encoding=\"utf-8\"?><map><boolean name=\"{self.args.seen}\" value=\"true\" /></map>'"
                   f" > {prefs}/eta_hub.xml; chown -R {owner} {prefs}; restorecon -R {prefs}")
        self.shell("pm", "grant", APP, "android.permission.POST_NOTIFICATIONS")
        self.shell("am", "start", "-W", "-n", APP + "/io.github.mangi.eta.ui.MainActivity", "-a", "io.github.mangi.eta.action.OPEN_POKER")
        time.sleep(4)
        self.main_frame("page")
        self.press("开始打牌", "Start playing")
        end = time.monotonic() + seconds
        cut = False
        last = None
        hands = moves = 0
        kept = 0.0
        running = True
        broke = None
        waited = 0.0
        while time.monotonic() < end:
            time.sleep(6)
            try:
                seen = [t for t, _ in self.texts()]
            except Exception:
                continue
            state = " / ".join(t for t in seen if re.search(r"\d+ 手|Hands:|→|毫秒| ms|胜率|win chance|正在|没|Playing|Opening|could|停下|Stopped", t))
            # 输光以后要自己离桌重开，不能干等电脑打完。
            broke = (broke or time.monotonic()) if re.search(r"→ 0(?!\d)", state) else None
            waited = max(waited, time.monotonic() - broke if broke else 0)
            hands = max([hands] + [int(n) for n in re.findall(r"(?:Hands: )?(\d+)(?: 手| · Decisions)", state)])
            moves = max([moves] + [int(n) for n in re.findall(r"(?:Decisions: |出手 )(\d+)", state)])
            if state != last or time.monotonic() - kept > 20:
                if state != last:
                    self.record(state)
                last = state
                kept = time.monotonic()
                self.main_frame(f"p{int(seconds - (end - time.monotonic())):04d}")
            if any(t in ("Start playing", "开始打牌") for t in seen):
                self.record("stopped by itself")
                running = False
                break
            if not cut and GAME in self.shell("sh", "-c", "pidof " + GAME + " >/dev/null && echo " + GAME + " || true"):
                cut = "deny" in self.network()
                self.record("network while playing: " + self.network())
        self.record_events()
        check(cut, "the game was never cut off")
        if running:
            self.press("停止", "Stop")
        time.sleep(6)
        self.main_frame("stopped")
        self.record("network after: " + self.network())
        self.record("displays: " + str(len(re.findall(r"mDisplayId=", self.shell("dumpsys", "display")))))
        # 游戏自己的牌局记录：拿来逐手核对手数和手牌。
        logs = self.shell("sh", "-c", f"find /data/data/{GAME} /data/local/tmp -name '*.pdb' 2>/dev/null || true").split()
        for i, path in enumerate(logs):
            (self.out / f"game{i}.pdb").write_bytes(self.adb("exec-out", "cat", path))
        games = 0
        for path in self.out.glob("game*.pdb"):
            with sqlite3.connect(path) as db:
                games += db.execute("select count(distinct UniqueGameID) from Hand").fetchone()[0]
        self.record(f"game logs: {len(logs)}, games: {games}")
        self.record_events()
        check("allow" in self.network(), "the network was not restored")
        check(hands > 0, "no hand was played")
        check(moves > 0, "no move was made")
        self.record(f"longest wait with no chips: {waited:.0f}s")
        if self.args.short and waited < 20:
            self.record("never went broke this time, so starting over was not tried")
        check(waited < 75, "sat at the table with no chips")
        check(games > 1 or waited < 20 or not self.args.short, "never started over after going broke")
        check(waited < 60, "stayed at the table with no chips")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--game", type=Path, required=True)
    parser.add_argument("--seen", required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--short", action="store_true")
    parser.add_argument("--seconds", type=int, default=240)
    given = parser.parse_args()
    Table(SimpleNamespace(serial="emulator-5554", identity="root", apk=given.apk, fixture=given.game, out=given.out,
                          manual_driver=None, seen=given.seen, short=given.short)).play(given.seconds)
