"""Ten functional checks. A separate AVD per identity and API, independent of Overview."""
from pathlib import Path
import argparse
import io
import re
import time

from PIL import Image

from run import Smoke, PKG, check, fixture_input, wait_for


def color_matches(actual, expected):
    return all(abs(actual[i] - (expected >> shift & 255)) <= 6 for i, shift in enumerate((16, 8, 0)))


def button(image, color):
    # Avoid labels, dividers and small fragments. A hidden row cannot satisfy the scroll test.
    w, h = image.size
    pixels = image.load()
    points = [(x, y) for y in range(h // 3, h, 3) for x in range(0, w, 3)
              if color_matches(pixels[x, y], color)]
    if len(points) < max(30, w * h // 950):
        return None
    xs, ys = zip(*points)
    return (max(xs) + min(xs)) // 2, (max(ys) + min(ys)) // 2


def swipe_evidence(log, task):
    # Only the target fixture task's last sample. A cancelled or duplicate gesture cannot pass.
    rows = re.findall(rf"(?m)^task={task} (down=\d+ move=\d+ up=\d+ cancel=\d+)\s*$", log)
    check(rows and re.fullmatch(r"down=1 move=[1-9]\d* up=1 cancel=0", rows[-1]), "bad swipe stream")
    return "swipe " + rows[-1]


class Tasks(Smoke):
    def observe(self, name, color, required=None):
        def capture():
            reply = self.rpc("shot", accept=("NO_FRAME", "FRAME_TIMEOUT"), format="png", scale=.5)
            if not reply.get("ok"):
                return None
            check(reply["displayId"] == self.display, "display changed")
            path = reply["path"]
            check(re.fullmatch(r"/data/local/tmp/eta/shots/[\w-]+/shot\.png", path), "invalid fixture shot")
            raw = self.adb("exec-out", "cat", path)
            with Image.open(io.BytesIO(raw)) as frame:
                image = frame.convert("RGB")
            if not all(color_matches(image.getpixel((image.width * i // 4, image.height // 6)), color)
                       for i in (1, 2, 3)):
                return None
            if required is not None and not button(image, required):
                return None
            if not self.fixture_visible(self.display, self.task):
                return None
            self.image = image
            self.coordinates = dict(displayId=self.display, coordinateSpace="screenshot",
                                    frameId=reply["frameId"], expectedGeometry=reply["geometry"])
            return raw
        evidence = wait_for(capture, name)
        (self.out / f"task-{self.passed + 1:02d}-{name}.png").write_bytes(evidence)
        now = time.monotonic()
        self.passed += 1
        self.record(f"step={self.passed} name={name} ms={round((now-self.last)*1000)} "
                    f"total={round((now-self.start)*1000)} passed={self.passed}/10")
        self.last = now

    def act(self, cmd, **kwargs):
        check(self.fixture_visible(self.display, self.task), "wrong task before " + cmd)
        try:
            self.rpc(cmd, **self.coordinates, **kwargs)
        except RuntimeError:
            self.input_diagnosis(self.display)
            raise

    def tap(self, color):
        point = button(self.image, color)
        check(point is not None, "button missing")
        self.act("tap", x=point[0], y=point[1])

    def exercise(self):
        self.install()
        check(self.shell("getprop", "ro.build.version.sdk") == self.args.api, "API mismatch")
        self.passed = 0
        self.start = self.last = time.monotonic()
        opened = self.rpc("launch", component=PKG + "/.TasksActivity", width=480, height=800)
        self.display, self.task = opened["displayId"], opened["taskId"]
        check(opened["mode"] == "hidden" and self.display > 0 and self.task > 0, "expected hidden task")
        self.observe("launch", 0x973a43, 0x235e88)
        self.tap(0x235e88)
        self.observe("focus", 0x1b7184)
        self.act("text", text="测试中文")
        self.observe("chinese", 0x814587)
        self.tap(0x305e41)
        self.observe("search", 0x564eac, 0x293442)
        check(not button(self.image, 0xae5a21), "row already visible before scroll")
        # Seeing a newly drawn list does not establish that it is a touch target.
        # Require two ready InputDispatcher samples and keep the same task and frame.
        last_ready = False

        def ready():
            nonlocal last_ready
            check(self.fixture_visible(self.display, self.task), "task changed before scroll")
            state = fixture_input(self.shell("dumpsys", "input"), self.display)
            self.record("before_scroll=" + state)
            stable = last_ready and state == "ready"
            last_ready = state == "ready"
            return stable

        wait_for(ready, "ready fixture input for scroll")
        # Keep the same gesture and post-scroll assertion.
        w, h = self.image.size
        self.act("swipe", x1=w//2, y1=h*85//100, x2=w//2, y2=h*54//100, durationMs=450)
        self.observe("scroll", 0x564eac, 0xae5a21)
        self.record(swipe_evidence(self.shell("logcat", "-d", "-v", "raw", "-s", "EtaSwipeFixture:I"),
                                   self.task))
        self.tap(0xae5a21)
        self.observe("open", 0xa8366b, 0x285f79)
        self.tap(0x285f79)
        self.observe("on", 0x467a21)
        self.tap(0x285f79)
        self.observe("off", 0x785a87)
        self.tap(0x742864)
        self.observe("picture", 0x3c826b)
        self.act("key", code=4)
        self.observe("back", 0x3b416e)
        check(self.passed == 10, "incomplete fixture")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--api", choices=["30", "36", "37"], required=True)
    parser.add_argument("--identity", choices=["root", "shell"], required=True)
    parser.add_argument("--serial", required=True)
    for name in ("apk", "fixture", "out"):
        parser.add_argument("--" + name, required=True, type=Path)
    probe = Tasks(parser.parse_args())
    try:
        probe.exercise()
    except Exception as failure:
        probe.record(f"FAIL passed={getattr(probe, 'passed', 0)}/10 type={type(failure).__name__}")
        raise
    finally:
        probe.record_events()
