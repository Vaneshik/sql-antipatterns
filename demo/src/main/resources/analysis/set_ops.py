"""One shared input for set operations. Prove row identity or keep per-group witnesses."""
from pglast import ast, enums, scan
from pglast.parser import ParseError

from dependencies import Dependencies, bindings, column, conjuncts, covers_key, equality_domain, join_fields
from expressions import (
    and_terms, column_parts, column_type, inner_sources, order_for_source, orders_projection,
    predicate_fields, qualify, render_edit, require_filter,
)
from postgres_ast import _select
from ranges import expensive_probe, index_kind


def _combine(op, left, right):
    if left == right:
        return left
    if op == enums.BoolExprType.AND_EXPR:
        if left is None or right is None:
            return left or right
    elif left is None or right is None:
        return None
    return ast.BoolExpr(boolop=op, args=(left, right))


def _seen(predicate):
    if predicate is None:
        return None
    call = _select("SELECT bool_or(TRUE)").targetList[0].val
    call.args = (predicate,)
    return call


def _absent(expr):
    return ast.BooleanTest(arg=expr, booltesttype=enums.BoolTestType.IS_NOT_TRUE)


def _disjoint(p, q, sources):
    """A row cannot pass both filters. Different rows may still project the same value."""
    def facts(predicate):
        for expr in conjuncts(predicate):
            if isinstance(expr, ast.NullTest):
                yield column(expr.arg, sources), expr.nulltesttype
            elif isinstance(expr, ast.A_Expr) and expr.name == (ast.String(sval="="),):
                ref = column(expr.lexpr, sources)
                if equality_domain(ref, sources):
                    yield ref, expr.rexpr.val

    left = list(facts(p))
    for ref, b in facts(q):
        for other, a in left:
            if ref == other and type(a) is type(b) and a != b:
                return True
    return False


def _joined(query, tables, edges):
    sources = bindings(query, tables)
    if not all(table.get("builtin_predicates") for table, _ in sources.values()):
        raise ValueError("untrusted operators")
    ranges = inner_sources(query.fromClause[0], sources, edges)
    return sources, ranges


def _branch(query, tables, edges=None):
    sources, ranges = _joined(query, tables, edges)
    projection = [column(t.val, sources) for t in query.targetList]
    if any(column_type(ref, sources) not in ("SMALLINT", "INTEGER", "BIGINT", "BOOLEAN", "VARCHAR",
                                       "DATE", "TIMESTAMP", "UUID") for ref in projection):
        raise ValueError("ambiguous representation")
    return sources, projection, predicate_fields(query.whereClause, sources), ranges


def _group(query):
    query.groupClause = tuple(ast.A_Const(isnull=False, val=ast.Integer(ival=i + 1))
                              for i in range(len(query.targetList)))


def _same_input(query, sources, needed, fixed, p):
    left, q = query.larg, query.rarg.whereClause
    union = query.op == enums.SetOperation.SETOP_UNION
    difference = query.op == enums.SetOperation.SETOP_EXCEPT
    if difference and (q is None or p == q):
        return None
    conjunction, disjunction = enums.BoolExprType.AND_EXPR, enums.BoolExprType.OR_EXPR
    if union:
        if query.all and not _disjoint(p, q, sources):
            return None
        left.whereClause = _combine(disjunction, p, q)
        return "set-disjoint" if query.all else "set-union"
    if needed <= fixed or not difference and (p is None or q is None or p == q):
        left.whereClause = _combine(conjunction, p, _absent(q) if difference else q)
        return "set-filter"
    if query.all:
        # Presence cannot recover min(m,n) or max(m-n,0).
        return None
    left.whereClause = _combine(disjunction, p, q)
    _group(left)
    left.havingClause = _combine(conjunction, _seen(p), _absent(_seen(q)) if difference else _seen(q))
    return "set-group"


def _exists(table, predicate, negated):
    test = _select("SELECT 1 WHERE EXISTS (SELECT 1)").whereClause
    test.subselect.fromClause = (table,)
    test.subselect.whereClause = predicate
    return ast.BoolExpr(boolop=enums.BoolExprType.NOT_EXPR, args=(test,)) if negated else test


