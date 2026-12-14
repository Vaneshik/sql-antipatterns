"""Lift scalar aggregates to a grouped relation or an identical input partition."""
from copy import deepcopy
from datetime import date, timedelta

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Visitor

from dependencies import bindings, column, conjuncts, covers_key, range_tables
from expressions import and_terms, column_parts, column_type, inner_sources, predicate_fields, qualify, render_edit, require_total
from postgres_ast import _select
from ranges import index_kind
from sources import whole_input

_INTEGERS = ("SMALLINT", "INTEGER", "BIGINT")


def _scope(root, nodes):
    """Only the scans below this scalar edge can supply its input metadata."""
    node = nodes[str(root)]
    while node["kind"].endswith("Project"):
        node = nodes[str(node["inputs"][0])]
    if not (node["kind"].endswith("Aggregate") and node["simple"] and not node["group"]
            and len(node["aggs"]) == 1):
        raise ValueError("not a scalar aggregate")
    scans, fields, correlations = {}, {}, set()

    def inspect(expr):
        if "outer" in expr:
            correlations.add(expr["correlation"])
            fields[expr["outer"]] = expr["type"]
        for child in expr.get("args", ()):
            inspect(child)

    def visit(n):
        if n.get("table"):
            scans[n["id"]] = n
        if n.get("condition"):
            inspect(n["condition"])
        for i in n["inputs"]:
            visit(nodes[str(i)])

    visit(node)
    if len(correlations) != 1 or any(t not in _INTEGERS for t in fields.values()):
        raise ValueError("expected one outer scope with integer correlation keys")
    return scans, fields


def _check_receiver(query, link):
    class Reads(Visitor):
        def visit_SubLink(self, ancestors, node):
            if node is not link:
                raise ValueError("additional scalar scope")

        def visit_CommonTableExpr(self, ancestors, node):
            if not isinstance(node.ctequery, ast.SelectStmt):
                raise ValueError("modifying CTE")

        def visit_SelectStmt(self, ancestors, node):
            if node.intoClause or node.lockingClause or node.withClause and node.withClause.recursive:
                raise ValueError("not a plain read")

        def visit_FuncCall(self, ancestors, node):
            if (len(node.funcname) != 1 or node.funcname[0].sval not in ("min", "max", "count", "avg", "sum")
                    or node.over or node.agg_filter or node.agg_order):
                raise ValueError("function outside the stable aggregate fragment")

    Reads()(query)
    if any(not isinstance(item.node, (ast.ColumnRef, ast.A_Const)) for item in query.sortClause or ()):
        raise ValueError("computed ordering")
    if query.withClause:
        shadowed = {c.ctename for c in query.withClause.ctes}

        class Shadow(Visitor):
            def visit_RangeVar(self, ancestors, node):
                if not node.schemaname and node.relname in shadowed:
                    raise ValueError("inner CTE needs its own key lineage")

        Shadow()(link.subselect)


def _bound(expr):
    """An ISO date or a constant, bounded calendar-day shift of one."""
    days = 0
    if (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and expr.name == (ast.String(sval="+"),)):
        shift = expr.rexpr
        if (not isinstance(shift, ast.TypeCast)
                or shift.typeName.names != (ast.String(sval="pg_catalog"), ast.String(sval="interval"))
                or shift.typeName.typmods != _select("SELECT INTERVAL '1' DAY").targetList[0].val.typeName.typmods
                or not isinstance(shift.arg, ast.A_Const) or not isinstance(shift.arg.val, ast.String)
                or not shift.arg.val.sval.isdigit() or len(shift.arg.val.sval) > 5):
            return False
        days = int(shift.arg.val.sval)
        expr = expr.lexpr
    if isinstance(expr, ast.TypeCast) and expr.typeName.names == (ast.String(sval="date"),):
        expr = expr.arg
    if not isinstance(expr, ast.A_Const) or not isinstance(expr.val, ast.String):
        return False
    value = date.fromisoformat(expr.val.sval)
    return value.isoformat() == expr.val.sval and (value + timedelta(days=days)).year <= 9999


def _local(term, sources):
    if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_BETWEEN
            and column_type(column(term.lexpr, sources), sources) == "DATE" and all(map(_bound, term.rexpr))):
        return
    predicate_fields(term, sources)


