"""Verify Android string keys and Java Formatter arguments for all three supported locales."""
import argparse
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

VARIANTS = ("values", "values-b+zh+Hans", "values-b+zh+Hant")
FORMAT = re.compile(r"%(?:(\d+)\$)?([-#+ 0,(<]*)(?:\d+)?(?:\.\d+)?(t[A-Za-z]|T[A-Za-z]|[bBhHsScCdoxXeEfgGaAn%])")
REFERENCE = re.compile(r"(?:\bR\.string\.|@string/)(\w+)")


def arguments(text):
    result = Counter()
    previous = 0
    implicit = 1
    for match in FORMAT.finditer(text):
        index, flags, conversion = match.groups()
        if conversion in ("n", "%"):
            continue
        if index:
            previous = int(index)
        elif "<" not in flags:
            previous = implicit
            implicit += 1
        result[(previous, conversion[0].lower() + conversion[1:])] += 1
    return result


def read_strings(folder):
    strings = {}
    for path in sorted(folder.glob("*.xml")):
        for node in ET.parse(path).getroot().findall("string"):
            key = node.attrib["name"]
            if key in strings:
                raise ValueError(f"{path}: duplicate string {key}")
            text = "".join(node.itertext())
            args = arguments(text) if node.get("formatted") != "false" else Counter()
            strings[key] = path, node.get("translatable") != "false", args
    if not strings:
        raise ValueError(f"{folder}: missing string resources")
    return strings


def check(root, unused_report):
    res = root / "app/src/main/res"
    base = read_strings(res / VARIANTS[0])
    errors = []
    for locale in VARIANTS[1:]:
        local = read_strings(res / locale)
        for key in sorted(base.keys() | local.keys()):
            if key not in base:
                errors.append(f"{local[key][0]}: {key} has no default resource")
                continue
            path, translatable, expected = base[key]
            if not translatable:
                continue
            if key not in local:
                errors.append(f"{locale}: missing {key} ({path.name})")
            elif local[key][2] != expected:
                errors.append(f"{local[key][0]}: {key}: expected {dict(expected)}, got {dict(local[key][2])}")
    if unused_report:
        used = set()
        for file in (root / "app/src").rglob("*"):
            if file.suffix in {".kt", ".java", ".xml"} and file.is_file():
                used.update(REFERENCE.findall(file.read_text(encoding="utf8")))
        unused_report.parent.mkdir(parents=True, exist_ok=True)
        unused_report.write_text("\n".join(sorted(base.keys() - used)) + "\n", encoding="utf8")
        print(f"{len(base.keys() - used)} strings without static references (advisory)")
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("."))
    parser.add_argument("--unused-report", type=Path)
    args = parser.parse_args()
    errors = check(args.root, args.unused_report)
    for error in errors:
        print(error, file=sys.stderr)
    print(f"Three locales checked, {len(errors)} errors")
    return int(bool(errors))


if __name__ == "__main__":
    sys.exit(main())