def _equality(a, b):
    return ast.A_Expr(kind=enums.A_Expr_Kind.AEXPR_OP, name=(ast.String(sval="="),),
                     lexpr=ast.ColumnRef(fields=column_parts(*b)), rexpr=ast.ColumnRef(fields=column_parts(*a)))


def _semijoin(query, sources, joined, projection, other, p, unique, ranges):
    if (query.op == enums.SetOperation.SETOP_UNION or query.all and not unique
            or len(projection) != len(other) or query.larg.fromClause == query.rarg.fromClause):
        return None
    left, right = query.larg, query.rarg
    left_facts, right_facts = Dependencies(left, sources), Dependencies(right, joined)
    condition = right.whereClause
    names = {alias: alias for alias in joined}
    if sources.keys() & joined.keys():
        # Independent branches may reuse the same aliases. Bind every right
        # column before introducing the first reference to the outer query.
        used = sources.keys() | joined.keys()
        suffix = 0
        for alias in joined:
            if alias in sources:
                while (name := f"set_match_{suffix}") in used:
                    suffix += 1
                used.add(name)
                names[alias] = name
                ranges[alias].alias = ast.Alias(aliasname=name)
        qualify(right.fromClause, joined, names)
        qualify(condition, joined, names)
    for a, b in zip(projection, other, strict=True):
        # Set equality treats two NULLs as equal. An ordinary correlated
        # equality is sufficient only if at least one side cannot be NULL.
        if (not left_facts.nonnull(a, p) and not right_facts.nonnull(b, None)
                or sources[a[0]][0]["pg_types"][a[1]] != joined[b[0]][0]["pg_types"][b[1]]):
            return None
        condition = _combine(enums.BoolExprType.AND_EXPR, condition, _equality(a, (names[b[0]], b[1])))
    test = _exists(right.fromClause[0], condition, query.op == enums.SetOperation.SETOP_EXCEPT)
    left.whereClause = _combine(enums.BoolExprType.AND_EXPR, p, test)
    return "set-semijoin"


def _positive_membership(join, joined, alias, detail, predicate):
    # Under OR, PostgreSQL can execute a correlated EXISTS once per input row.
    # Keep the subquery independent. In a positive WHERE test only TRUE passes.
    outer, inner = [], []
    for equality in conjuncts(join.quals):
        a, b = equality.lexpr, equality.rexpr
        if column(a, joined)[0] != alias:
            a, b = b, a
        outer.append(a)
        inner.append(ast.ResTarget(val=b))
    local, remote = [], []
    for term in conjuncts(predicate):
        names = {owner for owner, _ in predicate_fields(term, joined)}
        if len(names) != 1:
            raise ValueError("correlated disjunction")
        (local if alias in names else remote).append(term)
    test = _select("SELECT 1 WHERE x IN (SELECT y)").whereClause
    test.testexpr = outer[0] if len(outer) == 1 else ast.RowExpr(
        args=tuple(outer), row_format=enums.CoercionForm.COERCE_IMPLICIT_CAST)
    test.subselect.targetList = tuple(inner)
    test.subselect.fromClause = (detail,)
    test.subselect.whereClause = and_terms(remote) if remote else None
    return and_terms([*local, test])


