"""Run each shard from scratch and preserve every JUnit report, including failures."""
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path
from xml.etree import ElementTree


def collect(report):
    tests, skipped, failures = [], [], []
    for xml in sorted(report.glob("TEST-*.xml")):
        for case in ElementTree.parse(xml).iter("testcase"):
            key = case.attrib["classname"] + "." + case.attrib["name"]
            tests.append(key)
            if case.find("skipped") is not None:
                skipped.append(key)
            if case.find("failure") is not None or case.find("error") is not None:
                failures.append(key)
    return sorted(tests), sorted(skipped), sorted(failures)


def main():
    shard = os.environ["ETA_SHARD"]
    dest = Path("build/repeated") / shard
    src = Path("app/build/test-results/testDebugUnitTest")
    dest.mkdir(parents=True, exist_ok=False)
    first, bad = None, False
    for trial in range(1, 21):
        if src.exists():
            shutil.rmtree(src)
        print(f"Starting {shard} {trial}/20", flush=True)
        code = subprocess.run([
            "./gradlew", "--no-configuration-cache", "--max-workers=2", "--build-cache",
            "-I", "etax/tools/ci36/shards.gradle",
            "-Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8",
            ":app:testDebugUnitTest", "--rerun",
        ]).returncode
        folder = dest / str(trial)
        folder.mkdir()
        for xml in src.glob("TEST-*.xml"):
            shutil.copyfile(xml, folder / xml.name)
        tests, skipped, failed = collect(folder)
        if first is None:
            first = tests
        record = dict(trial=trial, exit_code=code, count=len(tests), failed=failed,
                      skipped=skipped, same_cases=tests == first)
        with (dest / "trials.jsonl").open("a") as output:
            output.write(json.dumps(record) + "\n")
        print(record, flush=True)
        if not tests:
            sys.exit("No tests ran. Stopping this shard.")
        if code or failed or tests != first:
            bad = True
    return int(bad)


if __name__ == "__main__":
    sys.exit(main())
