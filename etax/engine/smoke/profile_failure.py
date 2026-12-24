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
            reasons = [code for code in ("SEED_MISSING", "CHAT_MISSING", "SETTINGS_MISSING", "TASKS_MISSING",
                                        "CHAT_BACK_MISSING", "DRAWER_MISSING", "SETTINGS_NOT_OPEN", "TASKS_NOT_OPEN",
                                        "EMULATOR", "DEBUGGABLE", "NOT-PROFILEABLE", "NO-BATTERY",
                                        "PERMISSION_DENIED", "INSTALL_FAILED_NO_MATCHING_ABIS")
                       if code in msg]
            yield " ".join(dict.fromkeys(types[:3] + frames[:5] + reasons)) or "UNCLASSIFIED_FAILURE"


if __name__ == "__main__":
    print(*list(describe(Path(sys.argv[1]))) or ["NO_JUNIT_FAILURE_DATA"], sep="\n")
