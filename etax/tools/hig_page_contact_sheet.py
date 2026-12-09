#!/usr/bin/env python3
"""Make a labelled contact sheet from the actual Robolectric captures for review."""
from pathlib import Path
from math import ceil
from PIL import Image, ImageDraw
import sys

def main(root: Path) -> None:
    shots = sorted(root.glob("page-*.png"))
    extras = sorted({p for pattern in ("hub-*-light.png", "character-*-zh.png", "desktop-chat*.png", "browser-*.png") for p in root.glob(pattern)})
    shots.extend(extras)
    # Full-page fixtures for editors and detail panels live in the component gallery.
    details = root.parent / "eta-stage3"
    for pattern in ("character-*-zh*.png", "providers-*-zh*.png", "catalog-*-zh*.png", "subagent-*-zh*.png", "desktop-*-light.png",
                    "terminal-*-light.png", "linux-*-light.png", "schedule-*-light.png", "desk-*-light.png"):
        shots.extend(sorted(details.glob(pattern)))
    required = {"page-Settings", "page-AppearanceSettings", "page-ModelProviderNew", "page-McpServerDetail",
                "page-Browser", "page-CharacterEditor", "page-ImageGenGallery", "desk-team-light", "desk-context-light"}
    missing = required - {shot.stem for shot in shots}
    if missing:
        raise SystemExit("Missing required page captures: " + ", ".join(sorted(missing)))
    cell_w, cell_h, cols = 250, 555, 4
    sheet = Image.new("RGB", (cols * cell_w, ceil(len(shots) / cols) * cell_h), "#f2f2f7")
    draw = ImageDraw.Draw(sheet)
    for i, path in enumerate(shots):
        x, y = i % cols * cell_w, i // cols * cell_h
        with Image.open(path) as frame:
            frame.thumbnail((cell_w - 12, cell_h - 30), Image.Resampling.LANCZOS)
            sheet.paste(frame.convert("RGB"), (x + (cell_w - frame.width) // 2, y + 22))
        draw.text((x + 6, y + 5), path.stem.removeprefix("page-"), fill="#151516")
    sheet.save(root / "all-pages.png", optimize=True)
    print(f"{len(shots)} captures indexed in all-pages.png")

if __name__ == "__main__":
    main(Path(sys.argv[1]))