def _aggregate(value, sources):
    call = value
    if (isinstance(value, ast.A_Expr) and value.kind == enums.A_Expr_Kind.AEXPR_OP
            and value.name == (ast.String(sval="*"),)
            and isinstance(value.lexpr, ast.A_Const) and isinstance(value.lexpr.val, (ast.Integer, ast.Float))):
        call = value.rexpr
    if (not isinstance(call, ast.FuncCall) or len(call.funcname) != 1 or call.over or call.agg_filter
            or call.agg_distinct or call.agg_order or call.agg_within_group or call.func_variadic):
        raise ValueError("unmodelled aggregate")
    kind = call.funcname[0].sval
    if kind == "count" and call.agg_star:
        return call, kind
    if len(call.args or ()) != 1:
        raise ValueError("expected one column")
    ref = column(call.args[0], sources)
    typ = column_type(ref, sources)
    if (kind in ("min", "max", "count") and typ in (*_INTEGERS, "DATE", "TIMESTAMP", "DECIMAL")
            or kind == "avg" and (typ == "BIGINT" or typ == "DECIMAL"
                    and sources[ref[0]][0]["pg_types"][ref[1]][1] >= 4)):
        return call, kind
    raise ValueError("not an exact, supported aggregate")


def _split(sub, fields, sources):
    local, pairs = [], []
    indexed = False
    for term in conjuncts(sub.whereClause):
        if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
                and term.name == (ast.String(sval="="),)):
            x, y = term.lexpr, term.rexpr
            if column(y, sources):
                x, y = y, x
            ref = column(x, sources)
            if (ref and isinstance(y, ast.ColumnRef) and len(y.fields) == 2
                    and all(isinstance(part, ast.String) for part in y.fields)
                    and y.fields[0].sval not in sources and y.fields[1].sval in fields
                    and column_type(ref, sources) in _INTEGERS):
                indexed |= index_kind(sources[ref[0]][0], ref[1], None) == "column"
                pairs.append((x, y))
                continue
        _local(term, sources)
        local.append(term)
    if not pairs or {y.fields[1].sval for _, y in pairs} != fields.keys():
        raise ValueError("unmatched correlation")
    sub.whereClause = and_terms(local) if local else None
    return pairs, indexed


def _attach(query, sub, pairs, calls, names, *, lateral=False):
    def fresh(base):
        name = base
        while name in names:
            name += "_"
        names.add(name)
        return name

    alias = fresh("by_key")
    keys, conditions = [], []
    for i, (x, y) in enumerate(pairs, 1):
        value = x
        if not lateral:
            key = fresh("key_" + str(i))
            keys.append(ast.ResTarget(name=key, val=x))
            value = ast.ColumnRef(fields=column_parts(alias, key))
        conditions.append(ast.A_Expr(kind=enums.A_Expr_Kind.AEXPR_OP, name=(ast.String(sval="="),),
                                     lexpr=y, rexpr=value))
    if lateral:
        # A global aggregate inside LATERAL returns one row per requested
        # parent, including zero counts. No NULL-extension is needed.
        sub.whereClause = and_terms([*conditions, *conjuncts(sub.whereClause)])
    else:
        sub.groupClause = tuple(t.val for t in keys)
    results = []
    for i, call in enumerate(calls):
        name = fresh("aggregate_value" if not i else f"aggregate_value_{i + 1}")
        keys.append(ast.ResTarget(name=name, val=call))
        value = ast.ColumnRef(fields=column_parts(alias, name))
        if not lateral and call.funcname[0].sval == "count":
            value = ast.CoalesceExpr(args=(value, ast.A_Const(isnull=False, val=ast.Integer(ival=0))))
        results.append(value)
    sub.targetList = tuple(keys)
    joined = ast.RangeSubselect(lateral=lateral, subquery=sub, alias=ast.Alias(aliasname=alias))
    query.fromClause = (ast.JoinExpr(jointype=enums.JoinType.JOIN_INNER if lateral else enums.JoinType.JOIN_LEFT,
                                    isNatural=False, larg=query.fromClause[0], rarg=joined,
                                    quals=None if lateral else and_terms(conditions), rtindex=0),)
    return results


