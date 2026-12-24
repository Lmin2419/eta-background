"""Keep baseline keyed by finding, not line number. Fail on new occurrences, never baseline errors."""
import argparse
from collections import Counter
import hashlib
import json
import os
from pathlib import Path
import xml.etree.ElementTree as ET


def read_report(path):
    report = ET.parse(path).getroot()
    if report.tag != "issues":
        raise ValueError("Expected an Android Lint XML report")
    for issue in report.findall("issue"):
        severity = issue.get("severity")
        if severity not in ("Warning", "Error", "Fatal"):
            continue
        loc = issue.find("location")
        attrs = loc.attrib if loc is not None else {}
        source = "/" + attrs.get("file", "project").replace("\\", "/")
        # Keep the full source path including nested ui/app and agent/app folders.
        file = source.lstrip("/")
        for prefix in ("/app/src/", "/gradle/", "/app/"):
            if prefix in source:
                file = prefix.strip("/") + "/" + source.split(prefix, 1)[1]
                break
        line = attrs.get("line", "1")
        context = issue.get("errorLine1", "").strip()
        key = json.dumps([file, issue.get("message"), context], ensure_ascii=False)
        fingerprint = hashlib.sha256(key.encode()).hexdigest()[:24]
        yield severity, issue.attrib["id"], file, line, fingerprint


def check(report, baseline, out, write=False):
    findings = list(read_report(report))
    counts = Counter(rule for severity, rule, *_ in findings if severity == "Warning")
    print("### Android Lint", file=out)
    for rule, count in counts.most_common():
        print(f"- {rule} · {count}", file=out)
    if write:
        if any(x[0] != "Warning" for x in findings):
            raise ValueError("Resolve errors before creating a baseline")
        by_rule = {}
        for _, rule, _, _, key in findings:
            by_rule.setdefault(rule, []).append(key)
        baseline.write_text("{\n" + ",\n".join(
            f'  "{rule}": {json.dumps(sorted(keys))}' for rule, keys in sorted(by_rule.items())
        ) + "\n}\n")
    seen = {name: Counter(items) for name, items in json.loads(baseline.read_text()).items()}
    new = 0
    for severity, rule, file, line, key in findings:
        prior = seen.setdefault(rule, Counter())
        if severity == "Warning" and prior[key]:
            prior[key] -= 1
        else:
            new += 1
            print(f"::error file={file},line={line}::{rule}")
            print(f"- {rule} · {file}:{line}", file=out)
    print(f"{sum(counts.values())} warnings, {new} unexpected")
    return new


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--write", action="store_true")
    args = cli.parse_args()
    if args.write and os.getenv("GITHUB_ACTIONS") == "true":
        cli.error("Baseline updates require local review")
    with open(os.environ.get("GITHUB_STEP_SUMMARY", os.devnull), "a") as summary:
        raise SystemExit(int(check(Path("app/build/reports/lint-results-debug.xml"),
                                   Path("app/lint-existing.json"), summary, args.write) > 0))
