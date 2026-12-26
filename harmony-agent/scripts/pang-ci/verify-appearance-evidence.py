"""Pure I2 comparator candidate; no emulator/CLI control and no preview substitutions.
The future collector must normalize real own-window selector rectangles into integer
window-local x,y,width,height, retaining original JSON and image SHA256 separately.
No available geometry or ambiguous owner means no evidence, not a passed comparison.
"""
import json
import sys
from pathlib import Path
from PIL import Image

BUNDLE = "com.example.harmonyagent"
IDS = ("pang-appearance-theme", "pang-appearance-theme-value", "pang-interface-scale-value")
STAGES = ("light100", "dark100", "system100", "scale90", "restored100")
THEMES = {"light": {"Light", "浅色", "淺色"}, "dark": {"Dark", "深色"},
          "system": {"Follow system", "跟随系统", "跟隨系統"}}


def rectangle(node, size):
    rect = node.get("rect")
    if not isinstance(rect, list) or len(rect) != 4 or any(type(x) is not int for x in rect):
        raise ValueError("missing normalized component rectangle")
    x, y, w, h = rect
    if min(x, y) < 0 or min(w, h) < 2 or x + w > size[0] or y + h > size[1]:
        raise ValueError("component outside the screenshot")
    return rect


def checked_element(report, expected_id, window, size):
    nodes = report.get("matches")
    if not isinstance(nodes, list) or len(nodes) != 1 or not isinstance(nodes[0], dict):
        raise ValueError("one exact own element required")
    node = nodes[0]
    if node.get("id") != expected_id or node.get("window") != BUNDLE or type(node.get("windowId")) is not int or node["windowId"] != window or node.get("hidden") or node.get("covered"):
        raise ValueError("not the exact visible own-window component")
    return node, rectangle(node, size)


def frame(record, image):
    if record.get("source") != "native-own-window" or record.get("bundle") != BUNDLE or type(record.get("windowId")) is not int or record["windowId"] < 0 or type(record.get("pid")) is not int or record["pid"] <= 0:
        raise ValueError("missing native own-window provenance")
    expected_stage = record.get("stage")
    expected_theme = "light" if expected_stage == "light100" else "dark" if expected_stage == "dark100" else "system"
    expected_scale = "90%" if expected_stage == "scale90" else "100%"
    if image.width < 100 or image.height < 100:
        raise ValueError("invalid native frame dimensions")
    rgb = image.convert("L")
    hist = rgb.histogram(); total = image.width * image.height
    if max(sum(hist[i:i + 16]) for i in range(0, 256, 16)) > total * .995:
        raise ValueError("uniform/blank screenshot")
    reports = record.get("elements")
    if not isinstance(reports, dict) or set(reports) != set(IDS):
        raise ValueError("missing fixed appearance components")
    row, row_rect = checked_element(reports[IDS[0]], IDS[0], record["windowId"], image.size)
    value, value_rect = checked_element(reports[IDS[1]], IDS[1], record["windowId"], image.size)
    scale, scale_rect = checked_element(reports[IDS[2]], IDS[2], record["windowId"], image.size)
    if value.get("text") not in THEMES[expected_theme] or scale.get("text") != expected_scale:
        raise ValueError("selected theme/scale label does not match the step")
    x,y,w,h = row_rect; vx,vy,vw,vh = value_rect
    if not (x <= vx and y <= vy and vx + vw <= x + w and vy + vh <= y + h):
        raise ValueError("selected theme label is not inside its own row")
    # The crop is relative only to the observed theme row, never a hardcoded screen position.
    # Median over the inset chooses the row surface rather than thin text glyphs.
    ix, iy = max(1,w//10),max(1,h//10)
    if w <= 2*ix or h <= 2*iy:
        raise ValueError("theme row too small to measure")
    region = rgb.crop((x+ix,y+iy,x+w-ix,y+h-iy))
    def kth(histogram, index):
        for value,count in enumerate(histogram):
            if index < count:return value
            index -= count
        raise ValueError("invalid luminance histogram")
    n=region.width*region.height; hist=region.histogram()
    lum=(kth(hist,(n-1)//2)+kth(hist,n//2))/2
    return {"windowId":record["windowId"],"pid":record["pid"],"size":image.size,
            "luminance":lum,"theme_row_height":h,"scale_label_height":scale_rect[3]}


def compare(records, images):
    if [r.get("stage") for r in records] != list(STAGES) or len(images) != len(STAGES):
        raise ValueError("all five fixed captures required in order")
    checked = [frame(record,image) for record,image in zip(records,images)]
    if len({(c["windowId"],c["pid"],c["size"]) for c in checked}) != 1:
        raise ValueError("captures not from one live native app window/process/size")
    light,dark,system,scaled,restored = checked
    if light["luminance"] - dark["luminance"] < 80:
        raise ValueError("actual light/dark surface contrast not shown")
    if min(abs(system["luminance"]-light["luminance"]),abs(system["luminance"]-dark["luminance"])) > 35:
        raise ValueError("follow-system surface not consistent with either measured palette")
    if abs(scaled["luminance"]-system["luminance"]) > 35 or abs(restored["luminance"]-system["luminance"]) > 35:
        raise ValueError("scale unexpectedly changes selected theme surface")
    ratios = []
    for key in ("theme_row_height","scale_label_height"):
        normal = system[key]
        r = scaled[key] / normal
        if not .80 <= r <= 1.03:
            raise ValueError("unexpected component geometry on scale change")
        if abs(restored[key]-normal)>max(2,normal*.03):
            raise ValueError("original component geometry not restored")
        ratios.append(r)
    if not any(.84 <= r <= .96 for r in ratios):
        raise ValueError("no real size change demonstrated by either component")
    return {"stages_checked":len(checked),"light_luminance":light["luminance"],"dark_luminance":dark["luminance"],
            "system_luminance":system["luminance"],"scale_row_ratio":ratios[0],"scale_label_ratio":ratios[1],"restored_geometry":True}


if __name__ == "__main__":
    # Read-only comparator for five explicitly named actual screenshots; caller preserves raw evidence.
    directory = Path(sys.argv[1]); records = json.loads((directory/"appearance-evidence.json").read_text())
    images = []
    try:
        for name in STAGES:
            image=Image.open(directory/(name+".jpeg")); images.append(image)
        print(json.dumps(compare(records,images),separators=(",",":")))
    finally:
        for image in images:image.close()
