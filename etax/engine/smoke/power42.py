"""Power-key lab. Only ever run on this job's blank, offline hosted emulator.

Only the disposable emulator receives EV_KEY (power=116) and SYN_REPORT.
Do not replace this with a framework key injection, an intent or showSession().
Only synthetic screenshots and numeric / allowlisted evidence leave the runner.
"""
from concurrent.futures import Future, ThreadPoolExecutor
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import time

SERIAL = "emulator-5554"
APP = "io.github.mangi.etax"
MAIN = APP + "/io.github.mangi.eta.ui.MainActivity"
VOICE = APP + "/io.github.mangi.eta.agent.voice.EtaVoiceInteractionService"
MIC = "android.permission.RECORD_AUDIO"
ROOT = Path("build/engine-smoke")
POWER = 116


def require(ok, label):
    if not ok:
        raise RuntimeError(label)


def record(**fields):
    line = json.dumps(fields, sort_keys=True)
    print(line, flush=True)
    with (ROOT / "presses.jsonl").open("a") as stream:
        print(line, file=stream)


def adb(*args, timeout=20, optional=False):
    # Never put a command, device output or a console credential in an error report.
    try:
        p = subprocess.run(["adb", "-s", SERIAL, *args], stdout=subprocess.PIPE,
                           stderr=subprocess.DEVNULL, timeout=timeout)
    except subprocess.TimeoutExpired:
        raise RuntimeError("adb-timeout-" + args[0]) from None
    require(optional or p.returncode == 0, "adb-failed-" + args[0])
    return p.stdout


def shell(*args, optional=False, timeout=20):
    return adb("shell", shlex.join(args), optional=optional, timeout=timeout).decode(errors="replace").strip()


def wait(check, seconds, reason):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        result = check()
        if result:
            return result
        time.sleep(.18)
    raise RuntimeError(reason)


def guard(api):
    require(os.environ.get("GITHUB_ACTIONS") == "true" and
            os.environ.get("RUNNER_ENVIRONMENT") == "github-hosted" and
            os.environ.get("GITHUB_REF_NAME") in ("codex42/all", "codex42/10", "codex43/all", "codex43/6") and
            os.environ.get("ANDROID_SERIAL") == SERIAL and api in ("36", "37"), "requires-hosted-job")
    require(adb("emu", "avd", "name").splitlines()[0] == b"eta_smoke" and
            shell("getprop", "ro.kernel.qemu") == "1" and
            shell("getprop", "ro.build.version.sdk") == api and
            shell("getprop", "ro.build.type") == "userdebug" and
            shell("id", "-u") == "2000" and shell("am", "get-current-user") == "0" and
            shell("settings", "get", "global", "airplane_mode_on") == "1", "wrong-device")


def setting(namespace, name):
    return shell("settings", "get", namespace, name)


def put(namespace, name, value):
    shell("settings", "put", namespace, name, value)
    require(setting(namespace, name) == value, "readback-" + name)


def configured(mode):
    return (setting("global", "power_button_long_press") == mode and
            setting("secure", "assistant") == VOICE and
            setting("secure", "voice_interaction_service") == VOICE and
            re.search(r"mComponent=" + re.escape(VOICE) + r"\s.*?mBound=true mService=(?!null)",
                      shell("dumpsys", "voiceinteraction"), re.S))


def setup(mode):
    shell("cmd", "role", "add-role-holder", "--user", "0", "android.app.role.ASSISTANT", APP, "0")
    put("secure", "assistant", VOICE)
    put("secure", "voice_interaction_service", VOICE)
    put("global", "power_button_long_press", mode)
    put("system", "screen_off_timeout", "3600000")
    shell("appops", "set", APP, "SYSTEM_ALERT_WINDOW", "allow")
    shell("pm", "grant", APP, MIC)
    shell("pm", "grant", APP, "android.permission.POST_NOTIFICATIONS")
    wait(lambda: configured(mode), 30, "assistant-not-bound")
    record(stage="default-assistant", longPress=int(mode), serviceBound=True)


