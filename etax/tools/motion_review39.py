#!/usr/bin/env python3
"""Contact sheets and 0.2x playback from actual 16ms Compose capture sequences.

Inputs are the motion39 roots copied from the before and after CI artifacts.
This tool never synthesizes missing frames, and never treats heuristics as acceptance.
Requires the same host-side Pillow used by existing screenshot review tools.
"""
import argparse
import collections
import csv
import html
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw


def sequences(root):
    result = {}
    for trace in sorted(root.rglob("labels.tsv")):
        path = trace.parent
        images = sorted(path.glob("*.png"))
        numbers = [int(p.stem) for p in images if p.stem.isdecimal()]
        if not numbers or len(numbers) != len(images) or numbers != list(range(numbers[-1] + 1)):
            raise ValueError(f"Missing/duplicate/non-numbered frame in {path}: {numbers}")
        result[path.relative_to(root).as_posix()] = (images, trace)
    return result


def read_images(paths):
    frames = []
    for path in paths:
        with Image.open(path) as source:
            image = source.convert("RGB")
        frames.append(image)
    if len({frame.size for frame in frames}) != 1:
        raise ValueError(f"Mixed frame sizes: {paths[0].parent}")
    return frames


def sheet(rows, out):
    # Full frames remain in the CI artifact; only explicitly labelled contact-sheet thumbnails are resized.
    thumbs = []
    for label, frames in rows:
        width = min(220, frames[0].width)
        height = round(frames[0].height * width / frames[0].width)
        columns = 6
        line_count = (len(frames) + columns - 1) // columns
        image = Image.new("RGB", (columns * (width + 4), 22 + line_count * (height + 20)), "white")
        draw = ImageDraw.Draw(image)
        draw.text((4, 4), label, fill="black")
        for index, frame in enumerate(frames):
            x = (index % columns) * (width + 4)
            y = 22 + (index // columns) * (height + 20)
            draw.text((x + 2, y), f"{index * 16:03} ms", fill="black")
            image.paste(frame.resize((width, height), Image.Resampling.LANCZOS), (x, y + 16))
        thumbs.append(image)
    result = Image.new("RGB", (max(i.width for i in thumbs), sum(i.height for i in thumbs)), "white")
    y = 0
    for image in thumbs:
        result.paste(image, (0, y))
        y += image.height
        image.close()
    result.save(out)
    result.close()


def playback(frames, path):
    # GIF duration is an integer multiple of its 10ms timing unit: 16 ms x 5 = 80 ms.
    frames[0].save(path, save_all=True, append_images=frames[1:], duration=80, loop=0, disposal=2)


def warnings(frames, trace):
    width, height = frames[0].size
    positions = collections.defaultdict(lambda: collections.defaultdict(set))
    with trace.open(encoding="utf-8", newline="") as source:
        for row in csv.DictReader(source, delimiter="\t"):
            positions[int(row["frame"])][row["text"]].add(tuple(float(row[k]) for k in ("left", "top", "right", "bottom")))
    messages = []
    previous = {}
    for frame_no in range(len(frames)):
        labels = positions[frame_no]
        # These are semantic bounds, not glyph raster bounds. A repeated label or jump may be intended.
        for text, boxes in labels.items():
            if len(boxes) > 1:
                messages.append(f"frame {frame_no}: repeated label {text!r}")
            for left, top, right, bottom in boxes:
                if right <= left or bottom <= top or left < -1 or top < -1 or right > width + 1 or bottom > height + 1:
                    messages.append(f"frame {frame_no}: empty/off-canvas label {text!r}")
            if len(boxes) == 1 and len(previous.get(text, ())) == 1:
                old, current = next(iter(previous[text])), next(iter(boxes))
                dx = (current[0] + current[2] - old[0] - old[2]) / 2
                dy = (current[1] + current[3] - old[1] - old[3]) / 2
                if dx * dx + dy * dy > 24 * 24:
                    messages.append(f"frame {frame_no}: label moves more than 24 px in one step {text!r}")
        if all(lo == hi for lo, hi in frames[frame_no].getextrema()):
            messages.append(f"frame {frame_no}: uniform entire bitmap")
        previous = labels
    if len(frames) >= 7:
        changes = [bool(ImageChops.difference(a, b).getbbox()) for a, b in zip(frames[-7:-1], frames[-6:])]
        if any(changes):
            messages.append("last six frame pairs still change pixels (inspect settled vs active content; not a redraw counter)")
    return messages


def build(before, after, output, before_ref, after_ref):
    before_set, after_set = sequences(before), sequences(after)
    output.mkdir(parents=True, exist_ok=True)
    sections = []
    for index, name in enumerate(sorted(set(before_set) | set(after_set))):
        folder = output / f"{index:03}"
        folder.mkdir(exist_ok=True)
        pair = []
        notes = []
        before_size = after_size = None
        for label, ref, records in (("before", before_ref, before_set), ("after", after_ref, after_set)):
            if name not in records:
                notes.append(f"{label} ({ref}): missing; no invented comparison")
                continue
            files, trace = records[name]
            frames = read_images(files)
            pair.append((f"{label} {ref}", frames))
            if label == "before":
                before_size = len(frames), frames[0].size
            else:
                after_size = len(frames), frames[0].size
            playback(frames, folder / f"{label}-slow.gif")
            notes.extend(f"{label}: {warning}" for warning in warnings(frames, trace))
        comparable = before_size is not None and before_size == after_size
        if not comparable:
            notes.append("Not a matched before/after pair: missing sequence or frame count/dimensions differ")
        sheet(pair, folder / "sheet.png")
        for _, frames in pair:
            for frame in frames:
                frame.close()
        (folder / "warnings.txt").write_text("\n".join(notes) + "\n", encoding="utf-8")
        title = html.escape(name)
        links = " ".join(f'<a href="{folder.name}/{label}-slow.gif">{label} slow .2x</a>'
                         for label, records in (("before", before_set), ("after", after_set)) if name in records)
        sections.append(f'<section><h2>{title}</h2><p>{("Matched dimensions and count" if comparable else "Unmatched; inspect independently")}</p>'
                        f'<p>{links} <a href="{folder.name}/warnings.txt">Review hints</a></p>'
                        f'<a href="{folder.name}/sheet.png"><img loading="lazy" src="{folder.name}/sheet.png" alt="{title}"></a></section>')
    if not sections:
        raise ValueError("No frame sequence found; point to the actual motion39 report directory")
    (output / "index.html").write_text('<!doctype html><meta charset="utf-8"><title>Motion 39</title>'
        '<style>body{font:16px system-ui;max-width:1000px;margin:24px auto;padding:0 16px}img{max-width:100%}</style>'
        f'<h1>Motion 39: {html.escape(before_ref)} → {html.escape(after_ref)}</h1>'
        '<p>Real captured frames at 16 ms logical test-clock steps. GIF playback is 5× slower. '
        'The sheet is a downscaled review aid. Hints are not acceptance or real-device frame timing.</p>'
        + "\n".join(sections), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--before", type=Path, required=True)
    parser.add_argument("--after", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--before-ref", required=True)
    parser.add_argument("--after-ref", required=True)
    args = parser.parse_args()
    build(args.before, args.after, args.out, args.before_ref, args.after_ref)