def _rewrite(query, link, fields, sources, names):
    sub = link.subselect
    aggregate = sub.targetList[0].val
    call, _ = _aggregate(aggregate, sources)
    pairs, indexed = _split(sub, fields, sources)
    # With a B-tree prefix, repeated probes can be much cheaper
    # than grouping the entire inner input.
    if indexed:
        return None
    replacement, = _attach(query, sub, pairs, [call], names)
    # Keep arithmetic outside the derived table. Do not evaluate it on unobserved groups.
    if aggregate is not call:
        aggregate.rexpr = replacement
        replacement = aggregate
    if query.whereClause:
        if query.whereClause.lexpr is link:
            query.whereClause.lexpr = replacement
        else:
            query.whereClause.rexpr = replacement
    else:
        next(t for t in query.targetList if t.val is link).val = replacement
    return render_edit(query, "correlated-aggregate")


def _shared(query, ids, nodes, names):
    """Resolve each scalar's own scope before comparing complete key mappings."""
    from shared_scans import _combine

    if (query.withClause or query.limitCount or len(query.fromClause) != 1
            or not isinstance(query.fromClause[0], ast.RangeVar)):
        return None
    tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
    outer = bindings(query, tables, check_collation=False)
    predicate_fields(query.whereClause, outer)
    targets = []
    for t in query.targetList:
        if column(t.val, outer):
            continue
        if not (t.name and isinstance(t.val, ast.SubLink) and t.val.subLinkType == enums.SubLinkType.EXPR_SUBLINK
                and _scalar(t.val.subselect)):
            return None
        targets.append(t)
    if len(targets) != len(ids):
        return None
    if query.sortClause:
        ordered = set()
        for item in query.sortClause:
            ref = column(item.node, outer)
            if (not ref or item.sortby_dir == enums.SortByDir.SORTBY_USING
                    or len(item.node.fields) == 1 and any(t.name == ref[1] for t in query.targetList)):
                return None
            ordered.add(ref[1])
        if not covers_key(next(iter(outer.values()))[0], ordered, set()):
            return None

    parts = []
    indexed_key = False
    for target, root in zip(targets, ids, strict=True):
        scans, fields = _scope(root, nodes)
        sub = target.val.subselect
        if len(scans) != 1 or len(sub.fromClause or ()) != 1 or not isinstance(sub.fromClause[0], ast.RangeVar):
            return None
        inner = bindings(sub, scans, check_collation=False)
        pairs, indexed = _split(sub, fields, inner)
        indexed_key |= indexed
        links = {(column(x, inner)[1], column(y, outer)) for x, y in pairs}
        if any(not ref for _, ref in links) or len(links) != len(pairs):
            return None
        if not parts:
            original, keys = pairs, links
        elif links != keys:
            return None
        parts.append(sub)
    # The same keys identify one group per parent, even for duplicate
    # parents. Any NULL component fails the original strict equality.
    _, predicate, warning = _combine(parts, tables)
    parts[0].whereClause = predicate
    calls = [part.targetList[0].val for part in parts]
    lateral = bool(query.whereClause) and not warning
    values = _attach(query, parts[0], original, calls, names, lateral=lateral)
    for target, value in zip(targets, values, strict=True):
        target.val = value
    if lateral:
        return render_edit(query, "correlated-lateral")
    result = render_edit(query, "correlated-preview" if indexed_key or warning else "correlated-aggregate")
    if result:
        result["proof"] = (f"Подзапросы ({len(parts)}) используют одинаковые ключи связи. "
                           "При отборе внешних строк или наличии индекса отдельные поиски могут быть дешевле.")
    return result


def _terms(query):
    def conditions(node):
        if isinstance(node, ast.RangeVar):
            return
        if not isinstance(node, ast.JoinExpr) or node.jointype != enums.JoinType.JOIN_INNER:
            raise ValueError("not a plain inner join")
        yield from conditions(node.larg)
        yield from conditions(node.rarg)
        yield from conjuncts(node.quals)

    for source in query.fromClause:
        yield from conditions(source)
    yield from conjuncts(query.whereClause)


def _qualified(expr, sources, rename):
    result = deepcopy(expr)
    qualify(result, sources, rename)
    return result


def _parent_key(query, key, parent, sources):
    for term in _terms(query):
        if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
                and term.name == (ast.String(sval="="),)):
            a, b = column(term.lexpr, sources), column(term.rexpr, sources)
            if b == key:
                a, b = b, a
            if a == key and b and b[0] == parent:
                return b
    return None