def power_sources(descriptor):
    # Only capabilities, not the live stream. Prefer a dedicated power button.
    paths = []
    for part in re.split(r"(?m)^add device \d+: ", descriptor)[1:]:
        path = part.splitlines()[0].strip()
        if not re.fullmatch(r"/dev/input/event[0-9]+", path):
            continue
        match = re.search(r"(?m)^\s*KEY\s+\(0001\):((?:\s+[0-9a-fA-F]{4}\*?)+)", part)
        if not match:
            continue
        codes = match[1].split()
        if "0074" in codes or "0074*" in codes:
            paths.append((len(codes), path, "0074*" in codes))
    return {path: down for _, path, down in sorted(paths)}


def input_writer():
    # On Android 11+, restarting adbd can kill its child processes, including
    # the watcher under test. Keep adb and the watcher at shell UID 2000. Only
    # the two fixed sendevent commands use the userdebug guest's test utility.
    require(shell("id", "-u") == "2000" and
            shell("getprop", "ro.kernel.qemu") == "1" and
            shell("getprop", "ro.build.type") == "userdebug" and
            adb("emu", "avd", "name").splitlines()[0] == b"eta_smoke", "emulator-lost")
    require(shell("su", "0", "id", "-u", optional=True) == "0", "guest-writer-unavailable")


def power_event(device, down):
    require(re.fullmatch(r"/dev/input/event[0-9]+", device), "not-input-device")
    shell("su", "0", "sh", "-c", "sendevent " + device + " 1 116 " + ("1" if down else "0") +
          " && sendevent " + device + " 0 0 0")


def press(key, duration, started=None):
    if key != POWER:
        require(key == 158, "unexpected-test-key")
        # Dismiss via Back only. Never issue a framework power key event.
        shell("input", "keyevent", "BACK")
        return time.monotonic(), 0
    input_writer()
    devices = power_sources(shell("getevent", "-p"))
    require(devices and not any(devices.values()), "power-source-unavailable")
    device = next(iter(devices))
    def held_state():
        # Query only the selected evdev source. A slow capability scan of all
        # devices must not extend an 800ms physical hold or delay the key-up.
        return power_sources(shell("getevent", "-p", device)).get(device)

    with ThreadPoolExecutor(max_workers=1) as reader:
        down = None
        start = time.monotonic()
        if started is not None:
            started.set_result(start)
        try:
            power_event(device, True)
            if duration >= .8:
                down = reader.submit(held_state)
            time.sleep(max(0., start + duration - time.monotonic()))
        finally:
            released = time.monotonic()
            power_event(device, False)
        if down is not None:
            require(down.result() is True, "power-down-unconfirmed")
    require(held_state() is False, "power-up-unconfirmed")
    return start, round((released - start) * 1000)


def shown(raw, fallback=False):
    # Match individual WindowState sections, not a focus reference or surface
    # of the invisible voice session. Return stable IDs for duplicate detection.
    ids = set()
    for block in re.split(r"(?m)^\s*Window #\d+ ", raw)[1:]:
        head = block.splitlines()[0]
        match = re.match(r"Window\{([0-9a-f]+)\s+", head)
        if not match:
            continue
        if "EtaAssistantOverlay" not in head:
            if not fallback or APP not in head or "Starting " in head:
                continue
            if "Activity" not in head or "MainActivity" in head:
                continue
        if ("mHasSurface=true" in block and "mDrawState=HAS_DRAWN" in block and
                "isOnScreen=false" not in block and "isVisible=false" not in block and
                "mViewVisibility=0x8" not in block):
            ids.add(match[1])
    return ids


def wake_help_windows(raw):
    # Explanation uses one Activity window. Require its exact component and
    # exclude snapshots, Splash Screens, unrelated activities and overlays.
    component = APP + "/io.github.mangi.eta.agent.voice.AssistantWakeHelpActivity"
    ids = set()
    for block in re.split(r"(?m)^\s*Window #\d+ ", raw)[1:]:
        head = block.splitlines()[0]
        match = re.fullmatch(r"Window\{([0-9a-f]+) u0 " + re.escape(component) + r"\}:", head)
        if (match and "isVisible=true" in block and "isOnScreen=true" in block and
                "mHasSurface=true" in block and "mDrawState=HAS_DRAWN" in block and
                "mViewVisibility=0x8" not in block):
            ids.add(match[1])
    return ids


def windows(fallback=False):
    return shown(shell("dumpsys", "window", "windows"), fallback)


