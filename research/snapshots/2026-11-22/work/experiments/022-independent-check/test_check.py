"""Synthetic checker tests only; no solver or SQL execution."""
import unittest
import json
import subprocess
import sys
import tempfile
from copy import deepcopy
from pathlib import Path
from check import check


class CheckerTests(unittest.TestCase):
    def setUp(self):
        self.manifest = {"cases": [{"case_id": "S1", "facts": ["Ua", "Ub"],
                                  "obligations": ["0", "1"],
                                  "expected_minimal_supports": [["Ua"], ["Ub"]]}]}
        self.rows = [{"facts": s, "nonvacuity": "SAT",
                      "obligations": {"0": "UNSAT" if s else "SAT", "1": "UNSAT"}}
                     for s in [[], ["Ua"], ["Ub"], ["Ua", "Ub"]]]

    def run_check(self, rows=None, manifest=None):
        return check(manifest or self.manifest, {"cases": {"S1": rows or self.rows}})

    def test_two_alternatives_and_label_independence(self):
        result = self.run_check()
        changed = deepcopy(self.manifest)
        changed["cases"][0]["expected_minimal_supports"] = [["Ua", "Ub"]]
        other = self.run_check(manifest=changed)
        self.assertEqual(result["results"], other["results"])
        self.assertEqual(other["expected_checks"][0]["outcome"], "MISMATCH")

    def test_unknown_proper_subset_blocks_certified_minimality(self):
        self.rows[0]["obligations"]["0"] = "UNKNOWN"
        result = self.run_check()["results"][0]
        self.assertEqual(result["certified_inclusion_minimal_supports"], [])
        self.assertEqual(len(result["minimality_uncertain"]), 2)

    def test_nonvacuity_and_all_obligations(self):
        self.rows[1]["nonvacuity"] = "UNSAT"
        self.rows[2]["obligations"]["1"] = "TIMEOUT"
        result = self.run_check()["results"][0]
        self.assertEqual(result["certified_inclusion_minimal_supports"], [])
        self.assertEqual(result["subsets"][1]["verdict"], "invalid_nonvacuity")

    def test_driver_cannot_imply_nonvacuity(self):
        driver = {"nonvacuity": {"status": "SAT"}, "subsets": [
            {"id": "s" + str(i), "selected": r["facts"], "generationStatus": "success",
             "obligationCount": 2,
             "obligations": [{"index": int(k), "status": v}
                             for k, v in r["obligations"].items()]}
            for i, r in enumerate(self.rows)]}
        result = check(self.manifest, {"cases": {"S1": driver}})
        self.assertFalse(result["all_complete"])
        self.assertEqual(result["results"][0]["sufficient_frontier"], [])

    def test_missing_obligation_is_rejected(self):
        del self.rows[0]["obligations"]["1"]
        with self.assertRaises(ValueError):
            self.run_check()

    def test_s0_singleton(self):
        manifest = {"cases": [{"case_id": "S0", "facts": ["Uk"],
                               "obligations": ["0"],
                               "expected_minimal_supports": [["Uk"]]}]}
        rows = [{"facts": [], "nonvacuity": "SAT", "obligations": {"0": "SAT"}},
                {"facts": ["Uk"], "nonvacuity": "SAT", "obligations": {"0": "UNSAT"}}]
        result = check(manifest, {"cases": {"S0": rows}})
        self.assertEqual(result["results"][0]["certified_inclusion_minimal_supports"], [["Uk"]])
        self.assertEqual(result["expected_checks"][0]["outcome"], "MATCH")

    def test_monotonicity_contradiction_and_cli_exit(self):
        self.rows[-1]["obligations"]["0"] = "SAT"
        self.assertFalse(self.run_check()["valid"])
        with tempfile.TemporaryDirectory() as directory:
            folder = Path(directory)
            (folder / "manifest.json").write_text(json.dumps(self.manifest))
            (folder / "capture.json").write_text(json.dumps({"cases": {"S1": self.rows}}))
            proc = subprocess.run([sys.executable, str(Path(__file__).with_name("check.py")),
                                   str(folder / "manifest.json"), str(folder / "capture.json")],
                                  capture_output=True, text=True)
            self.assertEqual(proc.returncode, 1)
            self.assertFalse(json.loads(proc.stdout)["valid"])


if __name__ == "__main__":
    unittest.main()
