"""Six offline acceptance steps. Operate only on a fresh eta_smoke Android emulator."""
import argparse
import base64
import hashlib
import io
import json
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

from PIL import Image

PKG = "io.github.mangi.etax.smoke"
COMPONENT = PKG + "/.SmokeActivity"
ENGINE = "/data/local/tmp/eta"
APP = "io.github.mangi.etax"
OBSERVER = APP + "/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
LOG = ENGINE + "/vdrive.log"
COLORS = {"initial": (160, 64, 64), "clicked": (64, 128, 80), "typed": (64, 80, 160)}

# Ten read-only lookups from the JVM matrix. Hash the expected visible label,
# not the tapped index. An incorrect mapping or answer must fail independently.
EXAM = ("字号 · 默认", "刷新率 · 120 Hz", "亮度 · 64%", "休眠 · 一分钟", "护眼 · 已开启",
        "小陈 · 周五见", "小陈同事 · 下午开会", "接龙群 · 还剩三名", "家人 · 到了", "项目组 · 已归档")
for result in EXAM:
    code = 0
    for ch in result:
        code = (code * 31 + ord(ch)) & 0xffffff
    COLORS[result] = (code >> 16, code >> 8 & 255, code & 255)


def check(condition, why):
    if not condition:
        raise RuntimeError(why)


def wait_for(read, description, seconds=12):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        value = read()
        if value:
            return value
        time.sleep(.35)
    raise RuntimeError("timed out waiting for " + description)


def fixture_input(dump, display):
    # Only windows on this particular synthetic display. A splash/transition layer can
    # have the same task name as its content but no input channel of its own.
    states = []
    for line in dump.splitlines():
        if PKG + "/" not in line or "touchableRegion=" not in line:
            continue
        if not re.search(rf"\bdisplayId={display}\b", line):
            continue
        flags = re.findall(r"\b(?:DROP_INPUT(?:_IF_OBSCURED)?|NOT_TOUCHABLE|NOT_VISIBLE|NO_INPUT_CHANNEL)\b", line)
        if re.search(r"touchableRegion=(?:<empty>|empty|\[\]|,)", line, re.I):
            flags.append("EMPTY_REGION")
        states.append("+".join(sorted(set(flags))) or "ready")
    if not states:
        return "absent"
    # A second *visible* window that drops input must still prevent delivery.
    if "ready" in states and not any("DROP_INPUT" in state and "NOT_VISIBLE" not in state for state in states):
        return "ready"
    return "blocked:" + ",".join(states)


