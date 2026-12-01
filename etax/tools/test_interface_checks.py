"""Small reproducible acceptance cases for the localization and screenshot reports."""
import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageDraw

from check_translations import VARIANTS, arguments, check
from compare_screenshots import main as compare


class InterfaceChecksTest(unittest.TestCase):
    def test_missing_translation_type_and_repeated_argument(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            res = root / "app/src/main/res"
            xml = '<resources><string name="progress">%1$d (%2$s, %2$s) %%</string></resources>'
            for variant in VARIANTS:
                folder = res / variant
                folder.mkdir(parents=True)
                (folder / "one.xml").write_text(xml, encoding="utf8")
            self.assertEqual([], check(root, None))
            file = res / VARIANTS[-1] / "one.xml"
            file.write_text(xml.replace("progress", "other"), encoding="utf8")
            self.assertTrue(any("missing progress" in e for e in check(root, None)))
            file.write_text(xml.replace("%1$d", "%1$s").replace(", %2$s", ""), encoding="utf8")
            self.assertTrue(any("progress:" in e for e in check(root, None)))
            self.assertEqual(arguments("%s %<s %n %%"), arguments("%1$s %1$s"))

    def test_changed_button_has_three_panels_and_missing_baseline_is_reported(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            for name, color in (("old", "blue"), ("new", "red")):
                folder = root / name
                folder.mkdir()
                im = Image.new("RGB", (200, 300), "white")
                ImageDraw.Draw(im).rectangle((30, 80, 140, 120), fill=color)
                im.save(folder / "setting.png")
            out = root / "report"
            args = ["--current", str(root/"new"), "--out", str(out)]
            self.assertEqual(0, compare(args))
            self.assertIn("No baseline", (out/"index.html").read_text(encoding="utf8"))
            self.assertEqual(0, compare(args + ["--baseline", str(root/"old")]))
            self.assertIn("setting.png", (out/"index.html").read_text(encoding="utf8"))
            with Image.open(next(out.glob("*.png"))) as image:
                self.assertEqual((612, 300), image.size)
                self.assertEqual((255, 0, 255), image.getpixel((412+65, 90)))


if __name__ == "__main__":
    unittest.main()