def capture(name):
    png = adb("exec-out", "screencap", "-p")
    require(png.startswith(b"\x89PNG") and png.endswith(b"IEND\xaeB\x60\x82"), "incomplete-image")
    (ROOT / (name + ".png")).write_bytes(png)


def awake():
    found = re.search(r"\bmWakefulness=(\w+)", shell("dumpsys", "power"))
    require(found, "power-state-missing")
    return found[1] == "Awake"


def lock_ready(policy, showing=True):
    # AWAKE alone is too early during a wake transition; Android 17 can
    # classify a following press as part of the previous power gesture.
    return all(re.search(r"(?m)^\s*" + field + r"\s*$", policy) for field in (
        "showing=" + str(showing).lower(), "screenState=SCREEN_STATE_ON", "interactiveState=INTERACTIVE_STATE_AWAKE"))


def session_binding(raw):
    # VoiceInteractionManagerServiceImpl also prints a separate mService for
    # the default voice role. Only the indented Active session block is relevant.
    fields = {}
    block = re.search(r"(?m)^  Active session:[ \t]*\r?\n((?:    [^\n]*(?:\n|$))+)", raw)
    if block:
        for line in block[1].splitlines():
            item = re.fullmatch(r"    (mService|mSession)=(\S+)", line)
            if item:
                fields[item[1]] = item[2] != "null"
    return dict(sessionServiceBound=fields.get("mService"), sessionDelivered=fields.get("mSession"))


def diagnostic_state():
    # No window titles, event payloads, URIs or dump strings leave memory.
    service = shell("dumpsys", "voiceinteraction")
    raw = shell("dumpsys", "window", "windows")
    policy = shell("dumpsys", "window", "policy")
    return dict(assistantSession="Active session:" in service,
                overlayAllocated="EtaAssistantOverlay" in raw,
                lockShowing=bool(re.search(r"(?m)^\s*showing=true\s*$", policy)),
                lockOccluded=bool(re.search(r"(?m)^\s*occluded=true\s*$", policy)))


def unlocked():
    if not awake():
        press(POWER, .09)
        wait(awake, 5, "display-off")
    shell("wm", "dismiss-keyguard")


def clear_ui():
    unlocked()
    # Back releases the IME first on some builds. Never replay the test gesture.
    for _ in range(3):
        if not windows(True):
            break
        press(158, .08)
        time.sleep(.65)
    if windows(True):
        home()
        wait(lambda: not windows(True), 6, "previous-window-still-visible")
    time.sleep(.65)


def trial(group, number, short=False):
    fallback = group in ("no-overlay", "locked")
    require(not windows(fallback), "stale-overlay")
    initial = awake()
    ids = set()
    first = None
    explanation = set()
    # Observe in parallel with the key held. Never delay UP to take a screenshot.
    with ThreadPoolExecutor(max_workers=1) as pool:
        # ADB device validation on a cold boot is not part of the key press.
        # Synchronise with the sender; do not sample a pre-press surface.
        started = Future()
        pressing = pool.submit(press, POWER, .09 if short else .8, started)
        while not started.done():
            if pressing.done():
                pressing.result()  # preserve a setup error from the sender
                break
            time.sleep(.005)
        limit = 1.7 if short else 10
        end = started.result() + limit
        while time.monotonic() < end:
            raw = shell("dumpsys", "window", "windows")
            current = shown(raw, fallback)
            if fallback:
                explanation.update(wake_help_windows(raw))
            if current and first is None:
                first = time.monotonic()
                end = max(first + 1.2, time.monotonic() + .5)
            ids.update(current)
            time.sleep(.045)
        start, held = pressing.result()
    final = awake()
    ok = (not ids and initial != final and held < 300) if short else (
        len(ids) == 1 and initial and final and 790 <= held <= 900 and
        first is not None and 0 <= first - start <= limit)
    evidence = diagnostic_state() if group == "locked" or not ok else {}
    if group == "boot" and not ok:
        evidence.update(session_binding(shell("dumpsys", "voiceinteraction")))
    if fallback:
        evidence["explanationCount"] = len(explanation)
        ok = ok and ids == explanation
    if group == "locked":
        ok = ok and evidence["lockShowing"] and evidence["lockOccluded"]
    record(group=group, n=number, heldMs=held, windowCount=len(ids),
           firstDrawMs=None if first is None else round((first - start) * 1000),
           beforeOn=initial, afterOn=final, passed=ok, released=True, **evidence)
    if not short and (number == 1 or not ok):
        capture("%s-%02d" % (group, number))
        if group in ("boot", "watch-long") and first is None:
            # Failure was already counted above. Distinguish a missing window
            # from slow cold rendering without extending the pass threshold.
            note_late_boot(number, start, group)
        if group in ("locked", "no-mic", "no-overlay", "foreground", "background", "boot", "killed"):
            # Keep the early image and also capture the settled contents.
            time.sleep(1.8)
            capture("%s-%02d-settled" % (group, number))
    return ok


