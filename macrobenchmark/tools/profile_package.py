"""Check recorded rules and a built, unsigned APK without uploading or installing it."""
import argparse
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET
from zipfile import ZipFile

APP = "Lio/github/mangi/eta/"
FIXTURE = APP + "measure/"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def recorded_rules(source):
    lines = []
    for raw in source.splitlines():
        rule = raw.strip()
        if not rule or rule.startswith("#") or FIXTURE in rule:
            continue
        if "*" in rule or not re.match(r"^[HSP]*L[^;]+;(?:->.+)?$", rule):
            raise ValueError("Expected an exact class or method from BaselineProfileRule")
        lines.append(rule)
    # A method merely taking a screen type as an argument does not record that screen.
    owners = {rule.lstrip("HSP").split(";", 1)[0].split("$", 1)[0] for rule in lines}
    for name in ("ui/MainActivity", "ui/screens/desktop/DesktopChatScreenKt", "agent/overlay/TaskIslandKt"):
        if APP + name not in owners:
            raise ValueError(f"Profile lacks {name}")
    return "\n".join(dict.fromkeys(lines)) + "\n"


def verify(apk, manifest, reference=None):
    main = ET.parse(manifest).getroot().find("application")
    if main is None or main.get(ANDROID + "debuggable") == "true":
        raise ValueError("Expected the non-debuggable merged manifest")
    if not any(
        item.get(ANDROID + "name") == "androidx.profileinstaller.ProfileInstallerInitializer"
        and provider.get(ANDROID + "name") == "androidx.startup.InitializationProvider"
        and provider.get(ANDROID + "enabled") != "false"
        for provider in main.findall("provider") for item in provider.findall("meta-data")
    ):
        raise ValueError("Missing automatic profile installation for sideloads")
    result = {"apkBytes": apk.stat().st_size, "profileInstaller": True}
    with ZipFile(apk) as package:
        for name, magic in (("baseline.prof", b"pro\0"), ("baseline.profm", b"prm\0")):
            entry = package.getinfo("assets/dexopt/" + name)
            payload = package.read(entry)
            if not payload.startswith(magic) or len(payload) <= 8:
                raise ValueError("Invalid " + name)
            result[name] = {"bytes": entry.file_size, "packedBytes": entry.compress_size}
    if reference is not None:
        result["deltaBytes"] = result["apkBytes"] - reference.stat().st_size
        result["needsExplanation"] = result["deltaBytes"] > 200 * 1024
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(required=True, dest="task")
    extract = sub.add_parser("extract")
    extract.add_argument("capture", type=Path)
    extract.add_argument("destination", type=Path)
    check = sub.add_parser("verify")
    check.add_argument("apk", type=Path)
    check.add_argument("merged_manifest", type=Path)
    check.add_argument("--reference", type=Path)
    args = parser.parse_args()
    if args.task == "extract":
        output = recorded_rules(args.capture.read_text(encoding="utf8"))
        args.destination.write_text(output, encoding="utf8")
        print(json.dumps({"rules": len(output.splitlines())}))
    else:
        print(json.dumps(verify(args.apk, args.merged_manifest, args.reference)))