def _partition(query, test, link, outer, inner, fields, wrapper, origins):
    """Prove that a partition contains exactly the rows read for a scalar aggregate."""
    sub = link.subselect
    aliases = {}
    for alias, (table, _) in inner.items():
        matches = [a for a, (t, _) in outer.items() if t["relation_id"] == table["relation_id"]]
        if len(matches) != 1 or matches[0] in aliases.values():
            return None
        aliases[alias] = matches[0]
    extra = outer.keys() - set(aliases.values())
    if len(extra) != 1:
        return None
    parent = extra.pop()
    common, keys, observed = [], [], set()
    for term in _terms(sub):
        if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
                and term.name == (ast.String(sval="="),)):
            u, v = term.lexpr, term.rexpr
            if not column(u, inner):
                u, v = v, u
            ref, other = column(u, inner), column(v, outer)
            if wrapper:
                other = (column(ast.ColumnRef(fields=v.fields[1:]), outer) if isinstance(v, ast.ColumnRef)
                         and len(v.fields) == 2 and v.fields[0].sval == wrapper else None)
            if ref and other and not column(v, inner):
                if (len(v.fields) == 2 and v.fields[0].sval in inner or column_type(ref, inner) not in _INTEGERS
                        or column_type(other, outer) not in _INTEGERS
                        or index_kind(inner[ref[0]][0], ref[1], None) == "column"):
                    return None
                observed.add((outer[other[0]][0]["relation_id"], other[1]))
                key = aliases[ref[0]], ref[1]
                # The outer query can name either end of the mandatory inner
                # equality. Never infer this through an optional parent.
                if other == key:
                    other = _parent_key(query, key, parent, outer)
                if not other or other[0] != parent or column_type(other, outer) not in _INTEGERS:
                    return None
                keys.append((key, other))
                continue
        try:
            _local(term, inner)
        except ValueError:
            require_total(term, inner, {})
        common.append(_qualified(term, inner, aliases))
    names = {y[1] for x, y in keys}
    if not keys or not covers_key(outer[parent][0], names, names):
        return None
    if origins is not None:
        if observed != {tuple(origin) for origin in origins}:
            return None
    elif {name for _, name in observed} != fields.keys():
        return None
    # One unique outer row can retain or discard a whole partition. No other
    # outer condition may narrow or multiply the observations inside it.
    pending = list(keys)
    for term in _terms(query):
        if term is test:
            continue
        if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
                and term.name == (ast.String(sval="="),)):
            a, b = column(term.lexpr, outer), column(term.rexpr, outer)
            if (a, b) in pending or (b, a) in pending:
                pending.remove((a, b) if (a, b) in pending else (b, a))
                continue
        if common:
            bound = _qualified(term, outer, {a: a for a in outer})
            if bound in common:
                common.remove(bound)
                continue
        # Require the reference to resolve to the parent in its original
        # block as well. A same-named detail field must not be captured.
        _qualified(term, outer, {parent: parent})
        require_total(term, {parent: outer[parent]}, {})
    if common or pending:
        return None
    aggregate = sub.targetList[0].val
    call, kind = _aggregate(aggregate, inner)
    if kind not in ("avg", "min", "max"):
        return None
    call = _qualified(call, inner, aliases)
    template = _select("SELECT avg(v) OVER (PARTITION BY k)").targetList[0].val
    call.over = template.over
    call.over.partitionClause = tuple(ast.ColumnRef(fields=column_parts(*x)) for x, _ in keys)
    return call, aggregate


def _star_receiver(query, tables):
    """Expose one unmodified CTE row. No renamed fields, duplicate stars or other consumers."""
    from projections import _only_cte, _simple
    from sources import _identity, _star

    cte = _only_cte(query)
    if not cte or len(query.fromClause) != 1 or query.sortClause:
        return None
    source = query.fromClause[0]
    if isinstance(source, ast.RangeSubselect):
        if source.lateral or not source.alias or source.alias.colnames:
            return None
        receiver, item = source.alias.aliasname, _identity(source.subquery)
    elif isinstance(source, ast.RangeVar) and not source.schemaname and not (source.alias and source.alias.colnames):
        receiver, item = source.alias.aliasname if source.alias else source.relname, source
    else:
        return None
    body = cte.ctequery
    if not item or item.relname != cte.ctename or not _simple(body) or not body.targetList:
        return None
    sources = bindings(body, tables, check_collation=False)
    if not (len(body.targetList) == 1 and _star(body)):
        names = []
        for field in body.targetList:
            ref = field.val
            if (field.name or not isinstance(ref, ast.ColumnRef) or len(ref.fields) != 2
                    or not isinstance(ref.fields[1], ast.A_Star)):
                return None
            names.append(ref.fields[0].sval)
        if len(names) != len(sources) or set(names) != sources.keys():
            return None
    return receiver, body