class Smoke:
    def __init__(self, args):
        self.args = args
        self.stage = "00-emulator"
        self.session = "eta-smoke:first"
        self.out = args.out
        self.out.mkdir(parents=True, exist_ok=True)
        self.verified_avd = False
        self.recents_task = None
        self.home_task = self.launcher_uid = None

    def adb(self, *args, data=None, timeout=45):
        return subprocess.run(["adb", "-s", self.args.serial, *map(str, args)], input=data,
                              stdout=subprocess.PIPE, check=True, timeout=timeout).stdout

    def shell(self, *args):
        return self.adb("shell", shlex.join(map(str, args))).decode().strip()

    def begin(self, name):
        if self.verified_avd and self.stage[:2].isdigit() and self.stage != "00-emulator":
            self.record_events()
            (self.out / (self.stage + "-events.txt")).write_bytes((self.out / "vdrive.log").read_bytes())
        self.stage = name
        self.record("STEP " + name)

    def record(self, text):
        print(text, flush=True)
        with (self.out / "report.txt").open("a", encoding="utf8") as log:
            log.write(text + "\n")

    def rpc(self, command, *, accept=(), **args):
        payload = json.dumps(dict(cmd=command, sessionId=self.session, **args), separators=(",", ":"))
        # Credential stays on the emulator and is never part of the host command or logs.
        script = ('IFS= read -r request; '
                  'printf \'{"auth":"%s",%s\\n\' "$(cat /data/local/tmp/eta/engine.token)" '
                  '"${request#\\{}" | nc -w 15 127.0.0.1 8733 | head -1')
        raw = self.adb("shell", "sh -c " + shlex.quote(script), data=(payload + "\n").encode()).strip()
        check(raw.startswith(b"RESULT:"), command + " returned no engine response")
        reply = json.loads(raw[7:])
        if not reply.get("ok") and reply.get("code") not in accept:
            # Never print the detail. Only classify known framework failures.
            detail = str(reply.get("error", "")).partition(":")[0]
            allowed = {"SecurityException", "IllegalArgumentException", "IllegalStateException",
                       "NoSuchMethodException", "NoSuchMethodError", "NullPointerException",
                       "InvocationTargetException", "ClassNotFoundException", "IOException",
                       "UnsupportedOperationException", "NoClassDefFoundError", "LinkageError"}
            category = detail if detail in allowed else "unknown"
            if reply.get("code") == "ROOT_DISPLAY_PACKAGE_UNSUPPORTED":
                category = "ROOT_DISPLAY_PACKAGE_UNSUPPORTED"
            if str(reply.get("error", "")).startswith("IllegalStateException: INPUT_REJECTED"):
                category = "INPUT_REJECTED"
            self.record(f"{command} failed: {category}, elapsed={int(reply.get('ms', -1))}")
            if category == "INPUT_REJECTED" and command == "tap" and self.stage == "04-input":
                self.input_diagnosis(args["displayId"])
                # No replay. Exercise subsequent stages only if observation proves that
                # this isolated fixture is still in its initial state. Stage 4 remains red.
                return {"ok": False, "rejected": True}
            raise RuntimeError(f"{command}: {reply.get('code', 'failed')}")
        return reply

    def input_diagnosis(self, display):
        dump = self.shell("dumpsys", "input")
        self.record(f"InputDispatcher display={display} fixture={fixture_input(dump, display)}")
        logs = self.shell("logcat", "-d", "-t", "500", "-s", "InputDispatcher", "EtaBackgroundInput")
        for signal, pattern in {
            "NO_TARGET": r"no touchable window|no touched window|no touchable target",
            # A dumped touchOcclusionMode is a window property, not a dropped touch.
            "TOUCH_OCCLUDED": r"dropping untrusted touch event|touch occlusion (?:blocked|detected)",
            "POINTER_STILL_DOWN": r"invalid down event[^\n]*already down",
            "INCONSISTENT": r"inconsistent event:.*?reason:",
            "DROP": r"dropping|drop_input",
            "PERMISSION": r"permission denied|permission violation",
            "STREAM": r"already down|invalid motion",
            "REJECTED_DOWN": rf"DOWN rejected on display {display}\b",
            "REJECTED_UP": r"release after cancel failed",
        }.items():
            count = len(re.findall(pattern, logs, re.I))
            self.record(f"dispatcher_recent {signal} count={count}")

    def record_window_state(self, label, state):
        # Window titles, node text and arbitrary engine messages never enter artifacts.
        reason = state.get("reason") or state.get("code") or "UNKNOWN"
        if not isinstance(reason, str) or not re.fullmatch(r"[A-Z_]{1,60}", reason):
            reason = "UNKNOWN"
        windows = state.get("windows", [])
        fixture = [w for w in windows if w.get("package") == PKG]
        with (self.out / "report.txt").open("a", encoding="utf8") as log:
            entry = (f"{label}: {reason} windows={len(windows)} fixture={len(fixture)} "
                     f"visible={any(w.get('visible') for w in fixture)} "
                     f"focused={any(w.get('focused') for w in fixture)}")
            print(entry, flush=True)
            log.write(entry + "\n")

    def main_frame(self, name):
        frame = self.adb("exec-out", "screencap", "-p")
        (self.out / (name + ".png")).write_bytes(frame)
        return frame

    def resumed_fixture_task(self, display):
        dump = self.shell("dumpsys", "activity", "activities")
        parts = re.split(r"(?m)^\s*Display #(\d+)\b", dump)
        for number, section in zip(parts[1::2], parts[2::2]):
            if int(number) != display:
                continue
            resumed = re.search(
                rf"(?im)(?:topResumedActivity|mResumedActivity|ResumedActivity)[^\n]*"
                rf"{re.escape(PKG)}/[^\n]*\bt(\d+)\b", section
            )
            if resumed:
                return int(resumed.group(1))
        return None

    def fixture_visible(self, display, task):
        return self.resumed_fixture_task(display) == task

    @staticmethod
    def dimensions(frame, expected):
        with Image.open(io.BytesIO(frame)) as image:
            image = image.convert("RGB")
            w, h = image.size
            # Test three interior pixels of the swatch. Status bars and clock cannot satisfy this.
            for fraction in (.3, .5, .7):
                sample = image.getpixel((int(w * fraction), h // 4))
                if max(abs(a - b) for a, b in zip(sample, COLORS[expected])) > 8:
                    return None
            return w, h

    def hidden_frame(self, name, display, color):
        def capture():
            reply = self.rpc("shot", accept=("NO_FRAME", "FRAME_TIMEOUT"), format="png", scale=.5)
            if not reply.get("ok"):
                return None
            check(reply["displayId"] == display, "screenshot display changed")
            path = reply["path"]
            check(re.fullmatch(r"/data/local/tmp/eta/shots/[\w-]+/shot\.png", path), "unexpected screenshot path")
            frame = self.adb("exec-out", "cat", path)
            (self.out / (name + ".png")).write_bytes(frame)
            size = self.dimensions(frame, color)
            return (reply, size) if size else None
        return wait_for(capture, f"{color} fixture on display {display}")

    def exam(self, display, task):
        location = "04-hidden" if display else "05-main"
        expected = "typed"
        for index in range(len(EXAM) + 2):
            name = f"{location}-lookup-{index:02d}"
            if display:
                frame, (w, h) = self.hidden_frame(name, display, expected)
            else:
                w, h = wait_for(lambda: self.dimensions(self.main_frame(name), expected), name)
            if index:
                self.record(f"{name}: verified {expected}")
            if index > len(EXAM):
                break
            if index == len(EXAM):
                # Clear transient result and verify the independent text test is still blue.
                x, y, expected = w // 2, h // 4, "typed"
            else:
                expected = EXAM[index]
                # Detect actual rendered cell bounds, independent of density and system insets.
                with Image.open(self.out / (name + ".png")) as image:
                    pixels = image.convert("RGB").load()
                    target = (40 + 18 * index, 69, 127)
                    points = [(x, y) for y in range(h // 2, h, 3) for x in range(0, w, 3)
                              if pixels[x, y] == target]
                check(len(points) >= 16, f"missing query cell {index}")
                xs, ys = zip(*points)
                x, y = (min(xs) + max(xs)) // 2, (min(ys) + max(ys)) // 2
            check(self.fixture_visible(display, task), f"fixture changed during {name}")
            if display:
                self.rpc("tap", x=x, y=y, coordinateSpace="screenshot", displayId=display,
                         frameId=frame["frameId"], expectedGeometry=frame["geometry"])
            else:
                self.shell("input", "-d", "0", "tap", x, y)

    def set_identity(self, root):
        # The disposable Android 16/17 emulator can close adbd while replying to
        # the root request. Reconnect and check the actual UID before *any*
        # install. Never substitute an unprivileged run for the root suite.
        sdk = self.shell("getprop", "ro.build.version.sdk") if root else None
        if root and sdk in ("36", "37"):
            self.adb("shell", "am wait-for-broadcast-idle", timeout=60)
            try:
                self.adb("root")
            except subprocess.CalledProcessError:
                self.adb("wait-for-device")
                check(self.adb("emu", "avd", "name").decode().splitlines()[0] == "eta_smoke" and
                      self.shell("getprop", "ro.kernel.qemu") == "1" and
                      self.shell("getprop", "ro.build.type") == "userdebug" and
                      self.shell("getprop", "ro.build.version.sdk") == sdk, "emulator changed")
                uid = self.shell("id", "-u")
                check(uid in ("0", "2000"), "unexpected adb identity")
                self.record("ADB root transport closed; reconnected uid=" + uid)
                if uid == "2000":
                    self.adb("root")
        else:
            self.adb("root" if root else "unroot")
        self.adb("wait-for-device")
        check(self.shell("id", "-u") == ("0" if root else "2000"), "unexpected adb identity")

    def install(self):
        check(re.fullmatch(r"emulator-\d+", self.args.serial), "an explicit emulator serial is required")
        check(self.adb("emu", "avd", "name").decode().splitlines()[0] == "eta_smoke", "expected the disposable eta_smoke AVD")
        check(self.shell("getprop", "ro.kernel.qemu") == "1" and self.shell("getprop", "ro.build.type") == "userdebug",
              "requires a userdebug emulator")
        root = self.args.identity == "root"
        self.set_identity(root)
        check(self.shell("sh", "-c", "test ! -e " + ENGINE + " && echo clean") == "clean", "wipe the disposable AVD first")
        self.verified_avd = True
        self.begin("01-install")
        self.record("AVD API " + self.shell("getprop", "ro.build.version.sdk"))
        self.adb("install", "-t", self.args.apk, timeout=120)
        self.adb("install", self.args.fixture)
        self.shell("cmd", "connectivity", "airplane-mode", "enable")
        check(self.shell("settings", "get", "global", "airplane_mode_on") == "1", "AVD is not offline")
        self.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.shell("wm", "dismiss-keyguard")
        # Exercise the real debug APK's observer and private asset staging. Its installer
        # pairs both sides on-device. The host never creates or reads pairing material.
        previous = self.shell("settings", "get", "secure", "enabled_accessibility_services")
        check(previous in ("", "null"), "expected a clean AVD accessibility configuration")
        self.shell("settings", "put", "secure", "enabled_accessibility_services", OBSERVER)
        self.shell("settings", "put", "secure", "accessibility_enabled", "1")
        stage = "/data/user/0/" + APP + "/files/eta-engine-stage"
        with zipfile.ZipFile(self.args.apk) as apk:
            build = apk.read("assets/vdrive.version").decode().strip()
            digest = hashlib.sha256(apk.read("assets/vdrive.dex")).hexdigest()
        if not root:
            # Only this synthetic debuggable package. Stage locally on the disposable AVD.
            stage = "/data/local/tmp/eta-smoke-stage"
            self.shell("mkdir", "-m", "700", stage)
        # Engine.stageAssets obtains its credential *before* it atomically moves the five payloads.
        # On a cold device the old test sometimes copied a nearly empty directory.
        payload = ("vdrive.dex", "vdrive.version", "vd.sh", "install_vdrive.sh", "check_pair.sh")
        def staged():
            prefix = "" if root else "run-as " + APP + " "
            source = stage if root else "files/eta-engine-stage"
            guard = " && ".join(prefix + "test -s " + source + "/" + name for name in payload)
            return self.shell("sh", "-c", guard + " && echo ready || true") == "ready"

        wait_for(staged, "debug app observer to stage its packaged engine", seconds=35)
        if not root:
            self.shell("sh", "-c", "umask 077; set -o pipefail; run-as " + APP +
                       " tar -C files/eta-engine-stage -cf - " + " ".join(payload) +
                       " engine.token | tar -C " + stage + " -xf -")
        # Double-check the public engine binary only. Credentials never leave the AVD.
        check(self.shell("sha256sum", stage + "/vdrive.dex").split()[0] == digest, "staged dex mismatch")
        self.record("deploy uid=" + self.shell("id", "-u"))
        try:
            deployed = self.shell("sh", stage + "/install_vdrive.sh", stage)
            for step in re.findall(r"^ETA_ENGINE_DURATION=((?:VERIFY|STOP|REPLACE|START|HANDSHAKE|ROLLBACK|RESTORE)_\d+ms)\r?$",
                                   deployed, re.MULTILINE):
                self.record("engine phase " + step)
        except subprocess.CalledProcessError as exc:
            # Never print the shell transcript, environment, token, or argv.
            data = (exc.stdout or b"").decode(errors="replace")
            codes = re.findall(r"^ETA_ENGINE_ERROR=([A-Z_]{1,48})\r?$", data, re.MULTILINE)
            self.record(f"install exit={exc.returncode} errors={','.join(codes) or 'unreported'}")
            raise
        if not root:
            self.shell("rm", "-rf", stage)
        status = self.rpc("status")
        check(status.get("healthy") and status["build"] == build and status["dexSha256"] == digest,
              "installed dex or BUILD differs from debug APK")
        self.main_frame(self.stage)

    @staticmethod
    def swatch_in_overview(frame, color):
        # Pixel Launcher may expose its Screenshot/Select actions but omit task_view
        # semantics. Identify only our synthetic card, with a swatch over a dark panel.
        with Image.open(io.BytesIO(frame)) as image:
            width, height = image.size
            grid = image.convert("RGB").resize((100, 180), Image.Resampling.NEAREST)
        def matches(pixel, target):
            return max(abs(a - b) for a, b in zip(pixel, target)) <= 8
        points = [(x, y) for y in range(180) for x in range(100)
                  if matches(grid.getpixel((x, y)), COLORS[color])]
        if not points:
            return None
        left, right = min(x for x, _ in points), max(x for x, _ in points)
        top, bottom = min(y for _, y in points), max(y for _, y in points)
        w, h = right - left + 1, bottom - top + 1
        if not 25 <= w <= 90:
            return None
        if not (15 <= h <= 100 and bottom + h // 2 < 180):
            return None
        if len(points) < w * h * .9:
            return None
        center = (left + right) // 2
        if not matches(grid.getpixel((center, bottom + h // 2)), (32, 32, 32)):
            return None
        return center * width // 100, (top + h // 2) * height // 180

    @staticmethod
    def compact_control_card(frame, color):
        # The Android 17 control uses a small launcher tile whose title covers
        # part of the upper swatch. Require the two panels and all ten answer
        # buttons in order. This is only the main-display control after 06.
        with Image.open(io.BytesIO(frame)) as image:
            rgb = image.convert("RGB")
        width, height = rgb.size
        pixels = rgb.load()
        points = [(x, y) for y in range(0, height, 2) for x in range(0, width, 2)
                  if pixels[x, y] == COLORS[color]]
        if not points:
            return None
        left, right = min(x for x, _ in points), max(x for x, _ in points) + 2
        top, bottom = min(y for _, y in points), max(y for _, y in points) + 2
        w, h = right - left, 2 * (bottom - top)
        if not (.25 <= w / width <= .9 and .2 <= h / height <= .9 and top + h <= height):
            return None

        def match(x, y, expected):
            pixel = rgb.getpixel((left + int(w * x), top + int(h * y)))
            return max(abs(a - b) for a, b in zip(pixel, expected)) <= 8

        for x in (.12, .24, .36, .48, .60, .72, .84):
            for y in (.22, .28, .34, .4, .46):
                if not match(x, y, COLORS[color]) or not match(x, .75, (32, 32, 32)):
                    return None
        for i in range(10):
            if not match(.07 + .18 * (i % 5), (.92, .965)[i // 5], (40 + i * 18, 69, 127)):
                return None
        return left + w // 2, top + h // 3

    def overview_card(self, color, name="06-overview", *, require_swatch=False):
        result = self.shell("uiautomator", "dump", "/data/local/tmp/eta-smoke-overview.xml")
        if "dumped" not in result.lower():
            return None
        root = ET.fromstring(self.shell("cat", "/data/local/tmp/eta-smoke-overview.xml"))
        # Android 17 launchers can expose a new card view or no card at all.
        # Record only counts. No XML, task titles or unrelated accessibility content.
        nodes = list(root.iter("node"))
        cards = sum(n.get("resource-id", "").endswith(":id/task_view") for n in nodes)
        labels = sum("Eta Smoke" in n.get("content-desc", "") + n.get("text", "") for n in nodes)
        launchers = sum("launcher" in n.get("package", "").lower() for n in nodes)
        self.record(f"{name} nodes={len(nodes)} launcher={launchers} cards={cards} fixtures={labels}")
        sample = self.main_frame(name + "-sample")
        if require_swatch and name == "control-overview" and not cards and launchers == len(nodes) and labels:
            point = self.compact_control_card(sample, color)
            if point:
                self.record("CONTROL main: compact launcher tile, both panels and ten buttons verified")
                return point
        for node in root.iter("node"):
            if not node.get("resource-id", "").endswith(":id/task_view"):
                continue
            if not any("Eta Smoke" in (n.get("content-desc", "") + " " + n.get("text", "")) for n in node.iter()):
                continue
            match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
            if match:
                x, y, right, bottom = map(int, match.groups())
                if right > x and bottom > y:
                    if not require_swatch:
                        return (x + right) // 2, (y + bottom) // 2
                    point = self.swatch_in_overview(self.main_frame(name), color)
                    if point and x <= point[0] < right and y <= point[1] < bottom:
                        return point
        actions = {value.strip().lower() for n in root.iter("node")
                   if "launcher" in n.get("package", "").lower()
                   for value in (n.get("text", ""), n.get("content-desc", ""),
                                 n.get("resource-id", "").split("/")[-1].removeprefix("action_"))}
        if {"screenshot", "select"} <= actions:
            return self.swatch_in_overview(self.main_frame(name), color)
        return None

    def main_fixture_button(self):
        path = "/data/local/tmp/eta-smoke-main.xml"
        if "dumped" not in self.shell("uiautomator", "dump", path).lower():
            return None
        root = ET.fromstring(self.shell("cat", path))
        for node in root.iter("node"):
            if node.get("package") != PKG or node.get("content-desc") != "Arm smoke input":
                continue
            bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
            if bounds:
                left, top, right, bottom = map(int, bounds.groups())
                if right > left and bottom > top:
                    return (left + right) // 2, (top + bottom) // 2
        return None

    def home_to_overview(self, name):
        # HOME and APP_SWITCH back-to-back can arrive in the same launcher transition.
        # Only act on the AVD's main display and wait for a real launcher window first.
        self.shell("input", "-d", "0", "keyevent", "KEYCODE_HOME")
        def launcher_ready():
            return any("mCurrentFocus=" in line and "launcher" in line.lower()
                       for line in self.shell("dumpsys", "window").splitlines())
        wait_for(launcher_ready, "launcher focus before " + name)
        self.home_task = self.launcher_uid = None
        # Probe only the disposable AVD's current launcher. Never persist its window dump.
        try:
            windows = self.shell("dumpsys", "window")
            focus = re.search(r"mCurrentFocus=[^\n]*?\bu0 ([\w.]+)/", windows)
            if focus and "launcher" in focus[1].lower():
                packages = self.shell("cmd", "package", "list", "packages", "-U", focus[1])
                uid = re.search(rf"(?m)^package:{re.escape(focus[1])}\s+uid:(\d+)$", packages)
                if uid:
                    self.launcher_uid = int(uid[1])
            tasks = re.split(r"(?m)^\s*Display #(\d+)\b", self.shell("dumpsys", "activity", "activities"))
            for number, section in zip(tasks[1::2], tasks[2::2]):
                home = re.search(r"Task\{[0-9a-f]+ #(\d+) type=home\b", section)
                if number == "0" and home:
                    self.home_task = int(home[1])
        except subprocess.CalledProcessError:
            self.record(name + " launcher metadata unavailable")
        self.main_frame(name + "-home")
        if self.recents_task is not None:
            task = self.recents_task[0]
            records = self.shell("dumpsys", "activity", "recents")
            entries = re.findall(r"(?m)^\s*\*?\s*Recent #\d+: Task\{[^\n]*? #(\d+)\b", records)
            self.record(f"{name} system recent tasks={len(entries)} fixture={entries.count(str(task))}")
        self.shell("input", "-d", "0", "keyevent", "KEYCODE_APP_SWITCH")
        self.main_frame(name + "-opening")

    def launcher_taps(self, task):
        # Launcher3 TaskView.launchAsStaticTile logs after a successful startActivityFromRecents.
        # Missing debug logs are inconclusive. They never count as a takeover.
        if not self.verified_avd or self.launcher_uid is None:
            return None
        message = rf"launchAsStaticTile - startActivityFromRecents: \[{task}\]"
        try:
            lines = self.shell("logcat", "-b", "main", "-v", "epoch", "-d", "-t", "2000",
                               f"--uid={self.launcher_uid}", "-e", message, "-s", "TaskView:D")
        except subprocess.CalledProcessError:
            return None
        return {line for line in lines.splitlines() if re.search(rf"\bTaskView\s*:\s*{message}$", line)}

    def record_launcher_taps(self, task, before, label):
        after = self.launcher_taps(task)
        count = len(after - before) if after is not None and before is not None else "unknown"
        self.record(f"{label} launcher_static_launches={count}")

    def main_overview_control(self):
        # Stage 06 and its final log are already immutable. Compare the same card,
        # not a second activity in the carousel. Never satisfy stage 06 via this RPC.
        task, display, expected = self.recents_task
        if self.fixture_visible(display, task):
            self.record(f"CONTROL presenting original task {task} after evidence was saved")
            self.rpc("finish", mode="notify")
            self.rpc("release_session", keep=True)
            self.rpc("present_completed", runId="eta-resume", package=PKG, accept=("HANDOFF_PENDING",))
        wait_for(lambda: self.fixture_visible(0, task) and self.main_fixture_button(),
                 "original fixture task on main before control")
        wait_for(lambda: self.dimensions(self.main_frame("control-main"), expected),
                 "original fixture color on main")
        self.home_to_overview("control")
        card = wait_for(lambda: self.overview_card(expected, "control-overview", require_swatch=True),
                        "full original fixture card on main")
        launches = self.launcher_taps(task)
        signals = self.task_signals(task)
        self.record(f"CONTROL main task={task} card tap x={card[0]} y={card[1]}")
        self.shell("input", "-d", "0", "tap", *card)
        wait_for(lambda: self.fixture_visible(0, task) and self.main_fixture_button(),
                 "same control task and its live button after Overview tap")
        check(self.dimensions(self.main_frame("control-returned"), expected), "control lost its state")
        delta = self.task_signals(task) - signals
        self.record_launcher_taps(task, launches, "CONTROL")
        for event in ("wm_task_moved", "wm_task_to_front", "wm_task_display_changed"):
            self.record(f"CONTROL {event} count={sum(event in line for line in delta)}")
        self.record(f"PASS CONTROL main: original task {task} and live fixture restored")

    def recents_counts(self, task, display):
        log = self.shell("cat", LOG)
        return (len(re.findall(rf"\bevent=recents_takeover task={task} from={display}\b", log)),
                len(re.findall(rf"\bevent=recents_raise_ignored task={task}\b", log)),
                len(re.findall(rf"\bevent=recents_raise_signal task={task}\b", log)),
                len(re.findall(rf"\bevent=recents_restart_signal task={task} display={display}\b", log)))

    def task_signals(self, task, moves=None):
        # Count events after the tap only. A task id can coincide with a user/display id.
        lines = self.shell("logcat", "-b", "events", "-v", "epoch", "-d", "-t", "500")
        if moves is not None:
            moves.extend(line for line in lines.splitlines() if "wm_task_moved" in line)
        return {line for line in lines.splitlines() if self.matches_task(line, task)}

    def count_home_pairs(self, task, display, changes, moves):
        # Android 16 startActivityFromRecents promotes the primary Home root first.
        # Look for new adjacent moves on one system thread within 100 ms.
        if self.home_task is None:
            return "unknown"
        prefix = r"^\s*(\d+\.\d+)\s+(\d+)\s+(\d+)\s+I\s+wm_task_moved\s*:\s*\["
        first = re.compile(prefix + rf"{self.home_task},{self.home_task},0,1,-?\d+\]")
        second = re.compile(prefix + rf"{task},{task},{display},1,-?\d+\]")
        count = 0
        for left, right in zip(moves, moves[1:]):
            a, b = first.match(left), second.match(right)
            if (a and b and a.groups()[1:] == b.groups()[1:] and right in changes
                    and 0 <= float(b[1]) - float(a[1]) <= 0.1):
                count += 1
        return count

    @staticmethod
    def matches_task(line, task):
        # Framework EventLogTags: to_front = [user,task,display], moved =
        # [task,root,display,toTop,index]. The root and user fields are not task IDs.
        return bool(re.search(
            rf"\b(?:wm_task_to_front\s*:\s*\[\d+,|wm_task_(?:moved|removed|created|display_changed)\s*:\s*\[){task}(?:,|\])",
            line))

    def tap_overview(self, card, task, display, attempt):
        before = self.recents_counts(task, display)
        launches = self.launcher_taps(task)
        previous_moves = []
        signals = self.task_signals(task, previous_moves)
        self.shell("input", "-d", "0", "tap", *card)
        time.sleep(2)
        after = self.recents_counts(task, display)
        moves = []
        changes = self.task_signals(task, moves) - signals
        new_moves = [line for line in moves if line not in previous_moves]
        pairs = self.count_home_pairs(task, display, changes, new_moves)
        hints = len(re.findall(rf"\bevent=recents_hint task={task} display={display}\b", self.shell("cat", LOG)))
        self.record(f"06-events tap={attempt} consecutive_home_task_moves={pairs} directions_requested={hints}")
        self.record_launcher_taps(task, launches, f"06-events tap={attempt}")
        for signal in ("wm_task_moved", "wm_task_to_front", "wm_task_removed", "wm_task_created",
                       "wm_task_display_changed"):
            count = sum(signal in line for line in changes)
            self.record(f"06-events tap={attempt} {signal} count={count}")
        for line in sorted(changes):
            moved = re.search(r"\bwm_task_moved\s*:\s*\[(\d+),(\d+),(\d+),([01]),(-?\d+)\]", line)
            if moved:
                self.record(f"06-move task={moved[1]} root={moved[2]} display={moved[3]} top={moved[4]}")
        self.main_frame(f"06-after-{attempt}")
        self.record(f"06-task after tap main={self.resumed_fixture_task(0)} hidden={self.resumed_fixture_task(display)}")
        self.record(f"06-recents tap {attempt} x={card[0]} y={card[1]} task={task} "
                    f"takeover={before[0]}->{after[0]} ignored={before[1]}->{after[1]} "
                    f"raised={before[2]}->{after[2]} restarted={before[3]}->{after[3]}")

    def check_parked_preview(self, display, task):
        def assert_parked():
            status = self.rpc("status")
            matching = [s for s in status["sessions"] if s["sessionId"] == self.session and s["package"] == PKG]
            check(len(matching) == 1 and matching[0]["displayId"] == display and matching[0]["parked"]
                  and not any(matching[0][key] for key in ("capturing", "closing", "takenOver", "handingOver")),
                  "expected original parked session with capture detached")
            check(self.resumed_fixture_task(0) is None, "fixture already on main before explicit handoff")

        # finish(notify) detaches the Surface. Android may pause the parked
        # activity until a read-only preview attaches its own capture buffer.
        assert_parked()
        self.record(f"parked task={task} display={display} resumed={self.resumed_fixture_task(display)}")
        preview = dict(runId="eta-smoke", package=PKG, owner="eta-smoke-read-only")
        def ready():
            frame = self.rpc("preview_frame", edge=640, accept=("NO_FRAME", "FRAME_GEOMETRY_CHANGED"), **preview)
            if not frame.get("ok"):
                return False
            check(frame["taskId"] == task and frame["geometry"]["displayId"] == display,
                  "read-only preview returned another task or display")
            return self.dimensions(base64.b64decode(frame["image"], validate=True), "initial") and self.fixture_visible(display, task)

        try:
            wait_for(ready, "original task and frame after attaching read-only preview")
            check(self.fixture_visible(display, task), "parked task unexpectedly moved")
            self.record(f"read-only preview resumed task={task} on display={display}")
        finally:
            # Exercise the actual app from a parked task again, without
            # supplying it a frame, input, or an existing manual lease.
            self.rpc("preview_release", **preview)
        assert_parked()

    def manual(self):
        self.install()
        self.begin("manual-preview")
        self.adb("install", "-t", self.args.manual_driver)
        opened = self.rpc("launch", component=COMPONENT, width=480, height=800)
        display, task = opened["displayId"], opened["taskId"]
        check(opened["mode"] == "hidden" and display > 0 and task > 0, "expected a hidden task")
        wait_for(lambda: self.fixture_visible(display, task), "original task in Android")
        self.hidden_frame("manual-before", display, "initial")
        parked = self.rpc("finish", mode="notify")
        check(parked.get("parked") and parked["displayId"] == display, "finish did not park the original display")
        self.rpc("release_session", keep=True)
        self.check_parked_preview(display, task)
        result = self.adb("shell", "am", "instrument", "-w", "-e", "suite", "manual",
                          APP + ".test/io.github.mangi.eta.SmokeDriver", timeout=90).decode()
        for line in result.splitlines():
            if re.fullmatch(r"INSTRUMENTATION_(?:STATUS|RESULT): (?:manual|failure|frames)=[a-zA-Z0-9_:., =]+", line):
                self.record(line)
        for tag in ("preview_primary", "preview_foreground"):
            check("manual=" + tag + " tapped=true" in result, "did not activate " + tag)
        check("INSTRUMENTATION_RESULT: result=OK" in result, "task preview did not close")
        wait_for(lambda: self.fixture_visible(0, task), "same task returned to main")
        wait_for(lambda: self.dimensions(self.main_frame("manual-main"), "initial"), "saved fixture on main")
        self.record_events()
        lines = (self.out / "vdrive.log").read_text().splitlines()
        check(lines.count(f"event=preview_handoff task={task} from={display}") == 1,
              "expected exactly one explicit handoff")
        check(not any("event=recents_takeover" in line for line in lines), "unexpected automatic takeover")
        self.record(f"PASS manual handoff from display {display} task {task} to main")

    def exercise(self):
        self.install()
        self.begin("02-display")
        opened = self.rpc("launch", component=COMPONENT, width=480, height=800)
        self.record_window_state("launch", opened.get("inputState", {}))
        display, task = opened["displayId"], opened["taskId"]
        check(opened["mode"] == "hidden" and display > 0 and task > 0, "fixture did not get a hidden task")
        check(re.search(rf"\bmDisplayId={display}\b", self.shell("dumpsys", "display")), "display missing in Android")
        self.record(f"Android display {display}, fixture task {task}")
        self.main_frame(self.stage)
        self.begin("03-launch")
        wait_for(lambda: self.fixture_visible(display, task), "fixture task on hidden display")
        frame, (w, h) = self.hidden_frame(self.stage, display, "initial")
        # An initial frame can be visible during a transition that still drops
        # touches. No dispatch until the same task and picture survive the transition.
        ready_samples = 0
        previous = None
        def settled():
            nonlocal ready_samples, previous
            state = (fixture_input(self.shell("dumpsys", "input"), display)
                     if self.fixture_visible(display, task) else "task_missing")
            if state != previous:
                self.record(f"InputDispatcher display={display} fixture={state}")
                previous = state
            ready_samples = ready_samples + 1 if state == "ready" else 0
            return ready_samples >= 2

        try:
            wait_for(settled, "fixture not dropping touches")
        except RuntimeError:
            self.input_diagnosis(display)
            self.record_window_state("launch-before-input", opened.get("inputState", {}))
            self.hidden_frame("03-blocked", display, "initial")
            raise
        frame, (w, h) = self.hidden_frame("04-before-click", display, "initial")
        self.begin("04-input")
        # A pre-dispatch refusal leaves the fixture pristine, so handoff and Overview
        # can still be assessed independently. Only an explicitly unexecuted tap is retried.
        input_accepted = False
        deadline = time.monotonic() + 12
        while time.monotonic() < deadline:
            result = self.rpc("tap", x=w // 2, y=h // 4, coordinateSpace="screenshot",
                              frameId=frame["frameId"], expectedGeometry=frame["geometry"],
                              displayId=display, accept=("INPUT_NOT_READY",))
            if result.get("ok"):
                input_accepted = True
                break
            if result.get("rejected"):
                self.hidden_frame("04-rejected", display, "initial")
                break
            self.record_window_state("tap", result.get("inputState", {}))
            check(result.get("operationMayHaveRun") is False, "input outcome ambiguous")
            frame, (w, h) = self.hidden_frame("04-before-click", display, "initial")
        if input_accepted:
            self.hidden_frame("04-clicked", display, "clicked")
            self.rpc("text", text="etasmoke", displayId=display)
            self.hidden_frame("04-typed", display, "typed")
            expected = "typed"
            self.exam(display, task)
        else:
            self.record("FAIL 04-input: input unconfirmed, fixture still in initial state")
            expected = "initial"

        self.begin("05-handoff")
        self.rpc("finish", mode="notify")
        self.rpc("release_session", keep=True)
        self.rpc("present_completed", runId="eta-smoke", package=PKG, accept=("HANDOFF_PENDING",))
        wait_for(lambda: self.fixture_visible(0, task), "same task on main display")
        wait_for(lambda: self.dimensions(self.main_frame("05-main"), expected), "saved fixture state on main")
        if input_accepted:
            self.exam(0, task)
        self.session = "eta-resume:second"
        opened = self.rpc("launch", component=COMPONENT, allowForceStop=False)
        display = opened["displayId"]
        check(display > 0 and opened["taskId"] == task, "re-acquisition replaced the task")
        wait_for(lambda: self.fixture_visible(display, task), "re-acquired fixture task")
        self.hidden_frame("05-reacquired", display, expected)
        self.record(f"PASS 05-handoff: task {task} returned from main to display {display}")

        self.begin("06-recents")
        self.recents_task = task, display, expected
        self.home_to_overview("06")
        card = wait_for(lambda: self.overview_card(expected), "Eta Smoke task card in system Overview")
        self.main_frame("06-overview")
        before = self.recents_counts(task, display)
        def taken_over():
            return self.recents_counts(task, display)[0] > before[0]

        self.tap_overview(card, task, display, 1)
        # On a fresh Pixel Launcher the first tap can dismiss its selection tutorial.
        # Retry only if we can still see the same fixture card in system Overview and
        # independently confirm that its task remains on the original hidden display.
        if not taken_over() and self.fixture_visible(display, task):
            remaining = self.overview_card(expected, "06-before-second-tap")
            if remaining and not taken_over():
                self.main_frame("06-before-second-tap")
                self.record("Same fixture card still in Overview; tapping the visible card again")
                self.tap_overview(remaining, task, display, 2)
        wait_for(taken_over, "new e53 event for this card tap")
        wait_for(lambda: self.fixture_visible(0, task), "same task on main after card tap")
        wait_for(lambda: self.dimensions(self.main_frame("06-takeover"), expected), "original fixture content after takeover")

        self.record(f"PASS 06-recents: task {task} returned from display {display} to main")
        return input_accepted

    def record_events(self):
        if not self.verified_avd:
            return
        # Only retain fixture-run event identifiers and numeric task/display evidence.
        raw = self.shell("sh", "-c", "test ! -f " + LOG + " || cat " + LOG)
        lines = []
        for line in raw.splitlines():
            event = re.search(r"\bevent=([a-zA-Z0-9_]+)\b", line)
            if "bg wake touchWake" in line or "awake via touchWake" in line or "awake via wakeMain+touch" in line:
                lines.append("input=touch_wake")
            if "DOWN rejected on display" in line:
                lines.append("input=down_rejected")
            if "release after cancel failed" in line:
                lines.append("input=release_failed")
            if event:
                fields = re.findall(r"\b(?:task|display|from|to|parked|busy|sinceSelf)=(?:-?\d+|true|false)\b", line)
                if event[1] == "recents_restart_signal":
                    fields += re.findall(r"\bprimaryType=(?:-1|2|3)\b|\b(?:home|cleared|visible)=(?:true|false)\b", line)
                if "reason=main_screen_in_app" in line:
                    fields.append("reason=main_screen_in_app")
                lines.append(" ".join([event.group(), *fields]))
        (self.out / "vdrive.log").write_text("\n".join(lines) + "\n", encoding="utf8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--identity", choices=["root", "shell"], required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--fixture", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--manual-driver", type=Path)
    smoke = Smoke(parser.parse_args())
    if smoke.args.manual_driver is not None:
        try:
            smoke.manual()
        finally:
            smoke.record_events()
        return
    try:
        all_passed = smoke.exercise()
    except Exception as error:
        if smoke.verified_avd:
            try:
                smoke.main_frame("failed-" + smoke.stage)
            except (OSError, subprocess.SubprocessError):
                pass
        smoke.begin("FAIL " + smoke.stage + " " + type(error).__name__)
        raise
    finally:
        smoke.record_events()
        if smoke.verified_avd:
            (smoke.out / "06-final-events.txt").write_bytes((smoke.out / "vdrive.log").read_bytes())
        if smoke.recents_task is not None:
            try:
                smoke.main_overview_control()
            except (RuntimeError, OSError, subprocess.SubprocessError, ET.ParseError) as error:
                smoke.record("FAIL CONTROL main: " + type(error).__name__ +
                             (" " + str(error) if isinstance(error, RuntimeError) else ""))
    if not all_passed:
        raise SystemExit("04-input failed; see report.txt")
    smoke.record("PASS all six stages")


if __name__ == "__main__":
    main()
