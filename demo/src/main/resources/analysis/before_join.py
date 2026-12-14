"""Aggregate details by join key, retaining a second grouping when parents can share a label."""
from copy import deepcopy

from pglast import ast, enums

from dependencies import column, conjuncts, covers_key, equality_domain, group_row_bound, join_fields
from expressions import and_terms, column_parts, column_type, order_for_source, predicate_fields, qualify, render_edit
from postgres_ast import _select


def bounded_number(expr, sources, child, depth=0):
    """Bounded decimal arithmetic cannot overflow on an unobserved detail group."""
    if depth and isinstance(expr, ast.A_Const) and isinstance(expr.val, ast.Integer):
        return "INTEGER"
    if depth < 2 and isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP and (
            len(expr.name) == 1 and expr.name[0].sval in ("+", "-", "*")):
        a = bounded_number(expr.lexpr, sources, child, depth + 1)
        b = bounded_number(expr.rexpr, sources, child, depth + 1)
        # Reject int * int even when its result is later converted to NUMERIC.
        return "DECIMAL" if a and b and "DECIMAL" in (a, b) else None
    ref = column(expr, sources)
    if not ref or ref[0] != child:
        return None
    typ = column_type(ref, sources)
    if typ in ("SMALLINT", "INTEGER", "BIGINT"):
        return typ
    if typ == "DECIMAL" and sources[child][0]["pg_types"][ref[1]][1] >= 4:
        return typ
    return None


def _aggregate(call, sources, child, bound):
    if (not isinstance(call, ast.FuncCall) or len(call.funcname) != 1
            or call.agg_order or call.agg_filter or call.over or call.func_variadic or call.agg_within_group):
        return None
    kind = call.funcname[0].sval
    if kind == "count" and call.agg_star:
        return kind
    if len(call.args or ()) != 1 or call.agg_distinct and kind != "count":
        return None
    arg = call.args[0]
    ref = column(arg, sources)
    if ref and ref[0] == child:
        typ = column_type(ref, sources)
        if kind == "count" and typ != "OTHER":
            return kind
        if kind in ("min", "max") and (typ in ("DATE", "TIMESTAMP") or equality_domain(ref, sources) == "text"):
            return kind
    number = bounded_number(arg, sources, child)
    if not number or kind not in ("sum", "avg", "min", "max"):
        return None
    # PG uses a signed 64-bit sum for SMALLINT and INTEGER, including AVG.
    # A new group with no parent must not introduce an overflow.
    if kind in ("sum", "avg") and number in ("SMALLINT", "INTEGER") and not _fits_integer_sum(number, bound):
        return None
    return kind


def _call(expr):
    if (isinstance(expr, ast.CoalesceExpr) and len(expr.args) == 2
            and isinstance(expr.args[1], ast.A_Const) and isinstance(expr.args[1].val, ast.Integer)):
        return expr.args[0]
    return expr


def _apply(kind, arg):
    call = _select(f"SELECT {kind}(v)").targetList[0].val
    call.args = (arg,)
    return call


def _fits_integer_sum(number, bound):
    bits = 16 if number == "SMALLINT" else 32
    return bound is not None and bound <= 2**(64 - bits)


def _detail_bound(term, links, sources):
    """A matching detail satisfies the same integer bound as its parent."""
    if (not isinstance(term, ast.A_Expr) or term.kind != enums.A_Expr_Kind.AEXPR_OP
            or not isinstance(term.rexpr, ast.A_Const) or not isinstance(term.rexpr.val, ast.Integer)):
        return None
    ref = column(term.lexpr, sources)
    if not ref or equality_domain(ref, sources) != "integer":
        return None
    for link in links:
        for left, right in ((link.lexpr, link.rexpr), (link.rexpr, link.lexpr)):
            if column(left, sources) == ref:
                bound = deepcopy(term)
                bound.lexpr = right
                return bound
    return None


