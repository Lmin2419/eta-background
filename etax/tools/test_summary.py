#!/usr/bin/env python3
"""汇总 app/build/test-results/testDebugUnitTest 里的结果：总数、失败、每个失败的类 / 方法 / 信息。

注意：目录里会留着以前跑过的测试类的结果；只关心这次的，就看 --since 之后改过的文件（秒级时间戳）。
用法：python3 etax/tools/test_summary.py [--since <unix 秒>]
"""
import glob
import os
import pathlib
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
since = float(sys.argv[sys.argv.index("--since") + 1]) if "--since" in sys.argv else 0.0
total = failed = 0
for path in sorted(glob.glob(str(ROOT / "app/build/test-results/testDebugUnitTest/TEST-*.xml"))):
    if os.path.getmtime(path) < since:
        continue
    suite = ET.parse(path).getroot()
    total += int(suite.get("tests", 0))
    failed += int(suite.get("failures", 0)) + int(suite.get("errors", 0))
    for case in suite.iter("testcase"):
        problem = case.find("failure") if case.find("failure") is not None else case.find("error")
        if problem is not None:
            print("FAIL", case.get("classname"), case.get("name"), (problem.get("message") or "")[:400])
print("tests", total, "failed", failed)
