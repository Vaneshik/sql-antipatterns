"""Propagate predicates across CTEs with explicit column and NULL lineage."""
from collections import Counter
from typing import NamedTuple

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Visitor

from dependencies import bindings, column, conjuncts, range_tables
from expressions import and_terms, column_parts, render_edit
from postgres_ast import _select
from projections import _label, _simple


class Origin(NamedTuple):
    typ: str
    producer: object = None
    ref: object = None
    materialized: bool = False


def _resolve(ref, sources):
    if (not isinstance(ref, ast.ColumnRef) or len(ref.fields) > 2
            or not all(isinstance(part, ast.String) for part in ref.fields)):
        raise ValueError("not a direct field")
    aliases = [ref.fields[0].sval] if len(ref.fields) == 2 else sources
    name = ref.fields[-1].sval
    matches = [(a, sources[a][name]) for a in aliases if a in sources and name in sources[a]]
    if len(matches) != 1:
        raise ValueError("ambiguous projection")
    return matches[0]


def _inputs(source, tables, visible, uses):
    if isinstance(source, ast.RangeVar):
        if source.alias and source.alias.colnames:
            raise ValueError("renamed columns")
        alias = source.alias.aliasname if source.alias else source.relname
        if not source.schemaname and source.relname in visible:
            uses[source.relname] += 1
            return {alias: visible[source.relname]}
        schema = bindings(ast.SelectStmt(fromClause=(source,)), tables, check_collation=False)
        table = schema[alias][0]
        if not table.get("builtin_predicates"):
            raise ValueError("unknown comparisons")
        return {alias: {name: Origin(typ) for name, (typ, _) in table["pg_types"].items()}}
    if (not isinstance(source, ast.JoinExpr) or source.jointype != enums.JoinType.JOIN_INNER
            or not source.quals or source.alias or source.isNatural or source.usingClause):
        raise ValueError("join may extend nulls or merge columns")
    left = _inputs(source.larg, tables, visible, uses)
    right = _inputs(source.rarg, tables, visible, uses)
    combined = left | right
    for term in conjuncts(source.quals):
        if (not isinstance(term, ast.A_Expr) or term.kind != enums.A_Expr_Kind.AEXPR_OP
                or term.name != (ast.String(sval="="),)):
            raise ValueError("not a total equality")
        a, x = _resolve(term.lexpr, combined)
        b, y = _resolve(term.rexpr, combined)
        if (a in left) == (b in left) or not {x.typ, y.typ} <= {"int2", "int4", "int8"}:
            raise ValueError("unsupported join key")
    return combined


def _outputs(cte, tables, visible, uses):
    q = cte.ctequery
    if (not isinstance(q, ast.SelectStmt) or not _simple(q) or q.whereClause or len(q.fromClause) != 1
            or cte.aliascolnames or cte.search_clause or cte.cycle_clause):
        raise ValueError("non-transparent producer")
    sources = _inputs(q.fromClause[0], tables, visible, uses)
    forced = cte.ctematerialized == enums.CTEMaterialize.CTEMaterializeAlways
    output = {}
    for field in q.targetList:
        label = _label(field)
        alias, origin = _resolve(field.val, sources)
        if not label or label in output:
            raise ValueError("ambiguous output")
        ref = ast.ColumnRef(fields=column_parts(alias, field.val.fields[-1].sval))
        output[label] = Origin(origin.typ, origin.producer or q, origin.ref or ref, forced or origin.materialized)
    return output