def simplify(query, group, sources, *, consumer=None):
    if (len(sources) != 2 or len(query.fromClause) != 1 or query.distinctClause
            or query.limitCount or query.limitOffset):
        return None
    join = query.fromClause[0]
    if (not isinstance(join, ast.JoinExpr) or join.jointype == enums.JoinType.JOIN_FULL
            or not all(table.get("builtin_predicates") for table, _ in sources.values())):
        return None
    parent = group[0][0]
    child = next(alias for alias in sources if alias != parent)
    table, optional = sources[child]
    links, inner, outer = [], [], []
    for term in conjuncts(join.quals):
        qualify(term, sources)
        if join_fields(term, sources):
            links.append(term)
        elif {a for a, _ in predicate_fields(term, sources)} == {child}:
            inner.append(term)
        else:
            return None
    fields = join_fields(and_terms(links), sources) if links else None
    if (not fields or parent not in fields or any(owner != parent for owner, _ in group)
            or sources[parent][1] or not covers_key(sources[parent][0], fields[parent], fields[parent])):
        return None
    regroup = not covers_key(sources[parent][0], {name for _, name in group}, set())
    if covers_key(table, fields[child], fields[child]):
        return None
    if query.sortClause and not order_for_source(query, parent, sources):
        return None
    for term in conjuncts(query.whereClause):
        qualify(term, sources)
        owners = {a for a, _ in predicate_fields(term, sources)}
        if owners == {parent}:
            outer.append(term)
        elif not optional and owners == {child}:
            inner.append(term)
        else:
            # A WHERE condition on the optional side can observe the
            # NULL-extended row. The same test in ON cannot.
            return None
    selective = False
    unpushed = False
    for term in outer:
        implied = _detail_bound(term, links, sources)
        if implied:
            selective |= implied.name[0].sval != "<>"
            if implied not in inner:
                inner.append(implied)
        else:
            unpushed = True
    bound = group_row_bound(table, fields[child])
    having = query.havingClause
    if having and (not isinstance(having, ast.A_Expr) or having.kind != enums.A_Expr_Kind.AEXPR_OP
                   or len(having.name) != 1 or having.name[0].sval not in ("=", "<>", "<=", ">=", "<", ">")
                   or _aggregate(_call(having.lexpr), sources, child, bound) not in ("count", "sum", "avg")
                   or not isinstance(having.rexpr, ast.A_Const) or not isinstance(having.rexpr.val, ast.Integer)):
        return None

    names = set(fields[child])
    keys = [ast.ColumnRef(fields=column_parts(child, key)) for key in sorted(names)]
    targets = [ast.ResTarget(val=k) for k in keys]

    def subtotal(call, ordinal):
        existing = next((t.name for t in targets if t.val == call), None)
        if not existing:
            existing = f"aggregate_{ordinal}"
            while existing in names:
                existing += "_"
            names.add(existing)
            targets.append(ast.ResTarget(name=existing, val=call))
        return ast.ColumnRef(fields=column_parts(child, existing))

    def lift(value, ordinal):
        call = _call(value)
        kind = _aggregate(call, sources, child, bound)
        if not kind or regroup and call.agg_distinct:
            raise ValueError("unverified or overlapping detail aggregate")
        integer_sum = False
        if regroup and kind in ("sum", "avg"):
            number = bounded_number(call.args[0], sources, child)
            integer_sum = number in ("SMALLINT", "INTEGER")
            # The join key identifies at most one parent per detail. The
            # whole child table therefore bounds any combined group.
            if integer_sum and not _fits_integer_sum(number, group_row_bound(table, set())):
                raise ValueError("combined group may overflow")
        if regroup and kind == "avg":
            if not table.get("builtin_division"):
                raise ValueError("untrusted division")
            total = subtotal(_apply("sum", call.args[0]), ordinal)
            amount = subtotal(_apply("count", call.args[0]), ordinal)
            # Combining averages would weight the parents equally. If all
            # values are NULL, the numerator is NULL and numeric / is strict.
            result = _select("SELECT sum(x) / sum(n)").targetList[0].val
            result.lexpr.args, result.rexpr.args = (total,), (amount,)
        else:
            result = subtotal(call, ordinal)
        if optional and kind == "count":
            # The single NULL-extended row contributes 1 to COUNT(*) and 0 to COUNT(child.x).
            empty = ast.A_Const(isnull=False, val=ast.Integer(ival=int(call.agg_star)))
            result = ast.CoalesceExpr(args=(result, empty))
        if regroup and kind != "avg":
            if kind == "count" or integer_sum:
                # SUM(bigint) is numeric. COUNT and SUM(int4) return int8.
                cast = _select("SELECT CAST(sum(n) AS bigint)").targetList[0].val
                cast.arg.args = (result,)
                result = cast
            else:
                result = _apply(kind, result)
        if value is not call:
            value.args = (result, value.args[1])
            return value
        return result

    for i, target in enumerate(query.targetList, 1):
        field = column(target.val, sources)
        if field and field[0] == parent:
            target.val.fields = column_parts(*field)
            continue
        if not target.name and isinstance(target.val, ast.FuncCall):
            target.name = target.val.funcname[-1].sval
        target.val = lift(target.val, i)
    if having and regroup:
        # HAVING sees the complete group even when several parent rows
        # have the same label. It cannot be evaluated per join key.
        having.lexpr = lift(having.lexpr, len(query.targetList) + 1)
        having = None
    elif having and optional:
        # Keep the test above the outer join so it sees restored empty counts.
        having.lexpr = lift(having.lexpr, len(query.targetList) + 1)
        outer.append(having)
        having = None
    if not having and len(keys) == len(targets):
        return None
    detail = next(t for t in (join.larg, join.rarg) if (t.alias.aliasname if t.alias else t.relname) == child)
    sub = _select("SELECT 1")
    sub.fromClause, sub.targetList, sub.groupClause = (detail,), tuple(targets), tuple(keys)
    sub.whereClause, sub.havingClause = and_terms(inner) if inner else None, having
    join.quals = and_terms(links)
    grouped = ast.RangeSubselect(lateral=False, subquery=sub, alias=ast.Alias(aliasname=child))
    if join.larg is detail:
        join.larg = grouped
    else:
        join.rarg = grouped
    query.whereClause = and_terms(outer) if outer else None
    if regroup:
        query.groupClause = tuple(ast.ColumnRef(fields=column_parts(*ref)) for ref in group)
    else:
        query.havingClause = query.groupClause = None
    # This empirical cutoff changes priority, never equivalence. If a
    # parent-only predicate stays above JOIN, grouping all details can waste work.
    parents = sources[parent][0].get("estimated_rows")
    details = table.get("estimated_rows")
    reason = None
    if parents is not None and details is not None:
        if unpushed:
            reason = "Отбор родителей не перенесён на детали. Группировка может затронуть много ненужных строк."
        elif regroup and not selective and details < 8 * max(1, parents):
            reason = (f"Оценка PostgreSQL — {details:.0f} строк деталей и {parents:.0f} родительских строк. "
                      "При таком соотношении дополнительная группировка может не окупиться.")
    if reason:
        result = render_edit(consumer or query, "partial-preview" if regroup else "detail-preview")
        if result:
            result["proof"] = reason
        return result
    return render_edit(consumer or query, "partial-aggregate" if regroup else "aggregate-before-join")