def _window(query, nodes, scans, fields, *, outer_query=None):
    tests = [term for term in conjuncts(query.whereClause) if isinstance(term, ast.A_Expr)
             and isinstance(term.rexpr, ast.SubLink) and term.rexpr.subLinkType == enums.SubLinkType.EXPR_SUBLINK]
    if len(tests) != 1 or len(query.targetList) != 1:
        return None
    test = tests[0]
    if (test.kind != enums.A_Expr_Kind.AEXPR_OP or len(test.name) != 1
            or test.name[0].sval not in ("=", "<>", "<", ">", "<=", ">=")):
        return None
    link = test.rexpr
    sub = link.subselect
    if (not _scalar(sub) or not sub.fromClause or query.limitCount
            and not (isinstance(query.limitCount, ast.A_Const) and isinstance(query.limitCount.val, ast.Integer)
                     and query.limitCount.val.ival > 0)):
        return None
    tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
    wrapper = None
    if query.withClause:
        exposed = _star_receiver(query, tables)
        if not exposed or query.whereClause is not test:
            return None
        wrapper, body = exposed
        if any(not t.schemaname and t.relname == query.withClause.ctes[0].ctename
               for entry in sub.fromClause for t, _, _ in range_tables(entry)):
            return None

        class Unwrap(Visitor):
            def visit_ColumnRef(self, ancestors, node):
                if len(node.fields) == 2 and node.fields[0].sval == wrapper:
                    node.fields = node.fields[1:]
                elif len(node.fields) != 1:
                    raise ValueError("outside the projected CTE")

        Unwrap()(query.targetList)
        Unwrap()(test.lexpr)
        query.fromClause, query.withClause = body.fromClause, None
        # Duplicate mandatory predicates do not multiply rows. All retained
        # conditions still pass the identical-domain checks below.
        terms = []
        for term in conjuncts(body.whereClause):
            if term not in terms:
                terms.append(term)
        query.whereClause = and_terms([*terms, test])
    outer = bindings(query, tables, check_collation=False)
    inner = bindings(sub, scans, check_collation=False)
    measure = column(test.lexpr, outer)
    if not measure or column_type(measure, outer) not in (*_INTEGERS, "DECIMAL"):
        return None
    result = query.targetList[0].val
    if any(item.node != result for item in query.sortClause or ()):
        return None
    output = result
    if (isinstance(result, ast.A_Expr) and result.kind == enums.A_Expr_Kind.AEXPR_OP
            and result.name == (ast.String(sval="/"),) and isinstance(result.rexpr, ast.A_Const)
            and isinstance(result.rexpr.val, (ast.Integer, ast.Float))):
        output = result.lexpr
    needed = [measure]
    if isinstance(output, ast.FuncCall):
        if (output.funcname != (ast.String(sval="sum"),) or output.over or output.agg_filter or output.agg_order
                or output.agg_distinct or output.agg_within_group or output.func_variadic or len(output.args or ()) != 1):
            return None
        value = column(output.args[0], outer)
        if column_type(value, outer) != "DECIMAL" or outer[value[0]][0]["pg_types"][value[1]][1] < 4:
            return None
    else:
        if query.sortClause or query.limitCount or output is not result:
            return None
        value = column(output, outer)
    if not value or value[0] != measure[0]:
        return None
    if value != measure:
        needed.append(value)
    origins = next((node["correlation_keys"] for node in nodes.values() if "correlation_keys" in node), None)
    partition = _partition(query, test, link, outer, inner, fields, wrapper, origins)
    if not partition:
        return None
    call, aggregate = partition
    alias = measure[0]
    name = "partition_value"
    while (alias, name) in needed:
        name += "_"
    derived = _select("SELECT 1")
    derived.fromClause = query.fromClause
    terms = [t for t in conjuncts(query.whereClause) if t is not test]
    derived.whereClause = and_terms(terms) if terms else None
    derived.targetList = tuple(ast.ResTarget(val=ast.ColumnRef(fields=column_parts(*r))) for r in needed)
    derived.targetList += (ast.ResTarget(name=name, val=call),)
    query.fromClause = (ast.RangeSubselect(lateral=False, subquery=derived, alias=ast.Alias(aliasname=alias)),)
    replacement = ast.ColumnRef(fields=column_parts(alias, name))
    if isinstance(aggregate, ast.A_Expr):
        aggregate.rexpr = replacement
        replacement = aggregate
    test.rexpr = replacement
    query.whereClause = test
    return render_edit(outer_query if outer_query is not None else query, "partition-aggregate")


