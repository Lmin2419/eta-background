"""Exercise the opt-in watcher on offline, disposable 16 and 17 AVDs only."""
import os
from pathlib import Path
import re
import sys
import tempfile
import time
import zipfile

from power42 import (APP, VOICE, adb, boot_ready, clear_ui, guard, home, launcher_package, record,
                     require, setup, shell, trial, wait)

NAME = "eta-key-0"
DIR = "/data/local/tmp/" + NAME
SCRIPT = DIR + "/power.sh"


def stage(apk):
    require(shell("sh", "-c", "test ! -e " + DIR + " && echo clean") == "clean", "unexpected-files")
    require(not shell("pidof", NAME, optional=True), "unexpected-process")
    shell("mkdir", "-m", "700", DIR)
    with zipfile.ZipFile(apk) as package, tempfile.TemporaryDirectory() as tmp:
        for asset in ("assets/eta-engine/power.sh", "assets/vdrive.dex"):
            name = asset.rsplit("/", 1)[1]
            path = Path(tmp) / name
            path.write_bytes(package.read(asset))
            path.chmod(0o400)
            remote = DIR + "/" + name
            # ADB sync may set broader file permissions. The containing directory
            # was created 0700, and no payload executes until both checks pass.
            adb("push", str(path), remote)
            shell("chmod", "400", remote)
            require(shell("stat", "-c", "%u:%a", remote) == "2000:400", "file-mode")
    record(stage="staged", shellUid=2000)


def watch(action):
    require(action in ("start", "status", "stop"), "unexpected-action")
    # Pass through the controller exit code without printing adb output.
    answer = shell("sh", "-c", 'sh "$1" "$2" || printf "\\nfailed %d" "$?"',
                   "watch", SCRIPT, action)
    failure = re.search(r"(?:^|\n)failed ([0-9]+)$", answer)
    if failure:
        record(stage="controller-failure", operation=action, exitCode=int(failure[1]))
        raise RuntimeError("watch-" + action + "-failed-" + failure[1])
    if action == "stop":
        return
    found = re.fullmatch(r"running ([1-9][0-9]+)", answer)
    require(found and shell("pidof", NAME) == found[1], "watch-" + action)
    return found[1]


def times(line):
    # /proc/PID/stat has a variable-length parenthesized comm, then fields 3+.
    fields = line.rsplit(") ", 1)[1].split()
    return int(fields[19]), int(fields[11]) + int(fields[12])


def identity(pid):
    require(watch("status") == pid, "watch-replaced")
    return times(shell("cat", "/proc/" + pid + "/stat"))


def battery():
    raw = shell("dumpsys", "battery")
    return {key: int(m[1]) if (m := re.search(r"(?im)^\s*" + label + r":\s*(\d+)\s*$", raw)) else None
            for key, label in (("percent", "level"), ("chargeCounter", "Charge counter"))}


def idle(pid):
    before = battery()
    start = time.monotonic()
    birth, ticks = identity(pid)
    hz = shell("getconf", "CLK_TCK", optional=True)
    record(stage="idle-start", battery=before)
    # Nothing polls this AVD while measuring idle consumption.
    time.sleep(30 * 60)
    end_birth, end_ticks = identity(pid)
    elapsed = time.monotonic() - start
    require(end_birth == birth and end_ticks >= ticks and elapsed >= 1800, "idle-interrupted")
    after = battery()
    require(before["percent"] is not None and after["percent"] is not None, "battery-unavailable")
    record(stage="idle-finish", seconds=round(elapsed, 3), cpuTicks=end_ticks - ticks,
           clockHz=int(hz) if hz.isdigit() else None, battery=after,
           deltaPercent=before["percent"] - after["percent"])


def shortcut_state():
    status = shell("dumpsys", "activity", "service", VOICE, "pang-recent")
    return re.search(r"(?m)^\s*PANG_SHORTCUT=(ON|OFF|STOP)\s*$", status)


