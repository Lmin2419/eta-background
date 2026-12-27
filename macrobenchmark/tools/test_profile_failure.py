from pathlib import Path
import re
import sys
from tempfile import TemporaryDirectory
from unittest import TestCase

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "etax/engine/smoke"))
from profile_failure import describe


class ProfileFailureTest(TestCase):
    def test_navigation_failures_identify_the_step_without_copying_screen_text(self):
        source = (ROOT / "macrobenchmark/src/main/kotlin/io/github/mangi/eta/measure/ChatBenchmark.kt").read_text()
        stages = set(re.findall(r'"([A-Z][A-Z_]+)"', source))
        self.assertTrue({"ISLAND_MISSING", "ISLAND_LABEL_MISSING", "DESKTOP_STILL_VISIBLE"} <= stages)
        with TemporaryDirectory() as workspace:
            report = Path(workspace) / "TEST-profile.xml"
            for stage in sorted(stages):
                with self.subTest(stage=stage):
                    report.write_text(
                        '<testsuite><testcase><failure type="java.lang.IllegalStateException">'
                        f'{stage} Screen content to discard (ChatBenchmark.kt:161)'
                        '</failure></testcase></testsuite>'
                    )
                    self.assertEqual(
                        [f"java.lang.IllegalStateException ChatBenchmark.kt:161 {stage}"],
                        list(describe(report.parent)),
                    )
