"""Ordinary AST feature baseline; no SQL execution or intention inference."""
import json
from pathlib import Path
import sqlglot
from sqlglot import exp

WORK = Path(__file__).resolve().parents[3]

def text(value):
    return value.sql(dialect="postgres") if isinstance(value, exp.Expression) else value

def frame_category(spec, has_order):
    if spec is None:
        return "DEFAULT_FRAME_NOT_INTERPRETED"
    a = {k: text(v) for k, v in spec.args.items()}
    if a.get("exclude") is not None:
        return "FRAME_CATEGORY_UNKNOWN"
    start, end = a.get("start"), a.get("end")
    if start == end == "UNBOUNDED" and a.get("start_side") == "PRECEDING" and a.get("end_side") == "FOLLOWING":
        return "WHOLE_PARTITION"
    if has_order and a.get("kind") == "RANGE" and start in ("CURRENT ROW", "0") and end in ("CURRENT ROW", "0"):
        return "PEER_GROUP"
    if has_order and a.get("kind") == "ROWS" and start == "UNBOUNDED" and a.get("start_side") == "PRECEDING" and end == "CURRENT ROW":
        return "RUNNING_ROWS"
    return "FRAME_CATEGORY_UNKNOWN"

def features(sql):
    tree = sqlglot.parse_one(sql, read="postgres")
    windows = []
    for w in tree.find_all(exp.Window):
        spec = w.args.get("spec")
        windows.append({
            "output_alias": w.parent.alias if isinstance(w.parent, exp.Alias) else None,
            "function": w.this.key,
            "expression": w.this.sql(dialect="postgres"),
            "partition": [text(x) for x in w.args.get("partition_by", [])],
            "order": text(w.args.get("order")),
            "explicit_frame": {k: text(v) for k, v in spec.args.items()} if spec else None,
            "frame_category_supplied_pg_contract": frame_category(spec, w.args.get("order") is not None),
            "intent": "UNKNOWN",
        })
    unnests = []
    for u in tree.find_all(exp.Unnest):
        lengths = [len(a.expressions) if isinstance(a, exp.Array) and all(
            isinstance(x, (exp.Literal, exp.Null)) for x in a.expressions
        ) else None for a in u.expressions]
        known = all(x is not None for x in lengths)
        mismatch = len(set(lengths)) > 1 if known else None
        unnests.append({
            "array_operand_count": len(lengths), "literal_lengths": lengths,
            "length_mismatch": mismatch,
            "action": "EXPLAIN_PG_PADDING_ASK_INTENT" if mismatch else (
                "NO_LENGTH_MISMATCH_ADVISORY" if known else "UNKNOWN_LENGTH"),
            "backend_contract": "Supplied PostgreSQL multiargument UNNEST contract; not inferred from AST.",
            "intent": "UNKNOWN",
        })
    return {"windows": windows, "unnests": unnests}

inputs = [{"id": c["id"], "origin": c["kind"], "sql": c["sql"]}
          for c in json.loads((WORK / "experiments/035/window/inputs.json").read_text())]
inputs.extend({"id": c["id"], "origin": c["origin"], "sql": c["sql"]}
              for c in json.loads((WORK / "experiments/035/array/output.json").read_text()))
result = {
    "sqlglot_version": sqlglot.__version__, "dialect": "postgres",
    "scope": "AST extraction on exact source/prototype inputs; supplied explicit PG frame and UNNEST contracts, unknown business intent. No inferred types, default-frame interpretation, DB execution, semantic equivalence or user utility claim. Initial three-input output preserved separately; final input set includes the existing authored window control.",
    "cases": [{**c, "features": features(c["sql"])} for c in inputs],
}
print(json.dumps(result, ensure_ascii=False, indent=2))
