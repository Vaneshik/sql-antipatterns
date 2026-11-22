#!/usr/bin/env python3
"""Independent finite support classification. Never calls a solver or database."""
import argparse
import itertools
import json
from pathlib import Path


STATUSES = {"SAT", "UNSAT", "UNKNOWN", "TIMEOUT", "ERROR", "UNSUPPORTED"}


def powerset(facts):
    return [frozenset(s) for n in range(len(facts) + 1)
            for s in itertools.combinations(facts, n)]


def status(value):
    if isinstance(value, dict):
        value = value.get("status")
    if not isinstance(value, str) or value.upper() not in STATUSES:
        raise ValueError(f"Invalid solver status: {value!r}")
    return value.upper()


def classify_case(case, rows):
    facts = case["facts"]
    obligations = case["obligations"]
    if not facts or len(facts) > 4 or len(set(facts)) != len(facts):
        raise ValueError("Expected 1..4 unique fact IDs")
    if not obligations or len(set(obligations)) != len(obligations):
        raise ValueError("Nonempty unique explicit obligation IDs required")
    universe = set(facts)
    expected_subsets = powerset(facts)
    indexed = {}
    for row in rows:
        raw = row["facts"]
        subset = frozenset(raw)
        if len(raw) != len(subset) or not subset <= universe:
            raise ValueError("Duplicate or undeclared fact in captured subset")
        if subset in indexed:
            raise ValueError("Duplicate captured subset")
        got = row["obligations"]
        if set(got) != set(obligations):
            raise ValueError("Captured obligation IDs differ from manifest")
        nv = status(row["nonvacuity"])
        os = {key: status(got[key]) for key in obligations}
        if nv == "SAT" and all(s == "UNSAT" for s in os.values()):
            verdict = "sufficient"
        elif nv == "SAT" and any(s == "SAT" for s in os.values()):
            verdict = "insufficient"
        elif nv == "UNSAT":
            verdict = "invalid_nonvacuity"
        else:
            verdict = "unresolved"
        indexed[subset] = {"facts": sorted(subset), "nonvacuity": nv,
                           "obligations": os, "verdict": verdict}
    for subset in expected_subsets:
        indexed.setdefault(subset, {"facts": sorted(subset), "verdict": "missing"})
    sufficient = [s for s in expected_subsets if indexed[s]["verdict"] == "sufficient"]
    frontier = [s for s in sufficient if not any(t < s for t in sufficient)]
    certified, uncertain = [], []
    for subset in frontier:
        proper = [t for t in expected_subsets if t < subset]
        blockers = [indexed[t] for t in proper
                    if indexed[t]["verdict"] != "insufficient"]
        if blockers:
            uncertain.append({"facts": sorted(subset), "blockers": blockers})
        else:
            certified.append(sorted(subset))
    complete = all(indexed[s]["verdict"] in {"sufficient", "insufficient"}
                   for s in expected_subsets)
    # Sound implication check only: conjoining more assumptions preserves
    # UNSAT, provided that the stronger background remains nonvacuously SAT.
    contradictions = [{"smaller": sorted(s), "larger": sorted(t)}
                      for s in sufficient for t in expected_subsets
                      if s < t and indexed[t]["verdict"] == "insufficient"]
    return {"case_id": case["case_id"], "facts": facts,
            "obligations": obligations,
            "subsets": [indexed[s] for s in expected_subsets],
            "sufficient_frontier": [sorted(s) for s in frontier],
            "certified_inclusion_minimal_supports": certified,
            "minimality_uncertain": uncertain,
            "declared_universe_complete": complete,
            "monotonicity_contradictions": contradictions}


def check(manifest, capture):
    cases = manifest["cases"]
    ids = [c["case_id"] for c in cases]
    if len(ids) != len(set(ids)) or not ids:
        raise ValueError("Manifest case IDs must be unique and nonempty")
    if set(capture["cases"]) - set(ids):
        raise ValueError("Captured case absent from manifest")
    normalized = {}
    for case_id, value in capture["cases"].items():
        if isinstance(value, list):
            normalized[case_id] = value
            continue
        # Adapter for 022-support-lab summaries. No inference of nonvacuity
        # from successful collision proofs or a full-profile-only SAT result.
        rows = []
        for row in value["subsets"]:
            obs = row.get("obligations", [])
            mapped = {str(o["index"]): o["status"] for o in obs}
            if len(mapped) != len(obs) or row.get("obligationCount", len(obs)) != len(obs):
                raise ValueError("Driver obligation count/index mismatch")
            generation = row.get("generationStatus", "success")
            if generation != "success":
                case = next(c for c in cases if c["case_id"] == case_id)
                mapped = {key: generation for key in case["obligations"]}
            nv = row.get("nonvacuity")
            if nv is None:
                nv = value.get("nonvacuity", {}).get("bySubset", {}).get(row["id"])
            rows.append({"facts": row["selected"],
                         "nonvacuity": nv if nv is not None else "UNKNOWN",
                         "obligations": mapped})
        normalized[case_id] = rows
    results = [classify_case(c, normalized.get(c["case_id"], [])) for c in cases]
    # Expected labels are deliberately read ONLY after all computation above.
    checks = []
    for c, result in zip(cases, results):
        if "expected_minimal_supports" not in c:
            continue
        raw = c["expected_minimal_supports"]
        if any(len(s) != len(set(s)) or not set(s) <= set(c["facts"]) for s in raw):
            raise ValueError("Invalid expected support")
        expected = {frozenset(s) for s in raw}
        actual = {frozenset(s) for s in result["certified_inclusion_minimal_supports"]}
        checks.append({"case_id": c["case_id"], "expected": [sorted(s) for s in expected],
                       "outcome": ("MATCH" if expected == actual else "MISMATCH")
                       if result["declared_universe_complete"] else "UNRESOLVED"})
    return {"schema_version": 1, "scope": "captured statuses only; no SMT/SQL replay",
            "results": results, "expected_checks": checks,
            "valid": not any(r["monotonicity_contradictions"] for r in results),
            "all_complete": all(r["declared_universe_complete"] for r in results)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("capture", type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    result = check(json.loads(args.manifest.read_text()), json.loads(args.capture.read_text()))
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.write_text(rendered)
    else:
        print(rendered, end="")
    # Unresolved is a distinct result and never converted into success.
    if not result["valid"] or any(c["outcome"] == "MISMATCH" for c in result["expected_checks"]):
        raise SystemExit(1)
    if not result["all_complete"]:
        raise SystemExit(2)


if __name__ == "__main__":
    main()