def _move(term, sources):
    if isinstance(term, ast.NullTest) and not term.argisrow:
        _, origin = _resolve(term.arg, sources)
        term.arg = origin.ref
    elif (isinstance(term, ast.A_Expr) and term.name == (ast.String(sval="="),)
          and term.kind in (enums.A_Expr_Kind.AEXPR_IN, enums.A_Expr_Kind.AEXPR_OP)):
        _, origin = _resolve(term.lexpr, sources)
        values = term.rexpr if isinstance(term.rexpr, tuple) else (term.rexpr,)
        for item in values:
            if not isinstance(item, ast.A_Const) or not (
                    origin.typ in ("int2", "int4", "int8") and isinstance(item.val, ast.Integer)
                    or origin.typ in ("text", "varchar", "bpchar") and isinstance(item.val, ast.String)):
                raise ValueError("unverified literal type")
        term.lexpr = origin.ref
    else:
        raise ValueError("unsupported consumer predicate")
    if not origin.materialized or origin.producer is None or origin.typ == "opaque":
        raise ValueError("no materialization barrier")
    return origin.producer


def _receiver(expr):
    """Distinguish total output fields from expressions needing a separate cost preview."""
    if isinstance(expr, ast.ColumnRef):
        return True
    if (isinstance(expr, ast.FuncCall) and len(expr.funcname) == 1
            and expr.funcname[0].sval in ("count", "avg", "sum", "min", "max", "stddev_samp")
            and not (expr.agg_filter or expr.agg_distinct or expr.agg_order or expr.over)
            and all(isinstance(arg, ast.ColumnRef) for arg in expr.args or ())):
        return expr.funcname[0].sval in ("count", "min", "max")
    if (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and expr.name == (ast.String(sval="/"),)):
        _receiver(expr.lexpr)
        _receiver(expr.rexpr)
        return False
    raise ValueError("unstable consumer")


def _integer_field(expr):
    if (isinstance(expr, ast.TypeCast) and not expr.typeName.typmods and not expr.typeName.arrayBounds
            and expr.typeName.names == (ast.String(sval="pg_catalog"), ast.String(sval="int4"))):
        expr = expr.arg
    return expr if isinstance(expr, ast.ColumnRef) else None


def _bounds(term):
    """Closed interval of int4 values for which this mandatory predicate is TRUE."""
    if not isinstance(term, ast.A_Expr):
        return None
    key = _integer_field(term.lexpr)
    if not key:
        return None
    if (term.kind == enums.A_Expr_Kind.AEXPR_BETWEEN and len(term.rexpr) == 2
            and all(isinstance(t, ast.A_Const) and isinstance(t.val, ast.Integer) for t in term.rexpr)):
        return key, term.rexpr[0].val.ival, term.rexpr[1].val.ival
    if (term.kind == enums.A_Expr_Kind.AEXPR_OP and len(term.name) == 1
            and isinstance(term.rexpr, ast.A_Const) and isinstance(term.rexpr.val, ast.Integer)):
        op, n = term.name[0].sval, term.rexpr.val.ival
        if op in ("=", ">", ">=", "<", "<="):
            low = n + (op == ">") if op in ("=", ">", ">=") else -2**31
            high = n - (op == "<") if op in ("=", "<", "<=") else 2**31 - 1
            return key, low, high
    return None


def _intervals(cte, tables, hidden, extended):
    body = cte.ctequery
    if not isinstance(body, ast.SelectStmt) or body.op or cte.aliascolnames or not body.targetList:
        raise ValueError("unknown CTE shape")
    labels = [_label(t) for t in body.targetList]
    if None in labels or len(set(labels)) != len(labels):
        raise ValueError("ambiguous CTE columns")
    facts = dict.fromkeys(labels)
    if (extended or not _simple(body) or not body.whereClause or len(body.fromClause) != 1
            or not isinstance(body.fromClause[0], ast.RangeVar)):
        return facts
    source = body.fromClause[0]
    if not source.schemaname and source.relname in hidden:
        return facts
    inputs = bindings(body, tables, check_collation=False)
    table, _ = next(iter(inputs.values()))
    if not table.get("builtin_predicates"):
        return facts
    intervals = {}
    for term in conjuncts(body.whereClause):
        condition = _bounds(term)
        if condition:
            expr, lo, hi = condition
            ref = column(expr, inputs)
            if ref and table["pg_types"][ref[1]][0] == "int4":
                a, b = intervals.get(ref, (lo, hi))
                intervals[ref] = max(lo, a), min(hi, b)
    for target, label in zip(body.targetList, labels, strict=True):
        facts[label] = intervals.get(column(_integer_field(target.val), inputs))
    return facts


