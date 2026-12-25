"""Verify the actual cached UTP worker bytes against the existing project pins."""
import hashlib
import os
from pathlib import Path
import xml.etree.ElementTree as ET

GROUP = "com.android.tools.utp"
MODULE = "gradle-work-action"


def verify(metadata: Path, modules: Path) -> None:
    root = ET.parse(metadata).getroot()
    components = [c for c in root.iterfind(".//{*}component")
                  if c.get("group") == GROUP and c.get("name") == MODULE]
    if len(components) != 1:
        raise ValueError("Expected one existing pinned UTP worker version")
    component = components[0]
    version = component.attrib["version"]
    for suffix in ("jar", "pom"):
        filename = f"{MODULE}-{version}.{suffix}"
        entry = next((a for a in component.findall("{*}artifact") if a.get("name") == filename), None)
        if entry is None:
            raise ValueError(f"Missing existing verification entry: {filename}")
        pins = {sha.attrib["value"] for sha in entry.findall("{*}sha256")}
        if not pins:
            raise ValueError(f"No existing SHA256 pin: {filename}")
        candidates = list((modules / GROUP / MODULE / version).glob("*/" + filename))
        if not candidates or not any(
            hashlib.sha256(path.read_bytes()).hexdigest() in pins for path in candidates
        ):
            raise ValueError(f"Missing or unverified cached UTP artifact: {filename}")
        print(f"Verified cached UTP artifact: {filename}")


if __name__ == "__main__":
    home = Path(os.getenv("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
    verify(Path("gradle/verification-metadata.xml"), home / "caches/modules-2/files-2.1")
