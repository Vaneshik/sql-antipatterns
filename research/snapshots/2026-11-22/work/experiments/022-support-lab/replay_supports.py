#!/usr/bin/env python3
"""Offline assumption-ablation helper; no JDBC, database execution or rewrite."""
import argparse
import copy
import hashlib
import importlib
import itertools
import json
from pathlib import Path
import sys
import time


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write_json(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n")



def distinct_partition(symbolic, z3, target, analysis, profile, deadline):
    """Explicit enum DISTINCT construction; not an AST deletion heuristic."""
    engine = symbolic.Symbolic(copy.deepcopy(analysis), copy.deepcopy(profile), deadline)
    node = engine.nodes[str(target["node"])]
    if node["kind"].endswith("Aggregate") is False or node["aggs"] or not node["simple"]:
        raise symbolic.Unsupported("Partition requires simple nonempty DISTINCT aggregate")
    path = tuple(target["relative_path"])
    source = node["inputs"][0]
    one = engine.build(source, "u", path + (0,))
    two = engine.build(source, "v", path + (0,))
    result = []
    for a, b in itertools.product(one, two):
        equal = symbolic.land([symbolic.eq(a.cells[i], b.cells[i]) for i in node["group"]])
        different = z3.Not(symbolic.same_provenance(a.provenance, b.provenance))
        consistency = engine.consistency([a, b])
        background_premises = z3.And(a.valid, b.valid, *consistency)
        full = z3.And(a.valid, b.valid, equal, different, *consistency)
        result.append((background_premises, full))
    return result


def checked(solver, formula, path, deadline, z3):
    """Save formula and genuine result, with SAT model kept as symbolic evidence."""
    solver.add(formula)
    path.write_text(solver.to_smt2())
    remaining = (deadline - time.perf_counter_ns()) // 1_000_000
    item = {"smt2": path.name}
    if remaining <= 0:
        return dict(item, status="TIMEOUT", reason="Subset budget exhausted before check")
    solver.set(timeout=int(remaining))
    answer = solver.check()
    if answer == z3.unsat:
        return dict(item, status="UNSAT")
    if answer == z3.sat:
        model = path.with_suffix(".model.smt2")
        model.write_text(solver.model().sexpr() + "\n")
        return dict(item, status="SAT", model=model.name,
                    modelMeaning="Symbolic encoding model; not PostgreSQL row witness")
    reason = solver.reason_unknown()
    return dict(item, status="TIMEOUT" if reason in ("timeout", "canceled") else "UNKNOWN",
                reason=reason)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--request", type=Path, required=True)
    parser.add_argument("--target", type=Path, required=True,
                        help="JSON exact worker.discover target descriptor")
    parser.add_argument("--keys", type=Path, required=True,
                        help='JSON {"table": "t", "keys": [{"id":"Ua","positions":[0]}]}')
    parser.add_argument("--analysis-dir", type=Path, required=True)
    parser.add_argument("--source-hashes", type=Path, required=True,
                        help="JSON filename -> expected SHA256 for four analysis modules")
    parser.add_argument("--budget-ms", type=int, required=True,
                        help="One total generation/check budget per subset; includes SMT output")
    parser.add_argument("--out", type=Path, required=True,
                        help="New directory; must not exist")
    args = parser.parse_args()
    if args.budget_ms <= 0:
        parser.error("budget-ms must be positive")
    request = json.loads(args.request.read_text())
    target = json.loads(args.target.read_text())
    descriptors = json.loads(args.keys.read_text())
    expected = json.loads(args.source_hashes.read_text())
    directory = args.analysis_dir.resolve()
    names = ("symbolic.py", "symbolic_mux.py", "worker.py", "bridge.py")
    actual = {name: digest(directory / name) for name in names}
    if any(expected.get(name) != actual[name] for name in names):
        raise ValueError("Pinned analysis module hashes do not match")
    table = descriptors["table"]
    keys = sorted(descriptors["keys"], key=lambda key: key["id"])
    descriptors["keys"] = keys
    if not 1 <= len(keys) <= 2 or len({k["id"] for k in keys}) != len(keys):
        raise ValueError("Require one or two distinct semantic key IDs")
    positions = [tuple(k["positions"]) for k in keys]
    if (len(set(positions)) != len(positions)
            or any(not p or tuple(sorted(set(p))) != p for p in positions)
            or any(type(i) is not int or i < 0 for p in positions for i in p)):
        raise ValueError("Keys must have distinct canonical sorted column positions")
    schema = request["schema"]
    if set(schema) != {table}:
        raise ValueError("Single basename schema entry required")
    scans = [n for n in request["analysis"]["nodes"].values()
             if n["kind"].endswith("TableScan")]
    if len(scans) != 1 or scans[0]["table"][-1] != table:
        raise ValueError("Exactly one matching base scan required")
    fields = scans[0]["fields"]
    if any(i >= len(fields) for p in positions for i in p):
        raise ValueError("Selected keys must reference existing fields")
    original = schema[table]
    imported = {tuple(sorted(set(p)))
                for category in ("strict", "nullable_unique")
                for p in original[category]}
    if imported != set(positions):
        raise ValueError("Descriptors must cover exactly all imported semantic keys")
    for key in keys:
        position = tuple(key["positions"])
        categories = [category for category in ("strict", "nullable_unique")
                      if position in {tuple(sorted(set(p))) for p in original[category]}]
        selected_category = key.get("category")
        if selected_category is None:
            if len(categories) != 1:
                raise ValueError("Ambiguous key categories require explicit descriptor category")
            selected_category = categories[0]
        if selected_category not in categories:
            raise ValueError("Descriptor category is not present in original imported profile")
        key["category"] = selected_category

    # Imports occur only after hash/input checks. They do not invoke solver.check().
    sys.path.insert(0, str(directory))
    z3 = importlib.import_module("z3")
    symbolic = importlib.import_module("symbolic")
    worker = importlib.import_module("worker")
    for module_name in ("symbolic", "worker", "bridge"):
        if Path(sys.modules[module_name].__file__).resolve().parent != directory:
            raise ValueError("Analysis module imported from unexpected directory")
    compatible, reason = worker.dialect_bridge(request["sql"])
    if not compatible:
        raise ValueError("Original worker dialect bridge rejects request: " + reason)
    if target not in worker.discover(copy.deepcopy(request["analysis"])):
        raise ValueError("Target is not an actual discovered target")
    if target["kind"] != "distinct":
        raise ValueError("Only DISTINCT target supported")
    if any(not n["kind"].endswith(("TableScan", "Project", "Filter", "Aggregate"))
           for n in request["analysis"]["nodes"].values()):
        raise ValueError("Only scan/project/filter/aggregate nodes permitted")
    if symbolic.alternative_bound(request["analysis"]["nodes"], target["scope"]) > 4:
        raise ValueError("Enumeration engine only")
    args.out.mkdir(parents=True, exist_ok=False)
    summary = {"status": "running", "requestSha256": digest(args.request),
               "target": target, "descriptors": descriptors, "sourceHashes": actual,
               "budgetMsPerSubset": args.budget_ms,
               "nullabilityFrame": "unchanged from actual request",
               "nonvacuity": {"method": "explicit enum DISTINCT source construction; per subset below"},
               "subsets": []}
    write_json(args.out / "summary.json", summary)
    for size in range(len(keys) + 1):
        for selected_indices in itertools.combinations(range(len(keys)), size):
            started = time.perf_counter_ns()
            deadline = started + args.budget_ms * 1_000_000
            chosen = [keys[i] for i in selected_indices]
            subset_id = "subset-" + ("-".join(str(i) for i in selected_indices) or "empty")
            destination = args.out / subset_id
            destination.mkdir()
            replay = copy.deepcopy(request)
            # Preserve actual imported category while dropping duplicate physical-key entries.
            # An explicit category is required when a semantic key appears in both categories.
            for category in ("strict", "nullable_unique"):
                replay["schema"][table][category] = [k["positions"] for k in chosen
                                                     if k["category"] == category]
            write_json(destination / "request.json", replay)
            record = {"id": subset_id, "selected": [k["id"] for k in chosen],
                      "obligations": [], "generationStatus": "pending",
                      "nonvacuity": {"status": "UNSUPPORTED", "reason":
                                      "Separate source/consistency construction not implemented"}}
            try:
                scoped = copy.deepcopy(replay["analysis"])
                scoped["root"] = target["scope"]
                formulas = symbolic.obligations(copy.deepcopy(target), scoped,
                                                copy.deepcopy(replay["schema"]), deadline)
                parts = distinct_partition(symbolic, z3, copy.deepcopy(target), scoped,
                                           replay["schema"], deadline)
                if len(parts) != len(formulas):
                    raise ValueError("Partition obligation count mismatch")
                record["partitionChecks"] = []
                for index, ((source_conditions, full), (original_formula, _)) in enumerate(zip(parts, formulas)):
                    parity = checked(z3.Solver(), z3.Xor(full, original_formula),
                                     destination / f"parity-{index:04d}.smt2", deadline, z3)
                    nv = checked(z3.Solver(), source_conditions,
                                 destination / f"source-{index:04d}.smt2", deadline, z3)
                    record["partitionChecks"].append({"index": index, "parity": parity,
                                                      "nonvacuity": nv})
                nv_statuses = [p["nonvacuity"]["status"] for p in record["partitionChecks"]]
                # Preserve checker-compatible status values on every unhappy path.
                if nv_statuses and all(status == "SAT" for status in nv_statuses):
                    nv_status = "SAT"
                elif "UNSAT" in nv_statuses:
                    nv_status = "UNSAT"
                elif "ERROR" in nv_statuses:
                    nv_status = "ERROR"
                elif "TIMEOUT" in nv_statuses:
                    nv_status = "TIMEOUT"
                elif "UNSUPPORTED" in nv_statuses:
                    nv_status = "UNSUPPORTED"
                else:
                    nv_status = "UNKNOWN"
                record["nonvacuity"] = {"status": nv_status, "perBranch": nv_statuses}
                record["parity"] = ("VERIFIED" if parts and all(p["parity"]["status"] == "UNSAT"
                                    for p in record["partitionChecks"]) else "UNRESOLVED")
                record["generationStatus"] = "success"
                record["obligationCount"] = len(formulas)
                for index, (formula, _bases) in enumerate(formulas):
                    step = time.perf_counter_ns()
                    result = {"index": index}
                    solver = z3.Solver()
                    solver.add(formula)
                    smt = destination / f"obligation-{index:04d}.smt2"
                    smt.write_text(solver.to_smt2())
                    result["smt2"] = smt.name
                    remaining = (deadline - time.perf_counter_ns()) // 1_000_000
                    if remaining <= 0:
                        result.update(status="TIMEOUT", reason="Subset budget exhausted before check")
                    else:
                        solver.set(timeout=int(remaining))
                        answer = solver.check()
                        if answer == z3.unsat:
                            result["status"] = "UNSAT"
                        elif answer == z3.sat:
                            result["status"] = "SAT"
                            model_path = destination / f"obligation-{index:04d}.model.smt2"
                            model_path.write_text(solver.model().sexpr() + "\n")
                            result["model"] = model_path.name
                        else:
                            reason = solver.reason_unknown()
                            result.update(status="TIMEOUT" if reason in ("timeout", "canceled")
                                          else "UNKNOWN", reason=reason)
                    result["elapsedMs"] = (time.perf_counter_ns() - step) / 1_000_000
                    record["obligations"].append(result)
                statuses = [r["status"] for r in record["obligations"]]
                record["collisionResult"] = ("ALL_UNSAT" if statuses and all(s == "UNSAT" for s in statuses)
                                               else "HAS_SAT" if "SAT" in statuses else "UNRESOLVED")
                certified = record["parity"] == "VERIFIED" and record["nonvacuity"]["status"] == "SAT"
                record["sufficiency"] = ("SUFFICIENT" if certified and record["collisionResult"] == "ALL_UNSAT"
                                         else "INSUFFICIENT" if certified and "SAT" in statuses else "UNPROVED")
            except symbolic.Budget as failure:
                record.update(generationStatus="TIMEOUT", sufficiency="UNPROVED", reason=str(failure))
            except symbolic.Unsupported as failure:
                record.update(generationStatus="UNSUPPORTED", sufficiency="UNPROVED", reason=str(failure))
            except Exception as failure:
                record.update(generationStatus="ERROR", sufficiency="UNPROVED",
                              errorClass=type(failure).__name__, reason=str(failure))
            record["elapsedMs"] = (time.perf_counter_ns() - started) / 1_000_000
            write_json(destination / "result.json", record)
            summary["subsets"].append(record)
            write_json(args.out / "summary.json", summary)
    for row in summary["subsets"]:
        selected = set(row["selected"])
        smaller = [r for r in summary["subsets"] if set(r["selected"]) < selected]
        if row["sufficiency"] != "SUFFICIENT":
            row["minimality"] = "NOT_APPLICABLE"
        elif any(r["sufficiency"] == "SUFFICIENT" for r in smaller):
            row["minimality"] = "NONMINIMAL"
        elif any(r["sufficiency"] == "UNPROVED" for r in smaller):
            row["minimality"] = "UNRESOLVED"
        else:
            row["minimality"] = "INCLUSION_MINIMAL_WITHIN_FROZEN_KEY_UNIVERSE"
    summary["status"] = "completed"
    write_json(args.out / "summary.json", summary)


if __name__ == "__main__":
    main()