def _implied(tree, tables):
    if not tree.fromClause or tree.limitCount:
        return None

    class Stable(Visitor):
        def visit_FuncCall(self, ancestors, node):
            if (len(node.funcname) != 1 or node.funcname[0].sval not in ("min", "max", "count", "avg", "sum")
                    or node.over):
                raise ValueError("unverified function")

        def visit_SubLink(self, ancestors, node):
            raise ValueError("nested predicate scope")

    Stable()(tree)
    ctes = {c.ctename: c for c in tree.withClause.ctes}
    sources = {}
    for entry in tree.fromClause:
        for node, alias, extended in range_tables(entry):
            if alias in sources:
                return None
            if not node.schemaname and node.relname in ctes:
                sources[alias] = _intervals(ctes[node.relname], tables, ctes, extended)
            else:
                base = bindings(ast.SelectStmt(fromClause=(node,)), tables, check_collation=False)
                sources[alias] = dict.fromkeys(f["name"] for f in base[alias][0]["fields"])
    kept, proofs = [], []
    for term in conjuncts(tree.whereClause):
        condition = _bounds(term)
        if condition:
            key, lo, hi = condition
            alias, fact = _resolve(key, sources)
            if fact and lo <= fact[0] <= fact[1] <= hi:
                proofs.append(f"{alias}.{key.fields[-1].sval} ∈ [{fact[0]}, {fact[1]}]")
                continue
        kept.append(term)
    if not proofs:
        return None
    tree.whereClause = and_terms(kept) if kept else None
    result = render_edit(tree, "cte-implied-filter")
    if result:
        result["proof"] = ", ".join(dict.fromkeys(proofs))
    return result


def simplify(sql, nodes):
    if "with" not in sql.lower():
        return None
    try:
        tree = _select(sql)
        if (not tree or not tree.withClause or tree.withClause.recursive or tree.op or not tree.whereClause
                or tree.distinctClause or tree.intoClause or tree.lockingClause or tree.limitOffset
                or tree.havingClause or tree.windowClause
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        if "materialized" not in sql.lower():
            return _implied(tree, tables)
        if len(tree.fromClause or ()) != 1 or not isinstance(tree.fromClause[0], ast.RangeVar):
            return None
        visible, uses = {}, Counter()
        for cte in tree.withClause.ctes:
            visible[cte.ctename] = _outputs(cte, tables, visible, uses)
        sources = _inputs(tree.fromClause[0], tables, visible, uses)
        if any(uses[name] != 1 for name in visible):
            return None
        simple = [_receiver(t.val) for t in tree.targetList]
        if any(not isinstance(item.node, ast.ColumnRef) for item in tree.sortClause or ()):
            return None
        if any(not isinstance(key, ast.ColumnRef) for key in tree.groupClause or ()):
            return None
        if tree.limitCount and (not tree.groupClause or any(
                not any(key == item.node for item in tree.sortClause or ()) for key in tree.groupClause)):
            return None
        # Stage all movements before changing a producer. Aliases disappear along
        # the path, but the original typed column and the literal stay the same.
        targets = {}
        for term in conjuncts(tree.whereClause):
            block = _move(term, sources)
            targets.setdefault(id(block), (block, []))[1].append(term)
        for block, terms in targets.values():
            block.whereClause = and_terms(terms)
        tree.whereClause = None
        rule = "materialized-filter" if all(simple) and not tree.limitCount else "materialized-preview"
        return render_edit(tree, rule)
    except (ValueError, KeyError, IndexError, ParseError, StopIteration, RecursionError):
        return None