def _parent(query, sources, joined, projection, other, p, fixed_predicate, unique):
    left, right = query.larg, query.rarg
    single, join = left.fromClause[0], right.fromClause[0]
    if (not isinstance(single, ast.RangeVar) or not isinstance(join, ast.JoinExpr)
            or not isinstance(join.larg, ast.RangeVar) or not isinstance(join.rarg, ast.RangeVar)):
        return None
    union = query.op == enums.SetOperation.SETOP_UNION
    difference = query.op == enums.SetOperation.SETOP_EXCEPT
    if query.all and (union or not unique):
        return None
    alias = other[0][0]
    parent, detail = join.larg, join.rarg
    if (parent.alias.aliasname if parent.alias else parent.relname) != alias:
        parent, detail = detail, parent
    if (parent.relname != single.relname or parent.schemaname != single.schemaname or parent.inh != single.inh
            or [(alias, name) for _, name in projection] != other):
        return None
    if union and p is None:
        return "set-subset"
    if union and Dependencies(left, sources).closure(set(), p)[1]:
        # A point lookup can be cheaper than scanning the whole table under OR.
        return None
    # Use the join's aliases in both scopes. Every reference was bound in its original block.
    rename = {name: alias for name in sources}
    qualify(left.targetList, sources, rename)
    qualify(p, sources, rename)
    qualify(right.whereClause, joined)
    if union:
        left.fromClause = (parent,)
        test = _positive_membership(join, joined, alias, detail, right.whereClause)
        left.whereClause = _combine(enums.BoolExprType.OR_EXPR, p, test)
        return "set-union-match"
    condition = _combine(enums.BoolExprType.AND_EXPR, join.quals, right.whereClause)
    if unique or not difference and fixed_predicate:
        left.fromClause = (parent,)
        test = _exists(detail, condition, difference)
        left.whereClause = _combine(enums.BoolExprType.AND_EXPR, p, test)
        return "set-membership"
    # EXCEPT compares output values, not row IDs. An unmatched namesake does
    # not survive if any row with that name matched the detail table.
    child = detail.alias.aliasname if detail.alias else detail.relname
    marker = min(join_fields(join.quals, joined)[child])
    present = ast.NullTest(arg=ast.ColumnRef(fields=column_parts(child, marker)),
                           nulltesttype=enums.NullTestType.IS_NOT_NULL, argisrow=False)
    join.larg, join.rarg, join.jointype, join.quals = parent, detail, enums.JoinType.JOIN_LEFT, condition
    left.fromClause = (join,)
    _group(left)
    matched = _seen(present)
    left.havingClause = _combine(enums.BoolExprType.AND_EXPR, _seen(p), _absent(matched) if difference else matched)
    return "set-group-join"


def _counted_anchor(query, sources, facts):
    """COUNT(DISTINCT x) observes presence, but another aggregate could observe fanout."""
    group = {column(key, sources) for key in query.groupClause or ()}
    if None in group:
        return None
    counts = [t.val for t in query.targetList if column(t.val, sources) not in group]
    if len(counts) != 1:
        return None
    call = counts[0]
    if (not isinstance(call, ast.FuncCall) or call.funcname != (ast.String(sval="count"),)
            or not call.agg_distinct or len(call.args or ()) != 1 or call.agg_filter
            or call.agg_order or call.agg_within_group or call.over or call.func_variadic):
        return None
    ref = column(call.args[0], sources)
    if not ref or not equality_domain(ref, sources):
        return None
    # A mandatory equality lets either endpoint supply the counted value.
    # Prefer the key end so COUNT can often use a single surviving occurrence.
    peers = [b if a == ref else a for a, b in facts.equalities if ref in (a, b)]
    for alias, field in [ref, *peers]:
        if any(other != alias for other, _ in group):
            continue
        required = {name for a, name in facts.required if a == alias}
        fixed = {name for _, name in group} | {field}
        if covers_key(sources[alias][0], fixed, required | {field}):
            return alias, call, field in required
    if all(other == ref[0] for other, _ in group):
        return ref[0], None, False
    return None


def count_existence(sql, nodes):
    try:
        query = _select(sql)
        if not query or query.withClause or query.op or query.intoClause or query.lockingClause:
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        return join_existence(sql, query, tables, counted=True)
    except (ParseError, ValueError, KeyError, IndexError, StopIteration, RecursionError):
        return None