def route_state():
    # This AVD starts with no prior assistant invocations. The log filter is
    # deliberately limited to the one framework tag. Keep only fixed flags;
    # no raw system/app output is retained, even when the command was denied.
    permission = "android.permission.ACCESS_VOICE_INTERACTION_SERVICE"
    inventory = shell("dumpsys", "package", "com.android.shell")
    def granted(name):
        return bool(re.search(r"(?m)^\s*" + re.escape(name) + r":\s*granted=true\b", inventory))
    state = shell("dumpsys", "activity", "--user", "0", "service", VOICE, "pang-recent")
    manager = shell("logcat", "-d", "-b", "system", "-v", "raw", "-s", "VoiceInteractionManager:D",
                    optional=True)
    return dict(
        closePermission=granted("android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS"),
        voicePermission=granted(permission),
        consentVisible="PANG_SHORTCUT=ON" in state,
        staleVisible="PANG_RECENT=0" in state,
        showRequested="requestShow()" in manager,
        permissionDenied=permission in manager and "SecurityException" in manager,
        showError="error calling showSessionForActiveService()" in manager,
        callbackFailed="onFailed()" in manager,
    )


def enable_fixture():
    # The only writer is this empty test APK's UID. Never replace a pre-existing choice.
    shell("run-as", APP, "mkdir", "-p", "no_backup")
    shell("run-as", APP, "sh", "-c",
          "set -C; umask 077; printf %s start >no_backup/power_shortcut")
    require(adb("exec-out", "run-as", APP, "cat", "no_backup/power_shortcut") == b"start",
            "fixture-choice-not-persisted")
    wait(lambda: (m := shortcut_state()) and m[1] == "ON", 15, "assistant-does-not-see-consent")


def exercise(apk):
    setup("1")  # keep the OS power menu; the only assistant trigger here is the watcher
    home()
    # A visible launcher and an unlocked user are prerequisites for all
    # 30 presses. Do not start PANG or prime the alternative assistant route.
    boot_ready(launcher_package(), mode="1")
    current = wait(shortcut_state, 15, "missing-consent-readback")
    require(current[1] == "OFF", "watch-not-opt-in")
    stage(apk)
    failures = 0
    try:
        enable_fixture()
        record(stage="before-watch", **route_state(),
               voiceSelected=shell("settings", "--user", "0", "get", "secure", "voice_interaction_service") == VOICE,
               assistantSelected=shell("settings", "--user", "0", "get", "secure", "assistant") == VOICE)
        pid = watch("start")
        require(watch("start") == pid, "duplicate-instance")
        original, _ = identity(pid)
        require(shell("stat", "-c", "%u", "/proc/" + pid) == "2000", "watch-uid-changed")
        record(stage="single-watcher", watchUid=2000)
        for n in range(1, 31):
            clear_ui()
            home()
            failures += not trial("watch-long", n)
            if n in (1, 30):
                record(stage="after-watch-hold", n=n, **route_state())
        clear_ui()
        for n in range(1, 31):
            # Alternate sleep and wake. Each short press must really toggle power,
            # even while the watcher is attached, with no PANG window.
            failures += not trial("watch-short", n, short=True)
        clear_ui()
        idle(pid)
        # Restrict the signal to the original, named, shell-owned child started
        # by this very job. The watchdog must not prevent ordinary lock/wake.
        require(identity(pid)[0] == original, "unexpected-process-birth")
        require(shell("stat", "-c", "%u", "/proc/" + pid) == "2000" and
                adb("exec-out", "cat", "/proc/" + pid + "/cmdline").split(b"\x00")[0] ==
                NAME.encode(), "watch-owner-changed")
        shell("kill", "-9", pid)
        wait(lambda: not shell("pidof", NAME, optional=True), 4, "process-survived")
        for n in (1, 2):
            failures += not trial("after-death", n, short=True)
        identity(watch("start"))
    finally:
        try:
            watch("stop")
        finally:
            shell("run-as", APP, "sh", "-c",
                  'test "$(cat no_backup/power_shortcut)" = start && rm no_backup/power_shortcut')
        require(shortcut_state()[1] == "OFF", "watch-did-not-reset")
        require(shell("sh", "-c", "test ! -e " + DIR + " && echo clean") == "clean", "leftover-files")
        require(not shell("pidof", NAME, optional=True), "leftover-process")
        record(stage="shutdown", files=0, processes=0)
    require(not failures, "watch-trials-failed")


if __name__ == "__main__":
    guard(os.environ.get("API_LEVEL"))
    require(os.environ["SUITE"] == "watch", "wrong-suite")
    exercise(sys.argv[1])
