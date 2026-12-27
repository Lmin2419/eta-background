#!/usr/bin/env python3
"""Build a side-by-side review image from two existing, genuine screenshots.

Preserves aspect ratio, never crops or fabricates app UI, and records the two
original file hashes, dimensions and explicit identifiers. Runs offline.
"""
import argparse
import hashlib
import json
from pathlib import Path

from PIL import Image, ImageDraw

Image.MAX_IMAGE_PIXELS = 20_000_000

def read_image(path):
    with Image.open(path) as source:
        if source.format not in ("PNG", "JPEG") or getattr(source, "n_frames", 1) != 1:
            raise ValueError("expected one original PNG or JPEG screenshot")
        if source.width * source.height > Image.MAX_IMAGE_PIXELS:
            raise ValueError("image dimensions exceed review bound")
        original = source.size
        return source.convert("RGB"), original

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def fit(image, height):
    width = max(1, round(image.width * height / image.height))
    return image.resize((width, height), Image.Resampling.LANCZOS)

def make(android, harmony, output, page, android_ref, harmony_ref, max_height):
    if not 128 <= max_height <= 2048:
        raise ValueError("max-height must be 128–2048")
    if android.resolve() == harmony.resolve() or output.resolve() in (android.resolve(), harmony.resolve()):
        raise ValueError("two different original screenshots and a separate output are required")
    if output.exists() or output.with_suffix(".json").exists():
        raise ValueError("review output already exists")
    a, a_size = read_image(android)
    h, h_size = read_image(harmony)
    display_height = min(max_height, a.height, h.height)
    a, h = fit(a, display_height), fit(h, display_height)
    pad, gap, title = 16, 24, 34
    width = a.width + h.width + 2 * pad + gap
    if width > 4096:
        raise ValueError("comparison width exceeds review bound")
    canvas = Image.new("RGB", (width, display_height + title + pad), "#f4f4f4")
    draw = ImageDraw.Draw(canvas)
    draw.text((pad, 8), f"Android · {a_size[0]}x{a_size[1]}", fill="#202020")
    draw.text((pad + a.width + gap, 8), f"Harmony · {h_size[0]}x{h_size[1]}", fill="#202020")
    canvas.paste(a, (pad, title))
    canvas.paste(h, (pad + a.width + gap, title))
    output.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(output, format="PNG")
    receipt = {"page": page, "android": {"reference": android_ref, "file": android.name,
               "sha256": digest(android), "original_size": list(a_size)},
               "harmony": {"reference": harmony_ref, "file": harmony.name,
               "sha256": digest(harmony), "original_size": list(h_size)},
               "rendered_common_height": display_height, "output_size": list(canvas.size),
               "method": "offline fit, no crop, actual input screenshots only"}
    output.with_suffix(".json").write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return receipt

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("android", type=Path)
    p.add_argument("harmony", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("--page", required=True)
    p.add_argument("--android-ref", required=True)
    p.add_argument("--harmony-ref", required=True)
    p.add_argument("--max-height", type=int, default=1000)
    args = p.parse_args()
    if args.output.suffix.lower() != ".png":
        p.error("output must be PNG")
    print(json.dumps(make(args.android, args.harmony, args.output, args.page, args.android_ref,
                         args.harmony_ref, args.max_height), ensure_ascii=False))

if __name__ == "__main__":
    main()