def note_late_boot(number, start, group="boot"):
    late = None
    while time.monotonic() < start + 30:
        if windows():
            late = round((time.monotonic() - start) * 1000)
            break
        time.sleep(.25)
    record(stage="late-" + group, n=number, lateDrawMs=late)


def pid():
    result = shell("pidof", APP, optional=True)
    require(not result or re.fullmatch("[1-9][0-9]+", result), "ambiguous-pid")
    return result


def launcher_package():
    launcher = shell("cmd", "package", "resolve-activity", "--brief", "-a",
                     "android.intent.action.MAIN", "-c", "android.intent.category.HOME").splitlines()[-1]
    require("/" in launcher and launcher.split("/")[0] != APP, "no-independent-launcher")
    return launcher.split("/")[0]


def drawn_launcher(raw, package):
    for block in re.split(r"(?m)^\s*Window #\d+ ", raw)[1:]:
        title = block.splitlines()[0]
        if (" " + package + "/" in title and "Starting " not in title and
                "mHasSurface=true" in block and "mDrawState=HAS_DRAWN" in block and
                "isVisible=true" in block and "isOnScreen=true" in block):
            return True
    return False


def home():
    # Generic.kl maps Linux code 102 to MOVE_HOME, not Android Home. Launch
    # the selected launcher explicitly and confirm it is actually resumed.
    launcher = launcher_package()
    shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
    wait(lambda: re.search(r"(?:ResumedActivity|topResumedActivity).*" + re.escape(launcher),
                           shell("dumpsys", "activity", "activities")), 8, "background-failed")
    time.sleep(.6)


def boot_ready(launcher, mode="5"):
    # Wait for the same OS work as a real completed boot, not a timer. Do
    # not activate any application or clear/skip any pending receiver.
    wait(lambda: shell("am", "get-started-user-state", "0") == "RUNNING_UNLOCKED",
         45, "user-still-starting")
    shell("am", "wait-for-broadcast-barrier", timeout=75)
    wait(lambda: configured(mode), 30, "assistant-lost-on-reboot")
    wait(lambda: drawn_launcher(shell("dumpsys", "window", "windows"), launcher),
         60, "boot-launcher-not-visible")
    policy = shell("dumpsys", "window", "policy")
    require(awake() and re.search(r"(?m)^\s*showing=false\s*$", policy), "boot-keyguard-still-on")