def join_existence(sql, query, tables, *, counted=False):
    if (query.groupDistinct or (counted or query.groupClause) and query.distinctClause
            or not counted and not query.groupClause and query.distinctClause != (None,)
            or query.havingClause
            or query.limitCount or query.limitOffset or query.windowClause
            or len(query.fromClause or ()) != 1 or not isinstance(query.fromClause[0], ast.JoinExpr)
            or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
        return None
    from collections import defaultdict
    edges = defaultdict(dict)
    if counted:
        sources, ranges = _joined(query, tables, edges)
        facts = Dependencies(query, sources)
        chosen = _counted_anchor(query, sources, facts)
        if not chosen:
            return None
        anchor, count, star = chosen
    else:
        sources, projection, _, ranges = _branch(query, tables, edges)
        owners = {alias for alias, _ in projection}
        if len(owners) != 1:
            return None
        anchor = owners.pop()
        facts = Dependencies(query, sources)
        dedup = projection
        if query.groupClause:
            from aggregates import _group_column

            # A hidden group key can preserve multiple rows with the same label.
            dedup = [_group_column(k, query, sources) for k in query.groupClause]
            if any(not ref or ref[0] != anchor for ref in dedup):
                return None
    # One equality edge per binary join gives a tree. Removing the projected
    # table leaves independent branches unless a WHERE term crosses them.
    branches = {}
    owner = {}
    fanout = False
    preview = False
    for root, link in edges[anchor].items():
        group = ranges[root]
        queue = [(anchor, root)]
        for parent, child in queue:
            owner[child] = root
            condition = edges[parent][child]
            key = join_fields(condition, sources)[child]
            fanout |= not covers_key(sources[child][0], key, key)
            # A semijoin can lose a selective join order along a deeper path.
            if len(sources) > 2 and query.whereClause:
                preview |= expensive_probe(sources[child][0], key)
            if child != root:
                group = ast.JoinExpr(jointype=enums.JoinType.JOIN_INNER, isNatural=False,
                                     larg=group, rarg=ranges[child], quals=condition, rtindex=0)
            queue.extend((child, other) for other in edges[child] if other != parent)
        branches[root] = group, list(conjuncts(link))
    if not fanout:
        return None
    if not order_for_source(query, anchor, sources):
        return None
    outer = []
    for term in conjuncts(query.whereClause):
        needed = {owner[alias] for alias, _ in predicate_fields(term, sources) if alias != anchor}
        if len(needed) > 1:
            return None
        qualify(term, sources)
        if needed:
            branches[needed.pop()][1].append(term)
        else:
            outer.append(term)
    # A rare equality can make nested-loop EXISTS look like one probe.
    # Several matches would then rescan an unindexed detail table.
    if len(sources) == 2 and any(alias == anchor and field in sources[anchor][0].get("sparse_tail", ())
                                 for alias, field in facts.constants):
        root = next(iter(branches))
        link = edges[anchor][root]
        preview = (len(branches[root][1]) > len(list(conjuncts(link)))
                   and expensive_probe(sources[root][0], join_fields(link, sources)[root]))
    if counted:
        # A selective outer filter can make a new scan of the entire detail
        # table more expensive than the original join.
        preview |= any("estimated_rows" not in t for t, _ in sources.values())
        if outer:
            preview |= any(not any(index_kind(sources[root][0], key, None) == "column"
                                   for key in join_fields(link, sources)[root])
                           for root, link in edges[anchor].items())
    for group, terms in branches.values():
        outer.append(_exists(group, and_terms(terms), False))
    query.fromClause = (ranges[anchor],)
    query.whereClause = and_terms(outer)
    if counted:
        if count:
            count.agg_distinct = False
            if star:
                count.agg_star, count.args = True, None
        result = render_edit(query, "count-existence-preview" if preview else "count-existence")
        if result:
            result["proof"] = ("Внутри группы каждое учитываемое значение определяет строку источника."
                               if count else "Разные строки источника могут давать одно значение, поэтому DISTINCT остаётся.")
            if preview:
                result["proof"] += " Без статистики или подходящего индекса проверка связей может оказаться дороже JOIN."
        return result
    visible = {name for _, name in dedup}
    required = {name for alias, name in facts.required if alias == anchor}
    if covers_key(sources[anchor][0], visible, required):
        query.distinctClause = None
        query.groupClause = None
    result = render_edit(query, "existence-preview" if preview else "join-existence")
    if result and preview and len(sources) > 2:
        result["proof"] = ("Для большой таблицы в цепочке нет индекса по полю связи. "
                           "При фильтрации исходный JOIN может использовать более выгодный порядок чтения.")
    elif result and preview:
        result["proof"] = ("Частоты значений фильтра заметно различаются. Если подходит больше одной строки, "
                           "вложенный цикл EXISTS может повторно прочитать детали без индекса по связи.")
    return result


def _preserved_output(query, alias, sources):
    for target in query.targetList:
        val = target.val
        ref = column(val, sources)
        if ref and ref[0] == alias:
            continue
        if isinstance(val, ast.ColumnRef) and isinstance(val.fields[-1], ast.A_Star):
            if len(sources) == 1 or len(val.fields) == 2 and val.fields[0].sval == alias:
                continue
        if not (isinstance(val, ast.FuncCall) and val.agg_star and val.funcname == (ast.String(sval="count"),)
                and not val.over and not val.agg_filter and not val.agg_order):
            return False
    return order_for_source(query, alias, sources)


def _anti_join(sql, query, tables, emit):
    join = query.fromClause[0]
    if (join.jointype not in (enums.JoinType.JOIN_LEFT, enums.JoinType.JOIN_RIGHT)
            or not isinstance(join.larg, ast.RangeVar) or not isinstance(join.rarg, ast.RangeVar)):
        return None
    sources = bindings(query, tables)
    if not all(t.get("builtin_predicates") for t, _ in sources.values()):
        return None
    parent, detail = join.larg, join.rarg
    if join.jointype == enums.JoinType.JOIN_RIGHT:
        parent, detail = detail, parent
    anchor = parent.alias.aliasname if parent.alias else parent.relname
    marker, outer = None, []
    for term in conjuncts(query.whereClause):
        if (isinstance(term, ast.NullTest) and term.nulltesttype == enums.NullTestType.IS_NULL
                and not term.argisrow):
            ref = column(term.arg, sources)
            if ref and ref[0] != anchor and not marker:
                marker = ref
                continue
        if any(owner != anchor for owner, _ in predicate_fields(term, sources)):
            return None
        outer.append(term)
    if not marker or not _preserved_output(query, anchor, sources):
        return None
    linked = False
    for term in conjuncts(join.quals):
        if join_fields(term, sources):
            linked = True
        else:
            predicate_fields(term, sources)
    if not linked:
        return None
    # An actual match must be distinguishable from the NULL-extended row.
    # The field can be nullable in storage yet required by a strict ON test.
    field = next(f for f in sources[marker[0]][0]["fields"] if f["name"] == marker[1])
    if field["nullable"] and not Dependencies(query, sources).nonnull(marker, join.quals):
        emit("nullable-join-marker", "FINDING", "NULL не доказывает отсутствие связанной строки",
             f"В совпавшей строке {marker[0]}.{marker[1]} тоже может быть NULL. Она пройдёт фильтр.",
             "Если нужны только строки без совпадений, проверьте NOT EXISTS или поле со свойством NOT NULL.", "Filter")
        return None
    if any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql)):
        return None
    qualify(join.quals, sources)
    query.fromClause = (parent,)
    query.whereClause = and_terms([*outer, _exists(detail, join.quals, True)])
    return render_edit(query, "anti-join")


