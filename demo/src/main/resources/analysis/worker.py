"""Property-directed collision analysis for the demo's typed RelNode export."""

import json
import re
import sys
import time


def discover(analysis):
    nodes = analysis["nodes"]
    targets = []

    def visit(node_id, ancestors):
        node = nodes[str(node_id)]
        kind = node["kind"]
        kinds = []
        if kind.endswith("Filter"):
            kinds = ["empty"]
        elif (
            kind.endswith("Aggregate")
            and node["simple"]
            and not node["aggs"]
            and node["group"]
        ):
            kinds = ["distinct"]
        elif kind.endswith("Join") and node["join_type"] in ["LEFT", "RIGHT"]:
            kinds = ["join_remove", "outer_inner"]
        elif kind == "LogicalUnion" and not node["all"]:
            kinds = ["union"]
        for property_kind in kinds:
            scope = node_id
            path = []
            if property_kind in ["join_remove", "outer_inner"]:
                for parent_id, edge in reversed(ancestors):
                    parent = nodes[str(parent_id)]
                    transparent = parent["kind"].endswith(("Project", "Filter"))
                    if parent["kind"].endswith("Aggregate"):
                        transparent = (
                            parent["simple"]
                            and not parent["aggs"]
                            and bool(parent["group"])
                        )
                    if not transparent:
                        break
                    scope = parent_id
                    path.insert(0, edge)
            targets.append(
                dict(kind=property_kind, node=node_id, scope=scope, relative_path=path)
            )
        for edge, child in enumerate(node["inputs"]):
            visit(child, ancestors + [(node_id, edge)])

    visit(analysis["root"], [])
    return targets


def explain_key(table, columns, kind):
    def quote(name):
        return '"' + name.replace('"', '""') + '"'

    relation = ".".join(map(quote, table))
    fields = ", ".join(map(quote, columns))
    if kind == "nullable_unique":
        return f"{relation} — UNIQUE ({fields}). Ключ действует, когда в обеих строках нет NULL в его полях."
    return f"{relation} — UNIQUE NULLS NOT DISTINCT ({fields}). При проверке ключа два NULL считаются одинаковыми."