def _scalar(sub):
    return (not (sub.op or sub.withClause or sub.distinctClause or sub.intoClause or sub.lockingClause
                 or sub.windowClause or sub.sortClause or sub.groupClause or sub.havingClause
                 or sub.limitCount or sub.limitOffset) and len(sub.targetList or ()) == 1)


def simplify(sql, nodes):
    ids = [i for node in nodes.values() for i in node.get("scalars", ())]
    if not ids:
        return None
    try:
        if any(not t.get("builtin_aggregates") or not t.get("builtin_predicates") for t in nodes.values() if t.get("table")):
            return None
        outer_query = _select(sql)
        query = whole_input(outer_query)
        if (not query or query.op or query.distinctClause or query.intoClause or query.lockingClause
                or not query.fromClause or query.groupClause or query.havingClause
                or query.windowClause or query.limitOffset):
            return None
        tokens = scan(sql)
        if any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in tokens):
            return None
        if query is not outer_query:
            if len(ids) != 1 or query.withClause:
                return None
            scans, fields = _scope(ids[0], nodes)
            return _window(query, nodes, scans, fields, outer_query=outer_query)
        names = {sql[t.start:t.end+1].strip('"').lower() for t in tokens}
        names.update(f["name"] for n in nodes.values() for f in n["fields"])
        if len(ids) > 1:
            return _shared(query, ids, nodes, names)
        scans, fields = _scope(ids[0], nodes)
        if (query.withClause or isinstance(query.fromClause[0], ast.JoinExpr)) and query.whereClause:
            try:
                candidate = _window(deepcopy(query), nodes, scans, fields)
            except (ValueError, KeyError, StopIteration):
                candidate = None
            if candidate:
                return candidate
        elif len(query.fromClause) != 1 or isinstance(query.whereClause, ast.BoolExpr):
            return _window(query, nodes, scans, fields)
        if len(query.fromClause) != 1:
            return None
        link = None
        if query.whereClause:
            condition = query.whereClause
            if (not isinstance(condition, ast.A_Expr) or condition.kind != enums.A_Expr_Kind.AEXPR_OP
                    or len(condition.name) != 1 or condition.name[0].sval not in ("=", "<>", "<", ">", "<=", ">=")):
                return None
            value, link = condition.lexpr, condition.rexpr
            if isinstance(value, ast.SubLink):
                value, link = link, value
            if not isinstance(value, ast.ColumnRef) or not isinstance(link, ast.SubLink):
                return None
        for t in query.targetList:
            if isinstance(t.val, ast.SubLink) and t.name and link is None:
                link = t.val
            elif isinstance(t.val, ast.ColumnRef):
                if isinstance(t.val.fields[0], ast.A_Star) or query.limitCount:
                    return None
            elif not (query.whereClause and isinstance(t.val, ast.FuncCall) and len(t.val.funcname) == 1
                      and t.val.funcname[0].sval in ("min", "max", "count", "sum", "avg") and not t.val.over
                      and not t.val.agg_filter and all(isinstance(a, ast.ColumnRef) for a in t.val.args or ())):
                return None
            elif any(f["type"] in ("FLOAT", "DOUBLE", "REAL") for n in nodes.values()
                     if n["kind"].endswith("Aggregate") for f in n["fields"]):
                return None
        if not link or link.subLinkType != enums.SubLinkType.EXPR_SUBLINK or query.limitCount and not query.whereClause:
            return None
        _check_receiver(query, link)
        sub = link.subselect
        if not _scalar(sub) or len(sub.fromClause or ()) != 1:
            return None
        sources = bindings(sub, scans, check_collation=False)
        inner_sources(sub.fromClause[0], sources)
        return _rewrite(query, link, fields, sources, names)
    except (ValueError, KeyError, IndexError, ParseError, OverflowError, StopIteration, RecursionError):
        return None
