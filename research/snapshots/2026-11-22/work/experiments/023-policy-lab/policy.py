#!/usr/bin/env python3
"""Pure, finite policy comparison. Inputs are trusted observations, not catalog validation."""
import argparse
import json
from pathlib import Path


def evaluate(observation):
    current = set(observation["current_eligible_facts"])
    supports = [tuple(sorted(set(s))) for s in observation["stored_antichain"]]
    if not supports or any(not support for support in supports):
        raise ValueError("Require nonempty support family and nonempty supports")
    if len(set(supports)) != len(supports):
        raise ValueError("Duplicate semantic supports")
    universe = set(observation["original_facts"])
    fixed = tuple(sorted(set(observation["fixed_support"])))
    if fixed not in supports:
        raise ValueError("Fixed support must be explicitly stored")
    if current - universe or any(set(s) - universe for s in supports):
        raise ValueError("Facts outside declared original universe")
    if any(set(left) < set(right) for left in supports for right in supports):
        raise ValueError("Stored supports are not an antichain")
    evidence = observation["evidence_map"]
    if set(evidence) - universe:
        raise ValueError("Evidence for undeclared fact")
    eligible = {}
    all_ids = set()
    for fact in sorted(universe):
        rows = evidence.get(fact, [])
        ids = []
        for row in rows:
            if not isinstance(row["id"], str) or not row["id"]:
                raise ValueError("Evidence IDs must be nonempty strings")
            if row["id"] in all_ids:
                raise ValueError("Each physical evidence ID must have one explicit fact mapping")
            all_ids.add(row["id"])
            if type(row["eligible"]) is not bool:
                raise ValueError("Evidence eligibility must be a Boolean")
            if row["eligible"]:
                ids.append(row["id"])
        eligible[fact] = sorted(ids)
    evidence_facts = {fact for fact, ids in eligible.items() if ids}
    consistent = current == evidence_facts
    if not consistent:
        raise ValueError("Current eligible facts do not equal eligible evidence-derived facts")
    decisions = {}

    def decision(name, candidates, require_evidence=False):
        attempts = []
        selected = None
        for support in candidates:
            missing = sorted(set(support) - current)
            missing_witness = sorted(fact for fact in support if not eligible[fact])
            admitted = not missing and (not require_evidence or not missing_witness)
            attempts.append({"support": list(support), "missingFacts": missing,
                             "missingEvidence": missing_witness,
                             "witnesses": {fact: eligible[fact] for fact in support},
                             "admitted": admitted})
            if admitted and selected is None:
                selected = list(support)
        decisions[name] = {"decision": "ADMIT_LOGICAL_REUSE" if selected is not None else "REQUIRE_FALLBACK",
                           "selectedSupport": selected, "attempts": attempts,
                           "operationalExecutionAuthorized": False}

    ordered = sorted(supports, key=lambda s: (len(s), s))
    decision("eager_semantic_digest", ordered)
    decision("one_fixed_support", [fixed])
    decision("all_original_conjunction", [tuple(sorted(universe))])
    decision("two_level_evidence", ordered, True)
    invariant = (decisions["eager_semantic_digest"]["decision"] ==
                 decisions["two_level_evidence"]["decision"]) if consistent else None
    if consistent and not invariant:
        raise AssertionError("Equivalent current facts/evidence must give same policy decision")
    return {"decisions": decisions,
            "inputConsistency": {"factsEqualEligibleEvidence": consistent,
                                 "factsWithoutWitness": sorted(current - evidence_facts),
                                 "witnessesWithoutCurrentFact": sorted(evidence_facts - current)},
            "invariant": {"applicable": consistent, "eagerEqualsTwoLevel": invariant},
            "scope": "Pure logical policy decisions; not SQL/solver/catalog/token validation or measured cost"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    result = evaluate(json.loads(args.input.read_text()))
    rendered = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.out:
        if args.out.exists():
            raise FileExistsError(args.out)
        args.out.write_text(rendered)
    else:
        print(rendered, end="")


if __name__ == "__main__":
    main()
