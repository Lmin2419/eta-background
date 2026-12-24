"""Compare only the same build type. Artifacts contain numbers, not the APK."""
import argparse
from collections import Counter
import json
import os
from pathlib import Path
import shutil
import subprocess
import zipfile
import xml.etree.ElementTree as ET


def inventory(path):
    groups = Counter()
    with zipfile.ZipFile(path) as archive:
        for f in archive.infolist():
            name = f.filename.lower()
            if name.endswith((".otf", ".ttf", ".ttc", ".woff", ".woff2")):
                group = "fonts"
            elif name.endswith(".dex"):
                group = "dex"
            elif name.startswith("lib/") or name.endswith(".so"):
                group = "native"
            elif name.startswith("res/") or name == "resources.arsc":
                group = "resources"
            elif name.startswith("assets/"):
                group = "assets"
            else:
                group = "other"
            groups[group] += f.compress_size
    size = path.stat().st_size
    groups["zip + signing + padding"] = size - sum(groups.values())
    return {"bytes": size, "compressed": dict(groups)}


def report(apk, previous, variant, out, folder):
    data = dict(inventory(apk), variant=variant)
    folder.mkdir(exist_ok=True, parents=True)
    print(f"### APK · {variant} · {data['bytes']:,} B", file=out)
    if previous and previous.exists():
        last = json.loads(previous.read_text())
        if last["variant"] != variant:
            raise ValueError("Do not compare debug to release")
        diff = data["bytes"] - last["bytes"]
        warn = "⚠️ " if diff >= 300_000 else ""
        print(f"{warn}差值 {diff:+,} B", file=out)
    else:
        print("暂无同类型基线。", file=out)
    for group, size in data["compressed"].items():
        print(f"- {group} · {size:,} B", file=out)
    analyzer = shutil.which("apkanalyzer")
    if analyzer:
        with (folder / "dex-packages.txt").open("w") as dest:
            subprocess.run([analyzer, "dex", "packages", "--defined-only", str(apk)],
                           stdout=dest, check=True)
    target = folder / "size.json"
    target.write_text(json.dumps(data, indent=2) + "\n")
    lint = Path("app/build/reports/lint-results-debug.xml")
    if lint.exists():
        with (folder / "candidates.txt").open("w") as dest:
            for issue in ET.parse(lint).iter("issue"):
                if issue.get("id") in ("UnusedResources", "UnusedIds"):
                    print(issue.get("message"), file=dest)


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("apk", type=Path)
    cli.add_argument("--previous", type=Path)
    cli.add_argument("--variant", choices=("debug", "release"), required=True)
    args = cli.parse_args()
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a") as out:
        report(args.apk, args.previous, args.variant, out, Path("build/apk-totals"))
