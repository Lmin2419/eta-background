#!/usr/bin/env python3
"""Compare PNG screenshots of Android CI device-mode-screens runs (offline, Pillow only)."""
from __future__ import annotations

import argparse
import hashlib
import html
from pathlib import Path, PurePosixPath

from PIL import Image, ImageChops, ImageStat

PIXEL_TOL = 2.0 / 255.0  # per-pixel noise floor, keeps the metric robust


def is_safe_rel(rel: str) -> bool:
    pp = PurePosixPath(rel)
    return not pp.is_absolute() and all(p not in ("", "..") for p in pp.parts)


def walk_pngs(root):
    found = {}
    if not root:
        return found
    base = Path(root)
    if not base.is_dir():
        return found
    for path in sorted(base.rglob("*")):
        if not (path.is_file() and path.suffix.lower() == ".png"):
            continue
        rel = path.relative_to(base).as_posix()
        if is_safe_rel(rel):
            found[rel] = path
    return found


def load_rgb(path):
    with Image.open(path) as im:
        rgba = im.convert("RGBA")
        plate = Image.new("RGBA", rgba.size, (255, 255, 255, 255))
        plate.alpha_composite(rgba)
        return plate.convert("RGB")


def pixel_score(old, new, tol=PIXEL_TOL):
    """Mean absolute channel difference in [0,1], ignoring sub-tolerance noise."""
    if old.size != new.size:
        return None
    diff = ImageChops.difference(old, new)
    cut = int(round(max(0.0, min(1.0, tol)) * 255.0))
    if cut:
        diff = diff.point(lambda v: 0 if v <= cut else v)
    return sum(ImageStat.Stat(diff).mean) / (3.0 * 255.0)


def montage(a, b):
    width, height = max(a.width, b.width), max(a.height, b.height)
    before, after = (Image.new("RGB", (width, height)) for _ in range(2))
    before.paste(a)
    after.paste(b)
    diff = ImageChops.difference(before, after).point(lambda value: min(255, value * 3))
    canvas = Image.new("RGB", (width * 3 + 12, height), "#303030")
    for index, panel in enumerate((before, after, diff)):
        canvas.paste(panel, (index * (width + 6), 0))
    canvas.thumbnail((1800, 1200), Image.Resampling.LANCZOS)
    return canvas


def safe_name(rel, status, used):
    stem = "".join(c if (c.isascii() and c.isalnum()) or c in "-_." else "_"
                   for c in PurePosixPath(rel).name)[-48:] or "image"
    digest = hashlib.sha256(rel.encode("utf-8", "surrogateescape")).hexdigest()[:10]
    name = f"{status}-{digest}-{stem}"
    if not name.lower().endswith(".png"):
        name += ".png"
    stem, n = name[:-4], 0
    while name in used:
        n += 1
        name = f"{stem}-{n}.png"
    used.add(name)
    return name


STYLE = ("body{font:14px system-ui,sans-serif;margin:24px;background:#111;color:#eee}"
         "table{border-collapse:collapse;width:100%}th,td{border-bottom:1px solid #333;"
         "padding:8px;vertical-align:top;text-align:left}img{max-width:520px;display:block;"
         "border:1px solid #444}.color{color:#ffb347}.size{color:#ff7676}"
         ".added{color:#7ec699}.removed{color:#9ecbff}.error{color:#f66}")


def build_index(rows, summary):
    body = []
    for rel, status, metric, fname in rows:
        cell = "-"
        if fname:
            esc = html.escape(fname, quote=True)
            cell = (f'<a href="{esc}" download="{esc}"><img src="{esc}" '
                    f'alt="{html.escape(rel, quote=True)}" loading="lazy"></a>')
        body.append(f'<tr><td>{html.escape(rel)}</td><td class="{status}">{status}</td>'
                    f'<td>{html.escape(metric)}</td><td>{cell}</td></tr>')
    return ("<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\">"
            "<title>Screenshot diff</title><style>" + STYLE + "</style>"
            "<h1>Screenshot diff</h1><p>" + html.escape(summary) + "</p>"
            "<table><thead><tr><th>File</th><th>Status</th><th>Metric</th>"
            "<th>Before / after / difference (click to download)</th></tr></thead><tbody>"
            + "".join(body) + "</tbody></table></html>")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--current", required=True, help="new screenshots directory")
    ap.add_argument("--baseline", default=None, help="baseline directory (optional)")
    ap.add_argument("--out", required=True, help="output directory for diffs + index")
    ap.add_argument("--threshold", type=float, default=0.001,
                    help="max tolerated mean colour difference in 0..1")
    args = ap.parse_args(argv)
    if not 0.0 <= args.threshold <= 1.0:
        ap.error("--threshold must be within 0..1")

    current = walk_pngs(args.current)
    baseline = walk_pngs(args.baseline)
    out_dir = Path(args.out)
    out_dir.mkdir(parents=True, exist_ok=True)
    used, rows, counts = set(), [], {}

    if not baseline or not current:
        note = "No baseline screenshots available" if current else "No current screenshots available"
        (out_dir / "index.html").write_text(build_index([], note), encoding="utf-8")
        print(note)
        return 0

    for rel in sorted(set(current) | set(baseline)):
        cur, old = current.get(rel), baseline.get(rel)
        try:
            if cur is not None and old is not None:
                new_img, old_img = load_rgb(cur), load_rgb(old)
                if new_img.size != old_img.size:
                    status = "size"
                    metric = (f"{old_img.width}x{old_img.height} -> "
                              f"{new_img.width}x{new_img.height}")
                else:
                    score = pixel_score(old_img, new_img)
                    if score is None or score <= args.threshold:
                        continue  # identical or within tolerance: skip
                    status, metric = "color", f"{score:.4f}"
                image = montage(old_img, new_img)
            elif cur is not None:
                status, metric, image = "added", "-", load_rgb(cur)
            else:
                status, metric, image = "removed", "-", load_rgb(old)
        except (OSError, ValueError):
            status, metric, image = "error", "unreadable", None

        counts[status] = counts.get(status, 0) + 1
        if image is None:
            rows.append((rel, status, metric, None))
            continue
        fname = safe_name(rel, status, used)
        try:
            image.save(out_dir / fname)
        except OSError:
            rows.append((rel, "error", "save failed", None))
            continue
        rows.append((rel, status, metric, fname))

    summary = ", ".join(f"{k}={v}" for k, v in sorted(counts.items())) or "no differences"
    (out_dir / "index.html").write_text(build_index(rows, summary), encoding="utf-8")
    print(summary)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
