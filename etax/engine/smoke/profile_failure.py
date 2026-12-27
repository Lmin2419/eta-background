"""Restrict failed benchmark reports to exception types, known stages and code locations."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET


def describe(directory):
    for path in sorted(directory.rglob("TEST-*.xml")):
        suite = ET.parse(path)
        for node in suite.iter():
            if node.tag not in ("error", "failure"):
                continue
            msg = " ".join((node.get("type", ""), node.get("message", ""), node.text or ""))
            types = re.findall(r"\b[a-zA-Z0-9_.]+(?:Error|Exception)\b", msg)
            frames = re.findall(r"\b(?:ChatBenchmark|ChatFixtureActivity)\.kt:\d+", msg)
            codes = set(re.findall(r"\b[A-Z][A-Z0-9_-]*\b", msg))
            reasons = [code for code in ("SEED_MISSING", "CHAT_MISSING", "SETTINGS_MISSING", "TASKS_MISSING",
                                        "HISTORY_GESTURE_REJECTED", "HISTORY_STILL_AT_END", "HISTORY_SNAPPED_BACK", "HISTORY_LOST",
                                        "CHAT_BACK_MISSING", "DRAWER_MISSING", "SETTINGS_NOT_OPEN", "TASKS_NOT_OPEN",
                                        "DRAWER_NOT_OPEN", "DRAWER_STILL_OPEN", "CHAT_TOOLBAR_STILL_VISIBLE",
                                        "CHAT_STILL_VISIBLE", "HUB_NOT_READY", "HUB_NOT_RESTORED",
                                        "SETTINGS_VISIBLE_BEFORE_OPEN", "SETTINGS_BODY_MISSING", "SETTINGS_TITLE_MISSING",
                                        "SETTINGS_BACK_MISSING", "SETTINGS_BACK_STILL_VISIBLE", "SETTINGS_BODY_STILL_VISIBLE",
                                        "SETTINGS_STILL_VISIBLE", "SETTINGS_TITLE_OR_LINK_MISMATCH",
                                        "DESKTOP_CHAT_MISSING", "DESKTOP_TITLE_MISSING", "SESSION_SHEET_MISSING",
                                        "SESSION_SHEET_STILL_OPEN", "DESKTOP_NOT_RESTORED", "DESKTOP_STILL_VISIBLE",
                                        "ISLAND_MISSING", "ISLAND_LABEL_MISSING", "ISLAND_ALREADY_OPEN", "ISLAND_NOT_OPEN",
                                        "ISLAND_HEADER_MISSING", "ISLAND_HEADER_STILL_VISIBLE", "ISLAND_STILL_OPEN", "ISLAND_LOST",
                                        "EMULATOR", "DEBUGGABLE", "NOT-PROFILEABLE", "NO-BATTERY",
                                        "PERMISSION_DENIED", "INSTALL_FAILED_NO_MATCHING_ABIS")
                       if code in codes]
            yield " ".join(dict.fromkeys(types[:3] + frames[:5] + reasons)) or "UNCLASSIFIED_FAILURE"


if __name__ == "__main__":
    print(*list(describe(Path(sys.argv[1]))) or ["NO_JUNIT_FAILURE_DATA"], sep="\n")
