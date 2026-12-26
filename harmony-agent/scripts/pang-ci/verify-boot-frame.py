"""Reject blank disposable Oniro guest boot images; no app or device access."""
import json
import sys
from PIL import Image

def boot_frame(path):
    with Image.open(path) as source:
        if source.size != (360, 720):
            return {"dimensions_valid": False, "non_dark": False, "non_uniform": False}
        values = source.convert("L").histogram()
    total = 360 * 720
    bins = [sum(values[i:i + 16]) for i in range(0, 256, 16)]
    return {"dimensions_valid": True,
            "non_dark": sum(values[16:]) >= total // 50,
            "non_uniform": max(bins) <= total * 995 // 1000}

if __name__ == "__main__":
    try:
        result = boot_frame(sys.argv[1])
    except (OSError, ValueError):
        result = {"dimensions_valid": False, "non_dark": False, "non_uniform": False}
    print(json.dumps(result, separators=(",", ":")))
    sys.exit(0 if all(result.values()) else 1)