def _membership_output(query, sources, anchor):
    if len(sources) == 1 and not query.groupClause:
        return _preserved_output(query, anchor, sources)
    for source in query.fromClause:
        inner_sources(source, sources)
    if any(not column(g, sources) for g in query.groupClause or ()):
        return False
    for target in query.targetList:
        value = target.val
        if column(value, sources):
            continue
        if (not isinstance(value, ast.FuncCall) or value.funcname != (ast.String(sval="count"),)
                or value.over or value.agg_filter or value.agg_order or value.func_variadic or value.agg_within_group
                or not (value.agg_star or len(value.args or ()) == 1 and column(value.args[0], sources))):
            return False
    return order_for_source(query, anchor, sources)


def anti_membership(sql, query, tables, emit):
    """Preserve exactly the TRUE cases of a mandatory not-in filter."""
    if not query.fromClause or query.limitCount or query.limitOffset or query.windowClause or query.havingClause:
        return None
    terms = list(conjuncts(query.whereClause))
    tests = [t for t in terms if isinstance(t, ast.BoolExpr) and t.boolop == enums.BoolExprType.NOT_EXPR
             and isinstance(t.args[0], ast.SubLink) and t.args[0].subLinkType == enums.SubLinkType.ANY_SUBLINK
             and not t.args[0].operName]
    if len(tests) != 1:
        if (not tests and not query.groupClause and len(query.fromClause) == 1
                and isinstance(query.fromClause[0], ast.JoinExpr)):
            return _anti_join(sql, query, tables, emit)
        return None
    link = tests[0].args[0]
    inner = link.subselect
    if (inner.op or inner.withClause or inner.intoClause or inner.lockingClause or inner.limitCount or inner.limitOffset
            or inner.sortClause or inner.havingClause or inner.groupClause or inner.windowClause
            or len(inner.targetList or ()) != 1 or len(inner.fromClause or ()) != 1
            or not isinstance(inner.fromClause[0], ast.RangeVar)):
        return None
    outer = bindings(query, tables, check_collation=False)
    nested = bindings(inner, tables, check_collation=False)
    a = column(link.testexpr, outer)
    b = column(inner.targetList[0].val, nested)
    if not a or not b or not all(t.get("builtin_predicates") for t, _ in [*outer.values(), *nested.values()]):
        return None
    domain = equality_domain(a, outer)
    if not domain or domain != equality_domain(b, nested):
        return None
    require_filter(inner.whereClause, nested)
    for term in terms:
        if term is not tests[0]:
            require_filter(term, outer)
    a_nullable = not Dependencies(query, outer).nonnull(a, None)
    b_nullable = not Dependencies(inner, nested).nonnull(b, None)
    nullable = []
    if a_nullable:
        nullable.append(f"Если {a[0]}.{a[1]} равно NULL, непустой подзапрос даст UNKNOWN, а пустой даст TRUE.")
    if b_nullable:
        nullable.append(f"Один NULL в {b[0]}.{b[1]} даст UNKNOWN вместо TRUE для всех отсутствующих значений.")
    if nullable:
        emit("nullable-not-in", "FINDING", "NOT IN допускает UNKNOWN", " ".join(nullable),
             "Уточните смысл NULL с обеих сторон. Простая замена на NOT EXISTS может изменить результат.", "Filter")
        # Extra scans are independent. Avoid duplicating complex predicates.
        if inner.whereClause and not isinstance(inner.whereClause, (ast.NullTest, ast.A_Expr)):
            return None
    if (inner.distinctClause or a[0] == b[0] or not _membership_output(query, outer, a[0])
            or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
        return None
    def absent(condition):
        predicate = _combine(enums.BoolExprType.AND_EXPR, inner.whereClause, condition)
        return _exists(inner.fromClause[0], predicate, True)

    guards = [absent(_equality(a, b))]
    if b_nullable:
        # One NULL on the right prevents any non-match from being TRUE.
        guards.append(absent(ast.NullTest(arg=inner.targetList[0].val,
                                          nulltesttype=enums.NullTestType.IS_NULL, argisrow=False)))
    if a_nullable:
        # Even NULL NOT IN (empty set) is TRUE. A bare IS NOT NULL loses it.
        present = ast.NullTest(arg=link.testexpr, nulltesttype=enums.NullTestType.IS_NOT_NULL, argisrow=False)
        guards.append(_combine(enums.BoolExprType.OR_EXPR, present, absent(None)))
    query.whereClause = and_terms([t for t in terms if t is not tests[0]] + guards)
    if not nullable:
        return render_edit(query, "anti-membership")
    # Statistics never discharge a NULL obligation. Promote the longer form
    # only when the unfiltered RHS looks too large for a hashed SubPlan.
    pressure = not inner.whereClause and nested[b[0]][0].get("hash_pressure")
    return render_edit(query, "guarded-anti-membership" if pressure else "guarded-anti-preview")


def simplify(sql, query, nodes):
    if (query.withClause or query.limitCount or query.limitOffset or query.lockingClause
            or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
        return None
    left, right = query.larg, query.rarg
    if any(q.op or q.withClause or q.intoClause or q.lockingClause or q.limitCount or q.limitOffset
           or q.sortClause or q.havingClause or q.groupClause or q.distinctClause or q.windowClause
           or len(q.fromClause or ()) != 1 for q in (left, right)):
        return None
    # The same range table can appear under two scan IDs in the set plan.
    tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
    sources, projection, required, _ = _branch(left, tables)
    joined, other, needed, ranges = _branch(right, tables)
    if not orders_projection(query.sortClause, left.targetList):
        return None
    # Determine facts on the common input, before either branch filter.
    p, left.whereClause = left.whereClause, None
    fixed, unique = Dependencies(left, sources).closure(projection)
    if left.fromClause == right.fromClause and projection == other:
        rule = _same_input(query, sources, required | needed, fixed, p)
    else:
        rule = _parent(query, sources, joined, projection, other, p, required <= fixed, unique)
        if not rule:
            rule = _semijoin(query, sources, joined, projection, other, p, unique, ranges)
    if not rule:
        return None
    if not left.groupClause and not unique and not query.all:
        left.distinctClause = (None,)
    left.sortClause = query.sortClause
    return render_edit(left, rule)
