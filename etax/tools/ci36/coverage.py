"""Rank uncovered lines from Kover XML. No thresholds. Optional static planning inventory."""
from collections import Counter
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def inventory():
    main, tests = Counter(), Counter()
    for source, counter in (("main", main), ("test", tests), ("testDebug", tests)):
        root = Path("app/src") / source / "kotlin/io/github/mangi/eta"
        for file in root.rglob("*.kt"):
            counter[str(file.parent.relative_to(root))] += len(file.read_text().splitlines())
    return [(size - min(size, tests[key]), key, size, tests[key]) for key, size in main.items()]


def coverage(xml):
    for pkg in ET.parse(xml).iter("package"):
        for line in pkg.findall("counter"):
            if line.get("type") == "LINE":
                missed, covered = int(line.get("missed")), int(line.get("covered"))
                yield missed, pkg.get("name"), missed + covered, covered


if __name__ == "__main__":
    measured = len(sys.argv) == 2
    print("## 漏测行数前 20" if measured else "## 源码和同路径测试行数差前 20（静态估算，不代表覆盖率）")
    print("|包|源码行|", "覆盖行" if measured else "测试行", "|\n|---|---:|---:|")
    for _, package, size, hits in sorted(coverage(sys.argv[1]) if measured else inventory(), reverse=True)[:20]:
        print(f"|{package}|{size}|{hits}|")
