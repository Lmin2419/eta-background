"""Synthetic evidence test inputs; no actual download, SDK, file or guest."""
import importlib.util
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("evidence", Path(__file__).with_name("transfer-evidence.py"))
evidence = importlib.util.module_from_spec(spec)
spec.loader.exec_module(evidence)
HASH = "ab" * 32  # deliberately synthetic, not a verified file digest

def event(source, elapsed, processed, total=100, state="running", **extra):
    return {"source":source, "elapsedMs":elapsed, "index":0, "processed":processed,
        "total":total, "state":state, **extra}

class EvidenceTests(unittest.TestCase):
    def test_missing_stays_unknown_not_zero_transfer(self):
        result = evidence.aggregate(100, HASH, [])
        for name in ("reported_processed_bytes", "reported_known_total_bytes",
            "max_observed_progress_callback_gap_ms", "query_before_after_delta_bytes",
            "reported_last_query_reason", "own_file_matches_fixed_manifest", "longest_network_receive_gap_ms"):
            self.assertIsNone(result[name])
        self.assertEqual(result["actual_progress_callback_count"], 0)
        self.assertFalse(result["query_and_file_agree_on_completion"])

    def test_sparse_progress_and_query_delta_without_interpolation(self):
        result = evidence.aggregate(100, HASH, [
            event("os-progress",100,4),
            event("os-query",200,7,point="before"),
            event("os-query",600200,50,point="after"),
            event("os-progress",601000,55),
        ])
        self.assertEqual(result["actual_progress_callback_count"],2)
        self.assertEqual(result["max_observed_progress_callback_gap_ms"],600900)
        self.assertEqual(result["query_before_after_delta_bytes"],43)
        self.assertIsNone(result["longest_network_receive_gap_ms"])
        self.assertEqual(result["continuous_background_transfer"],"unknown")

    def test_expected_length_does_not_manufacture_server_total(self):
        result = evidence.aggregate(100, HASH, [
            event("os-progress",1,7,total=-1),
            event("os-query",2,8,total=-1,point="terminal"),
        ])
        self.assertIsNone(result["reported_known_total_bytes"])
        self.assertEqual(result["reported_processed_bytes"],8)
        self.assertIsNone(result["max_observed_progress_callback_gap_ms"])

    def test_completion_needs_actual_terminal_query_and_exact_file_evidence(self):
        terminal = event("os-query",100,100,state="completed",point="terminal")
        file = {"source":"own-file-verified","elapsedMs":101,"bytes":100,"sha256":HASH}
        self.assertFalse(evidence.aggregate(100,HASH,[terminal])["query_and_file_agree_on_completion"])
        self.assertFalse(evidence.aggregate(100,HASH,[file])["query_and_file_agree_on_completion"])
        self.assertFalse(evidence.aggregate(100,HASH,[terminal,{**file,"bytes":99}])["query_and_file_agree_on_completion"])
        self.assertFalse(evidence.aggregate(100,HASH,[{**terminal,"total":-1},file])["query_and_file_agree_on_completion"])
        self.assertTrue(evidence.aggregate(100,HASH,[terminal,file])["query_and_file_agree_on_completion"])
        self.assertEqual(evidence.aggregate(100,HASH,[terminal,file])["lockscreen_transfer"],"unknown")
        self.assertFalse(evidence.aggregate(100,HASH,[{**file,"elapsedMs":99},terminal])["query_and_file_agree_on_completion"])
        self.assertFalse(evidence.aggregate(100,HASH,[terminal,file,event("os-progress",102,2)])["query_and_file_agree_on_completion"])
        self.assertFalse(evidence.aggregate(100,HASH,[terminal,file,event("timer",102,100)])["query_and_file_agree_on_completion"])

    def test_invalid_records_and_regressions_never_infer_continuity_or_copy_raw_reason(self):
        result = evidence.aggregate(100,HASH,[
            event("os-progress",1,30),
            event("os-progress",2,20),
            event("os-progress",3,101),
            event("timer",4,80),
            event("os-query",5,40,state="failed",point="terminal",reason="synthetic private raw",tries=2),
            event("os-progress",4,50),
        ])
        self.assertEqual(result["actual_progress_callback_count"],2)
        self.assertEqual(result["invalid_records"],3)
        self.assertEqual(result["processed_byte_regressions"],1)
        self.assertIsNone(result["reported_last_query_reason"])
        self.assertEqual(result["reported_last_query_tries"],2)
        self.assertNotIn("synthetic private raw",str(result))
        self.assertEqual(result["continuous_background_transfer"],"unknown")

if __name__ == "__main__":
    unittest.main()
