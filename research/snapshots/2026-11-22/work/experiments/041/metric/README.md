Run from work:

    /nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python3 experiments/041/metric/check.py

Actual SQLGlot28.9 AST parsing/extraction, four fixtures (original3 plus one window guard regression): bound sum without declared MIN boundary→conflict in the authored narrow frame; same bound measure with recognized same-table MIN boundary→pattern match; identical no-boundary SQL without binding→UNKNOWN. No column-name intent guessing or imported PK facts.

external-accounts-source.yaml is exact pinned MetricFlow source. inputs.json explicitly projects its selected declaration into a manual JSON adapter, then authors catalog binding and SQL. This is not native MetricFlow execution or an external bug corpus. The authored month_start column denotes an already month-grained dimension; no data constraint is verified. Complex grouping, joins, predicates, aliases or arbitrary equivalent SQL are outside this deliberately narrow checker and must remain UNKNOWN, not a universal contract violation.

manual-expected.json was written before execution and is used only for the post-run comparison. The manual same-input declaration/time-boundary checklist gives identical4/4 decisions. The local result is executable binding-aware static extraction, not added inferential power, a new method, user utility, numeric correctness, or rewrite safety. No DB, solver, package installation, product changes or native metric-layer run.

Root review found initial guard could admit window SUM or WITH-shadowed relations. Corrected guard uses a positive Select/Table/aggregate argument whitelist, exactly one root SUM direct-column projection and narrow MIN subquery, rejecting windows, WITH and modifiers. One authored SUM OVER() control now returns UNKNOWN. This fixes identified paths; it does not prove all unsupported boundaries.
