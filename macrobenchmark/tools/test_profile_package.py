from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase
from zipfile import ZipFile

from profile_package import APP, FIXTURE, recorded_rules, verify


class ProfilePackageTest(TestCase):
    def test_only_exact_recorded_rules_are_kept_in_order(self):
        rules = [APP + "ui/MainActivity;", "HS" + APP + "ui/screens/desktop/DesktopChatScreenKt;->Chat()V",
                 APP + "agent/overlay/TaskIslandKt;"]
        source = "\n".join([rules[0], FIXTURE + "ChatFixtureActivity;", *rules])
        self.assertEqual(rules, recorded_rules(source).splitlines())
        with self.assertRaisesRegex(ValueError, "TaskIsland"):
            recorded_rules("\n".join(rules[:2]))
        with self.assertRaisesRegex(ValueError, "exact"):
            recorded_rules(source + "\n" + APP + "ui/**;")

    def test_island_reference_does_not_replace_a_missing_island_capture(self):
        rules = [APP + "ui/MainActivity;", "HS" + APP + "ui/screens/desktop/DesktopChatScreenKt;->Chat()V",
                 "H" + APP + "other/Helper;->accept(" + APP + "agent/overlay/TaskIslandKt;)V"]
        with self.assertRaisesRegex(ValueError, "TaskIsland"):
            recorded_rules("\n".join(rules))

    def test_package_and_initializer_are_independently_required(self):
        with TemporaryDirectory() as root:
            path = Path(root)
            apk, manifest, old = path / "release.apk", path / "manifest.xml", path / "old.apk"
            old.write_bytes(b"old")
            xml = """<manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application><provider android:name="androidx.startup.InitializationProvider">
                <meta-data android:name="androidx.profileinstaller.ProfileInstallerInitializer" />
                </provider></application></manifest>"""
            manifest.write_text(xml)
            with ZipFile(apk, "w") as package:
                package.writestr("assets/dexopt/baseline.prof", b"pro\x00010\x00fixture")
            with self.assertRaises(KeyError):
                verify(apk, manifest)
            with ZipFile(apk, "a") as package:
                package.writestr("assets/dexopt/baseline.profm", b"prm\x00002\x00fixture")
                package.writestr("classes.dex", bytes(201 * 1024))
            result = verify(apk, manifest, old)
            self.assertTrue(result["needsExplanation"])
            self.assertEqual(apk.stat().st_size - 3, result["deltaBytes"])
            manifest.write_text(xml.replace("ProfileInstallerInitializer", "Other"))
            with self.assertRaisesRegex(ValueError, "automatic"):
                verify(apk, manifest)