def analyze(request):
    if request.get("action") == "local-input":
        from offline import prepare

        return prepare(request["files"], request["schema"])
    if request.get("action") == "for-calcite":
        from postgres_ast import planning_input

        return planning_input(request["sql"], set(request["reserved"]))
    if request.get("action") == "simplify-sources":
        from aggregates import count_difference, existence
        from correlated import simplify as preaggregate
        from distinct_on import inspect as unique_partition
        from materialized import simplify as push_filter
        from sources import simplify

        sql, nodes = request["sql"], request["nodes"]
        if sum(node["kind"].endswith("Minus") for node in nodes.values()) >= 2:
            edit = count_difference(sql, nodes)
            if edit:
                return edit
        if any(node.get("scalars") for node in nodes.values()):
            edit = existence(sql, nodes) or preaggregate(sql, nodes)
            if edit:
                return edit
        if sql.lower().count("select") >= 3:
            from shared_scans import simplify as share_aggregates

            edit = share_aggregates(sql, nodes)
            if edit:
                return edit
        edit = unique_partition(sql, nodes) or simplify(sql)
        if edit or not nodes or "with" not in sql.lower():
            return edit
        from projections import simplify as simplify_projections

        # A transparent projection can leave the entire plan unchanged.
        # Prefer it to a filter change that depends on a stronger order proof.
        return simplify_projections(sql, nodes, cte_only=True) or push_filter(sql, nodes)
    if "action" in request:
        from dialects import inspect, profiles

        if request["action"] == "dialects":
            return list(profiles)
        return inspect(request["sql"], request["dialect"])

    if request["rewrite"]:
        from dialects import inspect

        error = inspect(request["sql"], "postgres")["error"]
        if error:
            return dict(properties=[], syntaxError=error)

    site = None
    if "distinct" in request["sql"].lower():
        from postgres_ast import distinct_site

        site = distinct_site(request["sql"])
    analysis = request["analysis"]
    notices, suggestion = [], None
    if not request["rewrite"]:
        from review import review

        notices, suggestion = review(request["sql"], analysis)
        if request.get("reviewOnly"):
            return dict(notices=notices)
        if suggestion is None and any(node["kind"].endswith("Aggregate") for node in analysis["nodes"].values()):
            from aggregates import simplify

            suggestion = simplify(request["sql"], analysis["nodes"])
        if suggestion is None and request["sql"].lower().count("select") > 1:
            from projections import simplify as simplify_projections

            suggestion = simplify_projections(request["sql"], analysis["nodes"])
        if suggestion is None and any(n["kind"].endswith("Intersect") for n in analysis["nodes"].values()):
            from grouped_sets import subset

            suggestion = subset(request["sql"], analysis["nodes"])
        if suggestion is None and any(n["kind"].endswith("Join") for n in analysis["nodes"].values()):
            from join_graph import simplify as simplify_join

            suggestion = simplify_join(request["sql"], analysis["nodes"])
            if suggestion is None and "distinct" in request["sql"].lower() and "count" in request["sql"].lower():
                from set_ops import count_existence

                suggestion = count_existence(request["sql"], analysis["nodes"])
        if suggestion is None and re.search(r"\b(or|like)\b", request["sql"], re.IGNORECASE):
            from predicates import simplify as simplify_filters

            suggestion = simplify_filters(request["sql"], analysis["nodes"])
    targets = discover(analysis)
    if not targets:
        return dict(properties=[], syntaxError="", site=site, suggestion=suggestion, notices=notices)

    import z3
    from bridge import dialect_bridge
    from symbolic import Budget, Unsupported, alternative_bound, obligations

    start = time.perf_counter_ns()
    deadline = start + 1_000_000_000
    compatible, bridge_reason = dialect_bridge(request["sql"])
    results = []
    for target in targets:
        begin = time.perf_counter_ns()
        result = dict(
            kind=target["kind"],
            nodeId=target["node"],
            scopeId=target["scope"],
            status="UNKNOWN",
            reason="",
            obligations=0,
            representation="",
        )
        try:
            if begin >= deadline:
                raise Budget()
            if not compatible:
                raise Unsupported(bridge_reason)
            scoped = dict(analysis, root=target["scope"])
            bound = alternative_bound(scoped["nodes"], scoped["root"])
            result["representation"] = "guarded DAG" if bound > 4 else "enumeration"
            formulas, guards = obligations(target, scoped, deadline)
            used = set()
            result["obligations"] = len(formulas)
            solver = z3.Solver()
            result["status"] = "PROVED"
            for formula, _ in formulas:
                remaining = int((deadline - time.perf_counter_ns()) / 1_000_000)
                if remaining <= 0:
                    raise Budget()
                solver.set(timeout=remaining)
                solver.push()
                solver.add(formula)
                answer = solver.check(*guards.values())
                if answer == z3.unknown:
                    reason = solver.reason_unknown()
                    status = "TIMEOUT" if reason in ["timeout", "canceled"] else "UNKNOWN"
                    result.update(status=status, reason=reason)
                elif answer == z3.sat:
                    result.update(
                        status="UNKNOWN", reason="Collision not excluded by the model"
                    )
                elif guards:
                    core = set(solver.unsat_core())
                    used.update(key for key, guard in guards.items() if guard in core)
                solver.pop()
                if answer != z3.unsat:
                    break
            if time.perf_counter_ns() > deadline:
                raise Budget()
            if result["status"] == "PROVED" and used:
                result["reason"] = "\n".join(explain_key(*key) for key in sorted(used))
        except Unsupported as failure:
            result.update(status="UNSUPPORTED", reason=str(failure))
        except Budget:
            result.update(
                status="TIMEOUT", reason="Query analysis budget exhausted (1000 ms)"
            )
        result["elapsedMillis"] = (time.perf_counter_ns() - begin) / 1_000_000
        results.append(result)
    return dict(properties=results, syntaxError="", site=site, suggestion=suggestion, notices=notices)


if __name__ == "__main__":
    # One line per request. Never retain the previous SQL or answer while idle.
    for line in sys.stdin.buffer:
        sys.stdout.buffer.write(json.dumps(analyze(json.loads(line))).encode("ascii") + b"\n")
        sys.stdout.buffer.flush()
        del line
