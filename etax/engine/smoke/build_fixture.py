"""Build the isolated, Java-only smoke APK with the same SDK as the engine."""
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def build(output):
    sdk = Path(os.environ["ANDROID_HOME"])
    android = sdk / "platforms/android-37.0/android.jar"
    tools = sdk / "build-tools/35.0.0"
    src = Path(__file__).resolve().parent / "fixture"
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        apk = work / "fixture.apk"

        def run(*args):
            subprocess.run(list(map(str, args)), cwd=work, check=True)

        run("javac", "--release", "8", "-cp", android, "-d", work, *sorted(src.glob("*.java")))
        run("java", "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8", "--min-api", "30",
            "--lib", android, "--output", work, *sorted(work.rglob("*.class")))
        def sdk_tool(name):
            return shutil.which(name, path=str(tools)) or str(tools / name)

        run(sdk_tool("aapt"), "package", "-f", "-M", src / "AndroidManifest.xml", "-I", android, "-F", apk)
        with zipfile.ZipFile(apk, "a", compression=zipfile.ZIP_DEFLATED) as archive:
            archive.write(work / "classes.dex", "classes.dex")
        run(sdk_tool("zipalign"), "-f", "4", apk, work / "aligned.apk")
        # Disposable fixture key, unrelated to the application signing identity.
        run("keytool", "-genkeypair", "-keystore", "fixture.p12", "-storepass", "android",
            "-alias", "fixture", "-keyalg", "RSA", "-validity", "2", "-dname", "CN=Fixture")
        run("java", "-jar", tools / "lib/apksigner.jar", "sign", "--ks", "fixture.p12",
            "--ks-pass", "pass:android", "--out", output, work / "aligned.apk")


if __name__ == "__main__":
    build(Path(sys.argv[1]).resolve())
