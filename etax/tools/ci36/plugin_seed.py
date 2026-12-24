"""Share only the two foojay modules consumed by this run, never the Gradle user home."""
import hashlib
import os
from pathlib import Path
import shutil
import sys
import subprocess
import xml.etree.ElementTree as ET


def stage(home, dest):
    cache = home / "caches/modules-2/files-2.1"
    metadata = ET.parse("gradle/verification-metadata.xml")
    found = 0
    for component in metadata.iterfind(".//{*}component"):
        group, name, version = (component.attrib[k] for k in ("group", "name", "version"))
        if group not in ("org.gradle.toolchains", "org.gradle.toolchains.foojay-resolver-convention"):
            continue
        target = dest / group.replace(".", "/") / name / version
        for artifact in component:
            file = artifact.attrib["name"]
            if Path(file).name != file or not file.endswith((".pom", ".module", ".jar")):
                raise ValueError("Unexpected plugin artifact")
            acceptable = {sha.attrib["value"] for sha in artifact.findall("{*}sha256")}
            for path in (cache / group / name / version).glob("*/" + file):
                if hashlib.sha256(path.read_bytes()).hexdigest() in acceptable:
                    target.mkdir(exist_ok=True, parents=True)
                    shutil.copyfile(path, target / file)
                    found += 1
                    break
            else:
                relative = (target / file).relative_to(dest).as_posix()
                blob = subprocess.check_output([
                    "curl", "-fsSL", "--connect-timeout", "15", "--max-time", "60",
                    "https://plugins.gradle.org/m2/" + relative,
                ])
                if hashlib.sha256(blob).hexdigest() not in acceptable:
                    raise ValueError("Unexpected plugin checksum")
                target.mkdir(exist_ok=True, parents=True)
                (target / file).write_bytes(blob)
                found += 1
    print("Staged verified plugin files:", found)


if __name__ == "__main__":
    stage(Path(os.getenv("GRADLE_USER_HOME", Path.home() / ".gradle")), Path(sys.argv[1]))
