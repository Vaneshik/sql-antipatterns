"""Hand-authored policy tests only; no runtime/SQL/solver claims."""
import unittest
from policy import evaluate


def observe(a, b):
    witnesses = {"Ua": [{"id": name, "eligible": True} for name in a],
                 "Ub": [{"id": name, "eligible": True} for name in b]}
    return {"current_eligible_facts": [f for f, rows in witnesses.items() if rows],
            "stored_antichain": [["Ua"], ["Ub"]], "original_facts": ["Ua", "Ub"],
            "fixed_support": ["Ua"], "evidence_map": witnesses}


class PolicyTests(unittest.TestCase):
    def assert_decisions(self, payload, expected):
        result = evaluate(payload)
        actual = {name: row["decision"] == "ADMIT_LOGICAL_REUSE"
                  for name, row in result["decisions"].items()}
        self.assertEqual(actual, dict(zip(("eager_semantic_digest", "one_fixed_support",
                                          "all_original_conjunction", "two_level_evidence"), expected)))
        self.assertTrue(result["invariant"]["applicable"])
        self.assertTrue(result["invariant"]["eagerEqualsTwoLevel"])

    def test_E0(self):
        self.assert_decisions(observe(["a1", "a2"], ["b1", "b2"]), [True, True, True, True])

    def test_E1(self):
        self.assert_decisions(observe(["a2"], ["b1", "b2"]), [True, True, True, True])

    def test_E2(self):
        self.assert_decisions(observe([], ["b1", "b2"]), [True, False, False, True])

    def test_E3(self):
        self.assert_decisions(observe([], []), [False, False, False, False])

    def test_same_event_different_survivor(self):
        # Same count of lost objects as E2; different logical fact survives.
        self.assert_decisions(observe(["a1", "a2"], []), [True, True, False, True])

    def test_no_facts_with_ineligible_objects(self):
        payload = observe([], [])
        payload["evidence_map"]["Ua"] = [{"id": "a1", "eligible": False}]
        self.assert_decisions(payload, [False, False, False, False])

    def test_inconsistent_observation_is_not_invariant_evidence(self):
        payload = observe([], [])
        payload["current_eligible_facts"] = ["Ua"]
        with self.assertRaisesRegex(ValueError, "do not equal"):
            evaluate(payload)

    def test_every_consistent_finite_witness_combination(self):
        for mask in range(16):
            a = [name for i, name in enumerate(["a1", "a2"]) if mask & (1 << i)]
            b = [name for i, name in enumerate(["b1", "b2"], 2) if mask & (1 << i)]
            result = evaluate(observe(a, b))
            self.assertTrue(result["invariant"]["eagerEqualsTwoLevel"])


if __name__ == "__main__":
    unittest.main()
