"""Compare the control edges from WebBar38Test and charts38 at 2 px/vp."""
import json
import sys
from pathlib import Path


def nodes(root):
    identity = root.get("id") or root.get("$attrs", {}).get("id")
    if identity and "$rect" in root:
        yield identity, [float(value)/2 for value in root["$rect"].split(",")]
    for child in root.get("$children", []):
        yield from nodes(child)


def verify(name, image, targets):
    folder = Path(sys.argv[1]) / ("data49-artifact-gallery" + name)
    tree = json.loads((folder / (image+"-tree.json")).read_text())
    boxes = dict(nodes(tree))
    for element, expected in targets.items():
        delta = max(abs(a-b) for a, b in zip(expected, boxes[element]))
        print(name or "light", image, element, delta)
        if delta >= 2:
            raise ValueError((element, expected, boxes[element]))


for mode in ("", "-dark"):
    verify(mode, "web", {"artifact-save": (248, 6, 56, 44), "artifact-close": (312, 6, 56, 44)})
verify("-cover", "web", {"artifact-save": (12, 90, 109, 53), "artifact-close": (129, 90, 109, 53)})
for mode in ("", "-dark", "-large"):
    large = mode == "-large"
    for kind, y, big_y in (("BAR",276,350),("LINE",276,350),("AREA",276,350),("TABLE",167,239),("SHARE",367,399)):
        verify(mode, kind, {"example-chart-toggle": (16, big_y if large else y, 160 if large else 96, 61 if large else 44)})
