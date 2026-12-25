import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase

from profile_summary import read_mode


class ProfileMetrics(TestCase):
    def read_report(self, frames=5, memory=5, p90=15):
        timing = {"timeToInitialDisplayMs": {"runs": [500] * 5}}
        drawing = {"frameDurationCpuMs": {"runs": [[10, 15]] * frames, "P50": 10, "P90": p90}}
        usage = {"memoryRssAnonMaxKb": {"runs": [110, 112, 99, 128, 120][:memory]}}
        report = {"benchmarks": [
            {"name": "coldStartup", "metrics": timing},
            {"name": "openLongConversation", "metrics": timing, "sampledMetrics": drawing},
            {"name": "scrollLongConversation", "metrics": usage, "sampledMetrics": drawing},
        ]}
        with TemporaryDirectory() as path:
            (Path(path) / "benchmarkData.json").write_text(json.dumps(report))
            return read_mode(Path(path))

    def test_p90_and_median_peak_memory(self):
        result = self.read_report()
        self.assertEqual(result["scrollLongConversation.frameDurationCpuMs.P90"], 15)
        self.assertEqual(result["scrollLongConversation.memoryRssAnonMaxKb"], 112)

    def test_reject_bad_percentile_and_missing_iterations(self):
        for options in ({"frames": 4}, {"memory": 4}, {"p90": 9}):
            with self.subTest(options=options), self.assertRaises(ValueError):
                self.read_report(**options)
