"""Summarize only fixed synthetic instrumentation timing labels.

First layout shrink and draw callbacks are not display-presentation timestamps.
Missing observations are null; settled500 and the original outcome stay intact.
"""
import argparse
import json
from pathlib import Path
import re

DIMS = ("1080x2280", "1768x2208", "832x2268")
def parse(text):
    result = {"control": None, "overlay": None, "result_ok": "INSTRUMENTATION_RESULT: result=OK" in text}
    for kind, label in (("control", "overlayControl39"), ("overlay", "overlayTiming39")):
        lines = re.findall(r"^INSTRUMENTATION_STATUS: " + label + r"=(.*)$", text, re.MULTILINE)
        if len(lines) != 1:
            continue
        row = {}
        for key, raw in re.findall(r"(\w+)=(-?\d+|true|false)\b", lines[0]):
            if raw in ("true", "false"):
                row[key] = raw == "true"
            else:
                value = int(raw)
                row[key] = None if value < 0 else value
        if kind == "control":
            draw = row.get("changedDrawMs")
            up = row.get("upDispatchMs")
            row["dispatchToChangedDrawMs"] = draw - up if draw is not None and up is not None and draw >= up else None
        else:
            draw = row.get("firstDrawAfterUpMs")
            shrink = row.get("firstShrinkMs")
            up = row.get("upDispatchMs")
            row["dispatchToDrawCallbackMs"] = draw - up if draw is not None and up is not None and draw >= up else None
            row["dispatchToLayoutShrinkMs"] = shrink - up if shrink is not None and up is not None and shrink >= up else None
        result[kind] = row
    return result

def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("report", type=Path)
    args = cli.parse_args()
    summary = {}
    for dim in DIMS:
        path = args.report / dim / "result.txt"
        summary[dim] = parse(path.read_text(errors="replace")) if path.exists() else None
    print(json.dumps({"measurement": "input-command-relative host event/layout/draw callbacks; not display presentation", "dimensions": summary}, indent=2))
if __name__ == "__main__":
    main()
