import unittest
from unittest.mock import patch
from matrix import ANDROID_11, jobs


class DeviceMatrix(unittest.TestCase):
    def test_independent(self):
        suites = list(ANDROID_11) + ["profile", "stress", "leak39"]
        rows = jobs("codex42/all", suites)
        self.assertEqual([d["suite"] for d in rows if d["api"] == 36], suites + ["retirement", "accessibility", "ops-root", "ops-shell", "accessops", "watch"])
        self.assertEqual([d["suite"] for d in rows if d["api"] == 30], [*ANDROID_11, "vivo", "accessibility", "exam39", "ops-root", "ops-shell", "accessops"])
        self.assertEqual(len(rows), len({tuple(row.items()) for row in rows}))

    def test_api37_has_its_own_jobs(self):
        with patch("matrix.Path.is_file", return_value=False):
            probe = jobs("codex42/10", ["power"])
        with patch("matrix.Path.is_file", return_value=True):
            self.assertEqual(jobs("codex42/10", ["power"]),
                             probe + [{"api": api, "suite": "watch"} for api in (36, 37)])
        self.assertEqual([{"api": 37, "suite": s} for s in ("power", "power-boot", "power-exceptions", "power-audio", "wake-ui")], probe)
        checks = [d["suite"] for d in jobs("codex42/all", list(ANDROID_11)) if d["api"] == 37]
        self.assertEqual(checks, ["power", "power-boot", "power-exceptions", "power-audio", "wake-ui", "launch", "pages", "overlay",
                                  "accessibility", "wireless", "vivo", "root", "shell", "ops-root", "ops-shell", "accessops", "watch", "retirement"])

    def test_checkup_overlays_and_final(self):
        for name in ("codex43/1", "codex43/3"):
            self.assertEqual([{"api": api, "suite": "overlay"} for api in (36, 37)],
                             jobs(name, ["overlay"]))
        self.assertEqual({30, 36, 37}, {j["api"] for j in jobs("codex43/all", list(ANDROID_11))})

    def test_operations_and_overview(self):
        suites = ["ops-root", "ops-shell", "root", "shell"]
        self.assertEqual([{"api": api, "suite": s} for s in suites for api in (36, 37)],
                         jobs("codex43/6", suites))

    def test_manual_handoff_is_independent_of_recents(self):
        suites = ["manual-root", "manual-shell"]
        probes = jobs("codex43/6", suites)
        self.assertEqual([{"api": api, "suite": s} for s in suites for api in (36, 37)], probes)
        combined = jobs("codex43/all", list(ANDROID_11))
        for row in probes:
            self.assertEqual(1, combined.count(row))

    def test_every_stress_seed_and_memory_scene_runs_once(self):
        for branch in ("codex43/6", "codex43/all"):
            rows = jobs(branch, ["pages", "stress", "leak39"])
            checks = [r["suite"] for r in rows if r["api"] == 36]
            self.assertEqual(["pages", "stress-preview", "stress-361-362", "stress-363-364",
                              "stress-365-366", "stress-367-368", "stress-369-370", "leak39-browser",
                              "leak39-preview", "leak39-conversation", "leak39-image", "leak39-assistant"],
                             checks)
            self.assertEqual(len(rows), len({tuple(row.items()) for row in rows}))

    def test_selection(self):
        self.assertEqual([], jobs("codex42/9", []))
        self.assertEqual([{"api":36, "suite":"pages"}], jobs("codex39/all", ["pages"]))
        self.assertEqual([36, 30], [j["api"] for j in jobs("codex42/7", ["root"])])