def prepare(group):
    if group == "boot":
        # A different boot for each measurement. Never enter the app to prime it.
        prev = setting("global", "boot_count")
        adb("reboot")
        adb("wait-for-disconnect", timeout=45)
        adb("wait-for-device", timeout=180)
        wait(lambda: shell("getprop", "sys.boot_completed") == "1", 180, "boot-timeout")
        guard("37")
        require(int(setting("global", "boot_count")) > int(prev), "unchanged-boot")
        unlocked()
        wait(lambda: configured("5"), 30, "assistant-lost-on-reboot")
        # sys.boot_completed can precede the end of the unlock animation.
        # Observe only, never launch PANG or send a second press.
        boot_ready(launcher_package())
        require(not windows(True), "previous-window-still-visible")
        record(stage="unopened-boot", boot=int(setting("global", "boot_count")),
               launcherVisible=True, bootBarrier=True, mainProcessPresent=bool(pid()))
    elif group in ("foreground", "background", "killed"):
        require("Status: ok" in shell("am", "start", "-W", "-n", MAIN, timeout=45), "start-failed")
        wait(lambda: re.search(r"(?:ResumedActivity|topResumedActivity).*" + re.escape(APP),
                               shell("dumpsys", "activity", "activities")), 15, "not-foreground")
        if group != "foreground":
            home()
            main = pid()
            require(main, "main-not-live")
            if group == "killed":
                # Terminate just this disposable debuggable app's main process.
                # Do not force-stop the package or revoke the default voice role.
                name = adb("exec-out", "run-as", APP, "cat", "/proc/" + main + "/cmdline").split(b"\0")[0]
                require(name == APP.encode() and main == pid(), "changed-owner")
                shell("run-as", APP, "kill", "-9", main)
                wait(lambda: not pid(), 5, "main-still-alive")
    elif group == "locked":
        shell("locksettings", "set-disabled", "false")
        # Avoid treating a press during launcher/keyguard start-up as a real lock.
        # No additional key events, no retry, and no change to the 5s off check.
        home()
        boot_ready(launcher_package())
        wait(lambda: lock_ready(shell("dumpsys", "window", "policy"), showing=False),
             5, "initial-screen-not-interactive")
        _, held = press(POWER, .09)
        record(stage="initial-sleep", heldMs=held)
        require(held < 300, "initial-key-held-too-long")
        wait(lambda: not awake(), 5, "screen-not-off")
        time.sleep(1)
        press(POWER, .09)
        wait(awake, 5, "screen-not-on")
        wait(lambda: lock_ready(shell("dumpsys", "window", "policy")),
             5, "keyguard-not-showing")
        time.sleep(1)
        require(lock_ready(shell("dumpsys", "window", "policy")), "keyguard-not-stable")
    elif group == "no-mic":
        home()
        shell("pm", "revoke", APP, MIC)
        require(re.search(re.escape(MIC) + r": granted=false", shell("dumpsys", "package", APP)),
                "microphone-not-denied")
    elif group == "no-overlay":
        home()
        shell("pm", "grant", APP, MIC)
        shell("appops", "set", APP, "SYSTEM_ALERT_WINDOW", "deny")
        require("deny" in shell("appops", "get", APP, "SYSTEM_ALERT_WINDOW"), "overlay-not-denied")


def power():
    setup("5")
    failures = 0
    suites = {"power-boot": ("boot",), "power": ("foreground", "background", "killed"),
              "power-exceptions": ("locked", "no-mic", "no-overlay")}
    for group in suites[os.environ["SUITE"]]:
        for index in range(1, 11 if group in ("boot", "foreground", "background", "killed") else 2):
            record(stage="prepare", group=group, n=index)
            try:
                clear_ui()
            except RuntimeError as error:
                if group != "boot" or str(error) != "previous-window-still-visible":
                    raise
                # An old sheet can appear after the prior trial timed out.
                # Still fail this check. The next independent reboot can
                # proceed because guest state is verified anew after boot.
                failures += 1
                record(stage="cleanup-failed", n=index, previousVisible=True)
            prepare(group)
            failures += int(not trial(group, index))
    require(not failures, "missing-or-duplicate-window")


def audio():
    setup("5")
    home()
    require(not windows(), "unexpected-overlay")
    shell("run-as", APP, "rm", "-f", "files/audio42.ready")
    process = subprocess.Popen(["adb", "-s", SERIAL, "shell", "am", "instrument", "-w", "-e",
                                "suite", "power-audio", APP + ".test/io.github.mangi.eta.SmokeDriver"],
                               stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    try:
        wait(lambda: shell("run-as", APP, "cat", "files/audio42.ready", optional=True) == "ready",
             40, "audio-instrumentation-not-ready")
        require(not windows(), "window-before-physical-key")
        _, held = press(POWER, .8)
        output = process.communicate(timeout=70)[0].decode(errors="replace")
    finally:
        if process.poll() is None:
            process.kill()
            process.wait()
    checks = re.findall(r"INSTRUMENTATION_STATUS: audio42=([a-z0-9=-]+)", output)
    record(stage="audio", heldMs=held, results=checks)
    require(790 <= held <= 900 and process.returncode == 0 and
            "INSTRUMENTATION_RESULT: result=OK" in output and
            any(x.startswith("pcm-in-frames=") for x in checks) and
            any(x.startswith("pcm-out-frames=") for x in checks), "background-audio")


if __name__ == "__main__":
    guard(os.environ.get("API_LEVEL"))
    require(os.environ["API_LEVEL"] == "37", "power-requires-api37")
    if os.environ["SUITE"] == "power-audio":
        audio()
    else:
        power()
