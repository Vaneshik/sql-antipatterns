"""Compare observed prototype and independent AST outputs; not an accuracy test."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ast = {x["id"]: x for x in json.loads((ROOT / "baseline/output.json").read_text())["cases"]}
rows = []
for c in json.loads((ROOT / "window/results.json").read_text()):
    typed = {x["output_name"]: sorted({z["frame_class"] for z in x["unique_typed_overs"]})
             for x in c["typed_output_mapping"]}
    simple = {x["output_alias"]: [x["frame_category_supplied_pg_contract"]]
              for x in ast[c["input"]["id"]]["features"]["windows"]}
    rows.append({"id": c["input"]["id"], "family": "window",
                 "typed": typed, "ast": simple, "same_selected_classes": typed == simple})
for c in json.loads((ROOT / "array/output.json").read_text()):
    typed = c["uncollectFacts"][0]
    simple = ast[c["id"]]["features"]["unnests"][0]
    lengths = [x["literalConstructorLength"] for x in typed["arrays"]]
    rows.append({"id": c["id"], "family": "array", "typed_lengths": lengths,
                 "ast_lengths": simple["literal_lengths"],
                 "same_selected_classes": lengths == simple["literal_lengths"]
                 and typed["lengthMismatch"] == simple["length_mismatch"]})
print(json.dumps({"scope": "Four selected queries, two families. Consistency of selected frame/length classes, not general accuracy, user benefit or equality of all typed data. Types/bindings and Rex compiler wrappers have no AST counterpart here.", "rows": rows}, ensure_ascii=False, indent=2))
