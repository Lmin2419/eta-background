"""Stage the OpenHarmony device category only in the disposable emulator project.

Oniro's project-structure guide specifies "default" for OpenHarmony and
"phone" for HarmonyOS. Keep the user's HarmonyOS source manifest untouched.
No SDK capability file or other app manifest field is changed.
"""
from copy import deepcopy
import json
import os
from pathlib import Path

REFERENCE = "https://docs.oniroproject.org/application-development/create-your-first-app/project-structure/"

def emulator_manifest(source):
    if source["module"]["deviceTypes"] != ["phone", "tablet"]:
        raise ValueError("unexpected source manifest deviceTypes; review explicit emulator mapping")
    result = deepcopy(source)
    result["module"]["deviceTypes"] = ["default"]
    restored = deepcopy(result)
    restored["module"]["deviceTypes"] = ["phone", "tablet"]
    if restored != source:
        raise ValueError("emulator staging changed more than deviceTypes")
    return result

def main():
    root = Path(os.environ["PANG_CI_ROOT"]).resolve()
    source = Path(__file__).resolve().parents[2] / "entry/src/main/module.json5"
    target = root / "project/entry/src/main/module.json5"
    if not target.resolve().is_relative_to(root / "project") or target.resolve() == source.resolve():
        raise ValueError("not a disposable emulator manifest")
    before = source.read_bytes()
    if target.read_bytes() != before:
        raise ValueError("temporary source does not match tracked manifest")
    definitions = root / "sdk/linux/26.0.0/ets/api/device-define"
    available = sorted(p.name for p in definitions.glob("*.json") if p.is_file())
    public = json.loads((definitions / "default.json").read_text())
    caps = public["SysCaps"]
    if not isinstance(caps, list) or not caps or not all(isinstance(x, str) and x for x in caps):
        raise ValueError("the actual public SDK default capability set is unavailable")
    document = json.loads(before)
    staged = emulator_manifest(document)
    target.write_text(json.dumps(staged, ensure_ascii=False, indent=2) + "\n")
    if json.loads(target.read_text()) != staged or source.read_bytes() != before:
        raise ValueError("manifest staging verification failed")
    print("Official device type reference:", REFERENCE)
    print("Actual public SDK device definitions:", ", ".join(available))
    print(f"Public default.json has {len(caps)} capabilities; SDK untouched.")
    print("Emulator manifest deviceTypes=['default']; original HarmonyOS phone/tablet, all other fields and permissions unchanged.")

if __name__ == "__main__":
    main()
