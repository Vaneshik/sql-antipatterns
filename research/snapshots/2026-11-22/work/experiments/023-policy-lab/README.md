# Finite policy evaluator

`policy.py` is a pure postprocessing helper. It accepts JSON observations and returns four logical-reuse policy decisions with attempted supports, missing facts and actual eligible witness IDs. It does not acquire metadata, establish eligibility, validate a token, run SQL or SMT, reproduce a Calcite path, or measure costs.

Input interface agreed with main023 owner:

```json
{
  "current_eligible_facts": ["Ua", "Ub"],
  "stored_antichain": [["Ua"], ["Ub"]],
  "original_facts": ["Ua", "Ub"],
  "fixed_support": ["Ua"],
  "evidence_map": {
    "Ua": [{"id": "a1", "eligible": true}, {"id": "a2", "eligible": true}],
    "Ub": [{"id": "b1", "eligible": true}, {"id": "b2", "eligible": true}]
  }
}
```

Main owner maps022 `U_a`/`U_b` to023 `Ua`/`Ub` explicitly. IDs describe semantic facts; evidence IDs describe observed physical objects. Eligibility booleans are trusted inputs requiring separate actual catalog gate evidence. Every physical object ID must map to exactly one fact in this finite protocol. Current eligible facts must equal exactly the facts with a nonempty eligible evidence set; malformed/inconsistent observations raise an error rather than produce admission.

Policy names describe predicates, not implementations or read counts:

- `eager_semantic_digest`: any stored semantic support contained in current facts.
- `one_fixed_support`: frozen selected support contained in current facts.
- `all_original_conjunction`: all original facts present.
- `two_level_evidence`: some stored support whose facts are current and each have an eligible physical witness.

Support iteration is deterministic by cardinality then fact ID. All alternatives are reported; this is explanatory postprocessing and its iteration count is not an operational query count. For identical eligible current facts and witness-derived facts, eager semantic digest and two-level decisions are mathematically identical. The invariant is asserted; this expected equality is a utility disconfirmation, not an inferred performance advantage. Only the actual runner can compare SQL reads, token checks and elapsed cost. `operationalExecutionAuthorized` is always false.

Run CLI: `python3 -B policy.py input.json --out new-output.json`. Output must not exist. Run hand-authored tests: `python3 -B -m unittest discover -s experiments/023-policy-lab -p test_policy.py -v` from `work/`.

Eight pure tests cover E0–E3, same evidence-loss count with a different surviving fact, ineligible evidence/no facts, malformed input rejection, and all16 combinations of four witness objects. Epoch names appear only in tests, never decision logic. Actual023 observations have not been executed by this helper author.
