"""Every route and registered settings row gets a container result and reason."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / "app/src/main/kotlin/io/github/mangi/eta/ui"
TEST = ROOT / "app/src/test/kotlin/io/github/mangi/eta/ui/app"
DOC = (ROOT / "etax/design/43/2.md").read_text()
ROWS = re.findall(r"^\| [^|]+ \| (能用|不能用|没验过) \| [^|]+ \| `(\w+)` \|$", DOC, re.M)


class HarmonyInventoryTest(unittest.TestCase):
    def test_routes_are_listed_and_walked(self):
        routes = (UI / "navigation/AppRoute.kt").read_text().split("enum class NewProviderType")[0]
        names = re.findall(r"\bdata (?:object|class) (\w+)", routes)
        self.assertCountEqual(names, [k for _, k in ROWS if k[:1].isupper()])
        crawlers = "\n".join((TEST / f).read_text() for f in ("PageCrawlTest.kt", "HarmonyPageCrawlTest.kt"))
        self.assertEqual(set(names) - set(re.findall(r"AppRoute\.(\w+)", crawlers)), set())

    def test_every_setting_has_a_verdict_and_hidden_rows_are_marked(self):
        code = (UI / "SettingsCategory.kt").read_text()
        sections = re.findall(r"SettingsSection\((?:null|R\.string\.\w+),([^)]*)", code)
        names = [k for s in sections for k in re.findall(r"R\.string\.(\w+)", s)]
        self.assertCountEqual(names, [k for _, k in ROWS if k[:1].islower()])
        hidden = code.split("val androidOnlySettings = setOf(")[1].split(")")[0]
        self.assertCountEqual(re.findall(r"R\.string\.(\w+)", hidden),
                              [k for v, k in ROWS if k[:1].islower() and v == "不能用"])


if __name__ == "__main__":
    unittest.main()
