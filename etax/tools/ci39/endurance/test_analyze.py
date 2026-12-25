import json
from pathlib import Path
import tempfile
import unittest
import analyze


def row(round_num=1, variant="small"):
    return {"schema": 1, "fixture": variant, "round": round_num,
            **{key: round_num for key in analyze.METRICS}, "main_attached_windows": 1}


class EnduranceAggregateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / "samples.jsonl"
        self.out = Path(self.temp.name) / "out"

    def write(self, rows):
        self.path.write_text("".join(json.dumps(item) + "\n" for item in rows), encoding="utf8")

    def test_complete_variants_preserve_all_points_and_fixed_cohorts(self):
        for variant in analyze.VARIANTS:
            with self.subTest(variant=variant):
                self.write([row(i, variant) for i in range(1, 201)])
                self.assertEqual(0, analyze.main([str(self.path), "--fixture", variant, "--out", str(self.out)]))
                result = json.loads((self.out / "summary.json").read_text())
                self.assertEqual("complete_samples", result["status"])
                self.assertEqual(200, result["observed_latency"]["image_open_ms"]["samples"])
                self.assertEqual(19, result["first20_latency"]["image_open_ms"]["p95_ms"])
                self.assertEqual(199, result["last20_latency"]["image_open_ms"]["p95_ms"])
                self.assertEqual(199, result["observed_memory"]["main_pss_kib"]["net_change"])
                self.assertEqual(201, len((self.out / "samples.csv").read_text().splitlines()))

    def test_partial_keeps_all_real_rows_but_fails(self):
        self.write([row(i) for i in range(1, 43)])
        self.assertEqual(1, analyze.main([str(self.path), "--fixture", "small", "--out", str(self.out)]))
        result = json.loads((self.out / "summary.json").read_text())
        self.assertEqual(list(range(43, 201)), result["missing_rounds"])
        self.assertNotIn("last20_latency", result)
        self.assertEqual(43, len((self.out / "samples.csv").read_text().splitlines()))

    def test_missing_duplicate_wrong_fixture_and_extra_fields_fail(self):
        invalid = [[row(2)], [row(), row()], [row(1, "large")],
                   [dict(row(), path="synthetic")], [dict(row(), main_pss_kib=True)],
                   [dict(row(), main_java_used_bytes=-1)], [row(), dict(row(2), main_attached_windows=2)]]
        for rows in invalid:
            self.write(rows)
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                analyze.read_samples(self.path, "small")

    def test_duplicate_json_key_fails(self):
        self.path.write_text(json.dumps(row()).replace('"round": 1', '"round": 1, "round": 1') + "\n")
        with self.assertRaises(ValueError):
            analyze.read_samples(self.path, "small")


if __name__ == "__main__":
    unittest.main()
