import json
from pathlib import Path
import tempfile
import unittest

import analyze


def sample(scene="browser", round_num=0, value=100, weak=0):
    return {"schema": 1, "scene": scene, "round": round_num, "gc_requested": True,
            "java_used_bytes": value, "native_alloc_bytes": value, "pss_kib": value,
            "attached_windows": 1, "retired_activity_alive": weak, "retired_view_alive": weak}


class AggregateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "samples.jsonl"

    def write(self, rows):
        self.source.write_text("\n".join(json.dumps(row) for row in rows) + "\n", encoding="utf8")
        return analyze.read_samples(self.source)

    def test_complete_tail_directions_and_null_weak_evidence(self):
        rows = []
        for scene, values, weak in (("browser", [1, 5, 9, 12, 12, 12, 12], 0),
                                    ("preview", [1, 2, 3, 4, 5, 6, 7], 2),
                                    ("conversation", [1, 2, 3, 9, 8, 10, 7], None)):
            rows.extend(sample(scene, r, value, weak) for r, value in zip(analyze.ROUNDS, values))
        groups = self.write(rows)
        report = analyze.summarize(groups)["scenes"]
        self.assertEqual("flat", report["browser"]["tail30"]["java_used_bytes"]["direction"])
        self.assertEqual(3, report["preview"]["tail30"]["java_used_bytes"]["net_change"])
        self.assertEqual("mixed", report["conversation"]["tail30"]["java_used_bytes"]["direction"])
        self.assertIsNone(report["conversation"]["tail30"]["retired_view_alive"])
        self.assertEqual("unmeasured", report["overlay"]["status"])

    def test_partial_does_not_get_tail_or_success(self):
        self.write([sample(round_num=r) for r in (0, 10, 30, 60)])
        dest = self.root / "out"
        self.assertEqual(1, analyze.main([str(self.source), "--out", str(dest), "--require", "browser"]))
        report = json.loads((dest / "summary.json").read_text())["scenes"]["browser"]
        self.assertEqual([20, 40, 50], report["missing_rounds"])
        self.assertNotIn("tail30", report)
        self.assertNotIn("polyline", (dest / "curve.svg").read_text())

    def test_duplicate_unknown_fields_invalid_number_are_rejected(self):
        invalid = [[sample(), sample()], [dict(sample(), private="fixture-secret")],
                   [dict(sample(), native_alloc_bytes=-1)], [dict(sample(), pss_kib=True)],
                   [dict(sample(), gc_requested=False)], [dict(sample(), scene="unknown")]]
        for rows in invalid:
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                self.write(rows)

    def test_duplicate_json_key_is_rejected(self):
        row = json.dumps(sample()).replace('"round": 0', '"round": 0, "round": 10')
        self.source.write_text(row + "\n")
        with self.assertRaises(ValueError):
            analyze.read_samples(self.source)

    def test_outputs_use_only_allowed_data_and_have_all_points(self):
        groups = self.write([sample(round_num=r, value=100+r) for r in analyze.ROUNDS])
        dest = self.root / "out"
        report = analyze.summarize(groups)
        analyze.write_outputs(groups, report, dest)
        self.assertEqual(8, len((dest / "samples.csv").read_text().splitlines()))
        self.assertIn("polyline", (dest / "curve.svg").read_text())
        self.assertEqual(0, analyze.main([str(self.source), "--out", str(dest), "--require", "browser"]))

    def test_image_and_assistant_component_curves_do_not_claim_retired_windows(self):
        rows = [sample(scene, r, 100 + r, None)
                for scene in ("image", "assistant") for r in analyze.ROUNDS]
        groups = self.write(rows)
        report = analyze.summarize(groups)["scenes"]
        for scene in ("image", "assistant"):
            self.assertEqual("complete_samples", report[scene]["status"])
            self.assertIsNone(report[scene]["tail30"]["retired_activity_alive"])
            self.assertIsNone(report[scene]["tail30"]["retired_view_alive"])
        self.assertEqual("unmeasured", report["overlay"]["status"])
        self.assertEqual(0, analyze.main([str(self.source), "--out", str(self.root / "out"),
                                         "--require", "image", "assistant"]))

    def test_missing_required_scene_fails_even_if_present_scene_complete(self):
        self.write([sample(round_num=r) for r in analyze.ROUNDS])
        self.assertEqual(1, analyze.main([str(self.source), "--out", str(self.root / "out"), "--require", "browser", "preview"]))


if __name__ == "__main__":
    unittest.main()
