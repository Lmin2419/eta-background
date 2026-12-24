"""Summarize silent catches, and flag narrow cursor/stream leaks. No source in CI summaries."""
from collections import Counter
from pathlib import Path
import os
import re
import sys
import xml.etree.ElementTree as ET


def classify(text):
    silent = re.finditer(r"catch\s*\(\s*_\s*:\s*([\w.]+)\s*\)\s*\{", text)
    for match in silent:
        body = text[match.end():].split("}", 1)[0].strip()
        kind = match[1].split(".")[-1]
        if not body:
            yield "empty"
        elif re.search(r"\bthrow\b", body):
            yield "propagates"
        elif kind in ("Throwable", "Exception", "RuntimeException"):
            yield "broad fallback"
        else:
            yield "typed fallback"


def resource_leaks(text):
    # Only definite discarded constructions, never assignments, returns or multiline chains.
    for line, expr in enumerate(text.splitlines(), 1):
        if re.fullmatch(r"\s*(FileInputStream|FileOutputStream|RandomAccessFile)\([^()]*\)\s*;?\s*", expr):
            tail = "\n".join(text.splitlines()[line:]).lstrip()
            if not tail.startswith((".", "?.", "?:")):
                yield line


def main():
    counts = Counter()
    issues = []
    for path in Path("app/src/main/kotlin").rglob("*.kt"):
        text = path.read_text()
        counts.update(classify(text))
        issues.extend((path, n, "Discarded stream") for n in resource_leaks(text))
    report = Path("build/detekt.xml")
    if report.exists():
        for file in ET.parse(report).iter("file"):
            for error in file.iter("error"):
                issues.append((file.get("name"), error.get("line"), error.get("source")))
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a") as summary:
        for stream in (sys.stdout, summary):
            print("Silent catch inventory", sum(counts.values()), dict(counts), file=stream)
            for path, line, rule in issues:
                print(f"- {path}:{line} {rule}", file=stream)
    return int(bool(issues))


if __name__ == "__main__":
    sys.exit(main())
